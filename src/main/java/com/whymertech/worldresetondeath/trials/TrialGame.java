package com.whymertech.worldresetondeath.trials;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.building.LentItems;
import com.whymertech.worldresetondeath.challenges.Arenas;
import com.whymertech.worldresetondeath.challenges.Fight;

/** One trial that's in the world. There's one chance: it's gone after winning or losing it. */
abstract class TrialGame extends Fight {

    private enum Phase { WAITING, RUNNING, WON, LOST }

    /** What happens with the rest of the run after a trial. */
    interface Outcome {
        void onWin(TrialGame game, List<Player> winners);

        void onLoss(TrialGame game);

        /** Called when something about the place has changed that has to be undone later. */
        void onPlaceChange(TrialGame game);
    }

    private static final int SECONDS_TO_LEAVE = 20;
    private static final double MORE_PER_PLAYER = 0.5;

    private record Armor(EquipmentSlot slot, ItemStack item) {}

    final Trial trial;
    final TrialPlace place;
    protected final Outcome outcome;
    private final Set<Block> props = new HashSet<>();
    private final Set<Entity> guests = new HashSet<>();
    /** What people wore where they now have something borrowed. */
    private final Map<UUID, Armor> takenOff = new HashMap<>();
    private Phase phase = Phase.WAITING;
    private int secondsToLeave;

    protected TrialGame(Plugin plugin, GameManager gameManager, Trial trial, TrialPlace place, Outcome outcome) {
        super(plugin, gameManager);
        this.trial = trial;
        this.place = place;
        this.outcome = outcome;
    }

    // ---------------------------------------------------------------- What each trial does

    /** Called once everyone is in it. */
    protected abstract void onStart(List<Player> players);

    /** Called every second while it's going on. */
    protected abstract void onSecond();

    /** Called every tick, also when it isn't going on. */
    void onTick() {}

    /** For a trial in the sky. */
    boolean allowsGliding() {
        return false;
    }

    boolean allowsThrowing(Projectile projectile) {
        return false;
    }

    /** Takes in a monster that showed up on its own, like a small slime. */
    void takeIn(Mob monster) {
        adopt(monster);
    }

    void onMonsterHurt(LivingEntity monster, EntityDamageEvent event) {
        if (!(event instanceof EntityDamageByEntityEvent hit)) return;
        // They don't get in each other's way
        boolean byAnother = hit.getDamageSource().getCausingEntity() instanceof Mob other && monsters.contains(other);
        if (byAnother || isProjectileProof(monster) && hit.getDamager() instanceof Projectile) event.setCancelled(true);
    }

    /** Whether someone may use this relic in there. In the sky, some would skip everything. */
    boolean allows(Relic relic) {
        return !(place instanceof SkyPlace);
    }

    /** Whether the door closes when it starts. */
    protected boolean closesDoor() {
        return true;
    }

    /** What winners hear about getting away from there. */
    protected String ending() {
        return "This place disappears in " + SECONDS_TO_LEAVE + " seconds, and then you're back outside.";
    }

    /** Called when someone in the trial clicks a block. Returns whether that did something. */
    boolean onClick(Player player, Block block) {
        return false;
    }

    boolean onClick(Player player, Entity entity) {
        return guests.contains(entity);
    }

    /** Called when something gets hurt that came along with the trial but isn't a monster. */
    void onGuestHurt(Entity guest, EntityDamageEvent event) {
        event.setCancelled(true);
    }

    void onGuestDeath(Entity guest) {}

    boolean isGuest(Entity entity) {
        return guests.contains(entity);
    }

    /** Blocks that are only there during the trial. */
    boolean isProp(Block block) {
        return props.contains(block);
    }

    protected void putProp(Block block, Material material) {
        block.setType(material, false);
        props.add(block);
    }

    protected void removeProp(Block block) {
        if (props.remove(block)) block.setType(Material.AIR, false);
    }

    /** Adds someone or something that goes when the trial is over. */
    protected <E extends Entity> E addGuest(Location location, Class<E> type, Consumer<E> setUp) {
        E guest = world().spawn(location, type, false, entity -> {
            entity.setPersistent(false);
            entity.getPersistentDataContainer().set(Arenas.ARENA_MOB, PersistentDataType.BOOLEAN, true);
            setUp.accept(entity);
        });
        guests.add(guest);
        return guest;
    }

    protected void removeGuest(Entity guest) {
        guests.remove(guest);
        guest.remove();
    }

    protected TextDisplay addLabel(Location location, String text) {
        return addGuest(location, TextDisplay.class, label -> {
            label.setBillboard(Display.Billboard.CENTER);
            label.text(Component.text(text, NamedTextColor.GOLD));
        });
    }

    @Override
    protected void clearFight() {
        super.clearFight();
        List.copyOf(props).forEach(this::removeProp);
        List.copyOf(guests).forEach(this::removeGuest);
    }

    /** How many free slots everyone needs for what they borrow. */
    protected int slotsNeeded() {
        return 0;
    }

    // ---------------------------------------------------------------- The place

    @Override
    public TrialPlace ground() {
        return place;
    }

    @Override
    protected World world() {
        return place.center().getWorld();
    }

    @Override
    public boolean isFighting() {
        return phase == Phase.RUNNING;
    }

    /** Whether it can still be won. */
    boolean isOpen() {
        return phase == Phase.WAITING || phase == Phase.RUNNING;
    }

    // ---------------------------------------------------------------- Starting and ending

