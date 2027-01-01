package com.whymertech.worldresetondeath;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

/**
 * Runs with more than one objective. Clearing one makes the mobs stronger, and players vote for a {@link Curse} that
 * stays for the rest of the run. In return, everyone gets two extra hearts and the dead come back.
 */
public class Stages implements Listener {

    /** Clearing this many counts as a win. Players can keep going after that. */
    public static final int STAGES_TO_WIN = 3;

    private static final List<Material> FIRST_OBJECTIVES = List.of(Material.DRAGON_BREATH, Material.DRAGON_EGG, Material.NETHER_STAR);
    /** In any order, for players who keep going after they've won. */
    private static final List<Material> LATER_OBJECTIVES = List.of(Material.RECOVERY_COMPASS, Material.TOTEM_OF_UNDYING, Material.HEAVY_CORE);

    private static final int CURSES_OFFERED = 3;
    private static final int SECONDS_TO_VOTE = 60;
    private static final int FIRST_CURSE_SLOT = 11;
    private static final double HEALTH_PER_STAGE = 4; // Two hearts

    private final GameManager gameManager;
    private final Augments augments;

    private List<Curse> offer = List.of();
    private final Map<UUID, Curse> votes = new HashMap<>();
    private int secondsLeft;
    private int offerGame = -1;

    public Stages(GameManager gameManager, Augments augments) {
        this.gameManager = gameManager;
        this.augments = augments;
    }

    public void start(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
    }

    private void everySecond() {
        Bukkit.getOnlinePlayers().forEach(this::giveHearts);
        if (!gameManager.isWorldReady() || offerGame != gameManager.getGameNumber()) offer = List.of();
        if (!gameManager.isWorldReady()) return;

        if (offer.isEmpty()) {
            // Goes by what's missing, so restarting the server isn't a way out of it
            if (gameManager.getCurses().size() < gameManager.getClearedObjectives().size()) offerCurses();
        } else if (--secondsLeft <= 0 || everyoneVoted()) { // Someone who still had to vote may have logged off
            countVotes();
        } else if (secondsLeft == 10) {
            Bukkit.broadcast(Component.text("10 seconds left to vote for a curse with /curse", NamedTextColor.RED));
        }
    }

    // ---------------------------------------------------------------- Objectives

    /** What a run needs next, or null if there's nothing left. */
    public static Material nextObjective(List<Material> cleared) {
        for (Material objective : FIRST_OBJECTIVES) {
            // The elytra used to be an objective, and nobody got one without killing the dragon
            boolean beatDragon = objective == Material.DRAGON_EGG && cleared.contains(Material.ELYTRA);
            if (!cleared.contains(objective) && !beatDragon) return objective;
        }
        List<Material> left = new ArrayList<>(LATER_OBJECTIVES);
        left.removeAll(cleared);
        return left.isEmpty() ? null : left.get((int) (Math.random() * left.size()));
    }

    /** Called when the objective is in the chest. */
    public void clearObjective(Player player) {
        if (!offer.isEmpty()) {
            player.sendActionBar(Component.text("Vote for a curse first, with /curse", NamedTextColor.RED));
            return;
        }

        Component item = Component.translatable(gameManager.getObjectiveMaterial().translationKey(), NamedTextColor.GOLD);
        gameManager.clearObjective();
        PlayerStats.countObjective(player);
        int cleared = gameManager.getClearedObjectives().size();
        Material next = nextObjective(gameManager.getClearedObjectives());

        Bukkit.broadcast(Component.text("Objective " + cleared + " cleared: ", NamedTextColor.GREEN, TextDecoration.BOLD).append(item));
        if (next == null) {
            Bukkit.broadcastMessage("There's nothing left to ask of you. Victory is yours!");
            gameManager.resetGame("Won");
            return;
        }

        Bukkit.getOnlinePlayers().forEach(online -> online.playSound(online.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f));
        if (cleared == STAGES_TO_WIN) {
            Bukkit.broadcast(Component.text("Victory is yours! This run counts as a win now. ", NamedTextColor.GOLD, TextDecoration.BOLD)
                .append(Component.text("Keep going to see how far you get, or end it with /kys.", NamedTextColor.YELLOW).decoration(TextDecoration.BOLD, false)));
        }
        Bukkit.broadcast(Component.text("+ Everyone gets 2 extra hearts and is fully healed", NamedTextColor.GREEN));
        Bukkit.broadcast(Component.text("- Monsters are as strong as if two players had died: " + gameManager.mobMultiplier + "x health and damage" + (gameManager.isActive(Handicap.CALM) ? ", once the calm start is over" : ""), NamedTextColor.RED));

        gameManager.reviveEveryone();
        for (Player online : Bukkit.getOnlinePlayers()) {
            giveHearts(online);
            if (gameManager.isPlaying(online)) online.setHealth(online.getAttribute(Attribute.MAX_HEALTH).getValue());
        }
        gameManager.setObjective(next);
        offerCurses();
        openMenu(player);
    }

    private void giveHearts(Player player) {
        boolean inRun = GameManager.isGameWorld(player.getWorld()) && gameManager.playerHasJoined(player);
        double extra = inRun ? gameManager.getClearedObjectives().size() * HEALTH_PER_STAGE : 0;
        AugmentEffects.setModifier(player, Attribute.MAX_HEALTH, "stage_hearts", extra, AttributeModifier.Operation.ADD_NUMBER);
    }