    /** Called when someone clicks the altar. */
    void tryToStart(Player player) {
        if (phase != Phase.WAITING) return;
        List<Player> inside = world().getPlayers().stream().filter(gameManager::isPlaying)
            .filter(other -> !gameManager.isFighting(other) && place.isInRoom(other.getLocation())).toList();
        if (!inside.contains(player)) return; // They're in another fight
        for (Player other : inside) {
            if (countFreeSlots(other) >= slotsNeeded()) continue;
            String who = other.equals(player) ? "You need " : other.getName() + " needs ";
            player.sendMessage(Component.text(who + slotsNeeded() + (slotsNeeded() == 1 ? " free slot" : " free slots") + " for what this trial lends you.", NamedTextColor.RED));
            return;
        }

        phase = Phase.RUNNING;
        addFighters(inside);
        for (Player fighter : inside) {
            fighter.showTitle(Title.title(Component.text(trial.title(), NamedTextColor.GOLD), Component.text("The prize: " + trial.prize().title(), NamedTextColor.YELLOW)));
            fighter.playSound(fighter.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_0, 1, 1);
        }
        for (Enemy enemy : world().getEntitiesByClass(Enemy.class)) {
            if (place.contains(enemy.getLocation())) enemy.remove(); // Anything that got in earlier isn't part of this
        }
        if (closesDoor()) place.close();
        tellFighters(Component.text(trial.goal(), NamedTextColor.YELLOW));
        tellFighters(Component.text("If you die in here you only lose the trial, not the run.", NamedTextColor.GRAY));
        onStart(inside);
    }

    private static long countFreeSlots(Player player) {
        long free = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.isEmpty()) free++;
        }
        return free;
    }

    protected void win() {
        if (phase != Phase.RUNNING) return;
        List<Player> winners = onlineFighters();
        phase = Phase.WON;
        clearFight();
        place.open();
        secondsToLeave = SECONDS_TO_LEAVE;
        for (Player winner : winners) {
            winner.showTitle(Title.title(Component.text("Trial won!", NamedTextColor.GREEN), Component.text(trial.prize().title(), NamedTextColor.AQUA),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofSeconds(1))));
            winner.playSound(winner.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1, 1);
            winner.sendMessage(Component.text(ending(), NamedTextColor.GRAY));
        }
        outcome.onWin(this, winners);
    }

    protected void lose() {
        if (phase != Phase.RUNNING) return;
        phase = Phase.LOST;
        clearFight();
        outcome.onLoss(this);
    }

    @Override
    protected void onNobodyLeft() {
        lose();
    }

    @Override
    protected String consolation(boolean over) {
        return over ? "The trial is lost." : "Your team can still win it!";
    }

    /** Stops without losing, because the server is about to stop or the run is over. */
    void shutDown() {
        if (phase != Phase.RUNNING) return;
        phase = Phase.WAITING;
        clearFight();
        place.open();
    }

    /** Called right before the place goes. Everyone who's still there ends up outside. */
    void empty() {
        shutDown();
        rescueBelongings();
    }

    // ---------------------------------------------------------------- Every second

    /** Returns false once the place can go. */
    boolean everySecond() {
        switch (phase) {
            case WAITING -> {
                for (Player player : world().getPlayers()) {
                    if (gameManager.isPlaying(player) && place.isInRoom(player.getLocation())) {
                        player.sendActionBar(Component.text("Right-click the lodestone when everyone is here. You only get one try", NamedTextColor.GOLD));
                    }
                }
            }
            case RUNNING -> {
                removeWhoLeft();
                if (phase == Phase.RUNNING) checkMonsters();
                if (phase == Phase.RUNNING) onSecond();
            }
            case WON -> {
                return --secondsToLeave > 0;
            }
            case LOST -> {
                return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- Helpers

    /** The same as for arenas. */
    protected double playerFactor() {
        return 1 + MORE_PER_PLAYER * (Math.max(1, tookPart.size()) - 1);
    }

    protected static String time(int seconds) {
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }

    protected void updateBar(String text, double progress) {
        bar.name(Component.text(text, NamedTextColor.GOLD));
        bar.progress((float) Math.clamp(progress, 0, 1));
    }

    @Override
    protected void summonHelpers() {
        for (int i = monsters.size(); i < 5; i++) spawn(EntityType.ZOMBIE, findSpawn());
    }

    /** Lends something that isn't worn. */
    protected void lend(Player player, ItemStack item) {
        player.getInventory().addItem(Relics.bind(LentItems.mark(item)));
    }

    protected void lend(Player player, Relic relic) {
        lend(player, relic.create(0));
    }

    /** Puts on something borrowed. What they wore there goes in their inventory until it's over. */
    protected void lendArmor(Player player, EquipmentSlot slot, Relic relic) {
        PlayerInventory inventory = player.getInventory();
        ItemStack worn = inventory.getItem(slot);
        inventory.setItem(slot, LentItems.mark(relic.create(0)));
        if (worn == null || worn.isEmpty()) return;
        takenOff.put(player.getUniqueId(), new Armor(slot, worn.clone()));
        inventory.addItem(worn);
    }

    @Override
    protected void onOut(Player player) {
        LentItems.takeBack(player);
        Armor armor = takenOff.remove(player.getUniqueId());
        PlayerInventory inventory = player.getInventory();
        if (armor == null || inventory.getItem(armor.slot()) != null && !inventory.getItem(armor.slot()).isEmpty()) return;
        for (int slot = 0; slot < inventory.getStorageContents().length; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || !item.isSimilar(armor.item())) continue;
            inventory.setItem(slot, null);
            inventory.setItem(armor.slot(), item);
            return;
        }
    }
}