    // ---------------------------------------------------------------- Curses

    /** One that's made for this, as long as there are any left, and the rest from the others. */
    public static List<Curse> pickOffer(List<Curse> curses) {
        List<Curse> left = new ArrayList<>(List.of(Curse.values()));
        left.removeAll(curses);
        Collections.shuffle(left);
        Stream<Curse> special = left.stream().filter(curse -> curse.augment() == null).limit(1);
        Stream<Curse> others = left.stream().filter(curse -> curse.augment() != null);
        return Stream.concat(special, others).limit(CURSES_OFFERED).toList();
    }

    private void offerCurses() {
        offer = pickOffer(gameManager.getCurses());
        offerGame = gameManager.getGameNumber();
        votes.clear();
        secondsLeft = SECONDS_TO_VOTE;
        Bukkit.broadcast(Component.text("Vote for the curse you get for the rest of the run: ", NamedTextColor.DARK_PURPLE)
            .append(Component.text("[click here or use /curse]", NamedTextColor.LIGHT_PURPLE).clickEvent(ClickEvent.runCommand("/curse")))
            .append(Component.text(" You have a minute.", NamedTextColor.GRAY)));
    }

    public List<Curse> getOffer() {
        return offer;
    }

    private record CurseMenu(List<Curse> curses) implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null; // Only used to recognise the menu
        }
    }

    /** Lets a player vote for a curse, if there's a vote going on. */
    public void openMenu(Player player) {
        if (offer.isEmpty()) {
            player.sendMessage("There's no curse to vote for right now.");
            return;
        }
        if (!gameManager.playerHasJoined(player)) {
            player.sendMessage("Only players in the run can vote.");
            return;
        }

        Inventory menu = Bukkit.createInventory(new CurseMenu(offer), 27, Component.text("Vote for a curse", NamedTextColor.DARK_PURPLE));
        for (int i = 0; i < offer.size(); i++) {
            Curse curse = offer.get(i);
            ItemStack item = new ItemStack(curse.icon());
            item.editMeta(meta -> {
                meta.displayName(Component.text(curse.title(), NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
                meta.setLore(Lore.wrap(ChatColor.GRAY, "", curse.description()));
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            });
            menu.setItem(FIRST_CURSE_SLOT + 2 * i, item);
        }
        player.openInventory(menu);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof CurseMenu(List<Curse> curses))) return;
        event.setCancelled(true);

        int index = event.getRawSlot() - FIRST_CURSE_SLOT;
        if (index < 0 || index % 2 != 0 || index / 2 >= curses.size()) return;
        if (offer == curses) {
            vote((Player) event.getWhoClicked(), curses.get(index / 2));
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof CurseMenu) event.setCancelled(true);
    }

    private List<Player> voters() {
        return Bukkit.getOnlinePlayers().stream().filter(gameManager::playerHasJoined).map(Player.class::cast).toList();
    }

    private boolean everyoneVoted() {
        List<Player> voters = voters();
        return !voters.isEmpty() && voters.stream().allMatch(player -> votes.containsKey(player.getUniqueId()));
    }

    /** Players can change their mind until the vote is over. */
    private void vote(Player player, Curse curse) {
        votes.put(player.getUniqueId(), curse);
        player.closeInventory();
        Bukkit.broadcast(Component.text(player.getName() + " voted for " + curse.title() + " ", NamedTextColor.LIGHT_PURPLE)
            .append(Component.text("(" + votes.size() + " of " + voters().size() + " votes)", NamedTextColor.GRAY)));
        if (everyoneVoted()) countVotes();
    }

    /** The one with the most votes, or a random one of them if it's a tie. */
    public static Curse winner(List<Curse> offer, Collection<Curse> votes) {
        int most = offer.stream().mapToInt(curse -> Collections.frequency(votes, curse)).max().orElse(0);
        List<Curse> tied = offer.stream().filter(curse -> Collections.frequency(votes, curse) == most).toList();
        return tied.get((int) (Math.random() * tied.size()));
    }

    private void countVotes() {
        Curse curse = winner(offer, votes.values());
        int forIt = Collections.frequency(votes.values(), curse);
        boolean tie = offer.stream().anyMatch(other -> other != curse && Collections.frequency(votes.values(), other) == forIt);
        String how = votes.isEmpty() ? "Nobody voted, so it's a random one: " : tie ? "It's a tie, so it was drawn at random: " : "The vote is in: ";
        offer = List.of();
        gameManager.addCurse(curse);
        augments.refresh();

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder() instanceof CurseMenu) online.closeInventory();
            if (!GameManager.isGameWorld(online.getWorld())) continue;
            online.showTitle(Title.title(Component.text(curse.title(), NamedTextColor.DARK_RED), Component.text(curse.description(), NamedTextColor.GRAY)));
            online.playSound(online.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.7f, 0.8f);
        }
        Bukkit.broadcast(Component.text(how + curse.title() + ". ", NamedTextColor.DARK_RED).append(Component.text(curse.description(), NamedTextColor.GRAY)));
    }
}
