package com.whymertech.worldresetondeath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import java.util.function.Supplier;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import com.whymertech.worldresetondeath.trials.Relics;
import com.whymertech.worldresetondeath.trials.TrialDifficulty;

/**
 * A page where anyone can change how the next run works, until the first player goes in. After that, players can only
 * change their own handicaps.
 */
public class SettingsMenu implements Listener, CommandExecutor {

    private static final int ROWS = 6;
    private static final int STATUS_SLOT = 4;
    private static final int BACK_SLOT = 45;
    private static final int STEPS_WITH_SHIFT = 5;
    private static final int DAMAGE_STEP = 5;
    private static final int RESOURCES_STEP = 5;
    private static final String TOGGLE = "Click to change";
    private static final String COUNT = "Left-click for more, right-click for less. Hold shift for bigger steps";

    /**
     * @param personal    whether it's about the player who looks at it, which means that it's never locked
     * @param value       what it's set to now, for this player
     * @param description what that does
     * @param change      changes it for a player, by this many steps. Settings with only two options ignore the steps
     */
    private record Setting(int slot, boolean personal, Supplier<Material> icon, String title, Function<Player, String> value,
                           Function<Player, String> description, String help, ObjIntConsumer<Player> change) {}

    /** The page that one player has open. */
    private static final class Page implements InventoryHolder {
        private final Player viewer;
        private final Inventory inventory;
        /** What the settings they've changed were before. */
        private final Map<Setting, String> before = new HashMap<>();

        private Page(Player viewer) {
            this.viewer = viewer;
            this.inventory = Bukkit.createInventory(this, ROWS * 9, Component.text("Settings", NamedTextColor.DARK_PURPLE));
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final GameManager gameManager;
    private final Augments augments;
    private final DifficultyScaler scaler;
    private final List<Setting> settings;

    public SettingsMenu(GameManager gameManager, Augments augments, DifficultyScaler scaler) {
        this.gameManager = gameManager;
        this.augments = augments;
        this.scaler = scaler;
        this.settings = createSettings();
    }

    private boolean isLocked() {
        return gameManager.hasBeenEntered();
    }

    // ---------------------------------------------------------------- The settings

    private List<Setting> createSettings() {
        GameManager game = gameManager;
        return List.of(
            handicap(10, Material.WHITE_BED, Handicap.CALM),
            handicap(11, Material.TOTEM_OF_UNDYING, Handicap.RESPAWN),
            new Setting(12, false, () -> Material.OAK_DOOR, "Home base", player -> onOrOff(potions() != HomeBase.OFF),
                player -> "A house at spawn that can revive dead players, if its dispenser has splash potions of weakness.", TOGGLE,
                (player, steps) -> game.setHomeBase(potions() == HomeBase.OFF ? HomeBase.DEFAULT_POTIONS : HomeBase.OFF)),
            new Setting(13, false, () -> Material.SPLASH_POTION, "Weakness potions", player -> potions() == HomeBase.OFF ? "no home base" : "" + potions(),
                player -> "How many the home base has in its ender chest at the start.", COUNT,
                (player, steps) -> {
                    if (potions() != HomeBase.OFF) game.setHomeBase(Math.clamp(potions() + steps, 0, HomeBase.MOST_POTIONS));
                }),
            new Setting(14, false, () -> Material.RAW_IRON, "Saved resources", player -> game.getSavedResources() == 0 ? "off" : game.getSavedResources() + "%",
                player -> "When a run ends, this much of what everyone found in it is added to what every next run starts with: ores, metals, gems, coal, redstone, and rare things like blaze rods and ender pearls. Off starts over.", COUNT,
                (player, steps) -> game.setSavedResources(Math.clamp(game.getSavedResources() + steps * RESOURCES_STEP, 0, 100))),
            new Setting(15, false, () -> Material.BLAZE_ROD, "Limit on rare resources", player -> onOrOff(game.areSavedResourcesLimited()),
                player -> "Of rare things, only so much can be saved: 4 blaze rods, 8 ender pearls, 2 wither skeleton skulls. Without it, runs may start with everything they need some day.", TOGGLE,
                (player, steps) -> game.setSavedResourcesLimited(!game.areSavedResourcesLimited())),

            new Setting(19, false, () -> Material.ENCHANTED_BOOK, "Augments", player -> game.getAugmentsPerDay() == 0 ? "off" : game.getAugmentsPerDay() + " a day",
                player -> "Every morning the world changes in a new way.", COUNT,
                (player, steps) -> {
                    int perDay = Math.clamp(game.getAugmentsPerDay() + steps, 0, Augments.MAX_PER_DAY);
                    if (perDay == 0) game.setAugmentsEnabled(false);
                    else game.setAugmentsPerDay(perDay);
                    augments.update();
                }),
            new Setting(20, false, () -> Material.ZOMBIE_HEAD, "Difficulty scaling", player -> onOrOff(game.isScalingEnabled()),
                player -> "Mobs get more dangerous every 2 nights, and ambush you from dark places.", TOGGLE,
                (player, steps) -> {
                    game.setScalingEnabled(!game.isScalingEnabled());
                    scaler.update();
                }),
            new Setting(21, false, () -> Material.LADDER, "Stages", player -> onOrOff(isLocked() ? game.isStaged() : game.areStagesEnabled()),
                player -> "One objective after another, and it gets harder after each one. When it's off, there's a single random objective.", TOGGLE,
                (player, steps) -> game.setStagesEnabled(!game.areStagesEnabled())),
            new Setting(22, false, game::getObjectiveMaterial, "Objective", player -> nameOf(game.getObjectiveMaterial()),
                player -> "What has to go in an ender chest" + (game.isStaged() ? " first." : " to win."), "Left-click for the next one, right-click for the one before",
                (player, steps) -> {
                    List<Material> all = ObjectiveManager.OBJECTIVES;
                    game.setObjective(all.get(Math.floorMod(all.indexOf(game.getObjectiveMaterial()) + Integer.signum(steps), all.size())));
                }),
            new Setting(23, false, () -> Material.GOLDEN_APPLE, "Reviving", player -> onOrOff(isLocked() ? game.isReviveEnabled() : game.isReviveEnabledForNewRuns()),
                player -> "Dead players leave a zombie behind, and weakness brings them back. When it's off, the run ends as soon as someone dies.", TOGGLE,
                (player, steps) -> game.setReviveEnabled(!game.isReviveEnabledForNewRuns())),
            new Setting(24, false, () -> Material.TRIAL_KEY, "Role unlocking", player -> onOrOff(game.areUnlocksEnabled()),
                player -> "Most roles have to be earned first. When it's off, everyone can pick any role.", TOGGLE,
                (player, steps) -> game.setUnlocksEnabled(!game.areUnlocksEnabled())),
            new Setting(25, false, () -> Material.DIAMOND_PICKAXE, "Miners start", player -> game.doMinersStartUnderground() ? "underground" : "at spawn",
                player -> "Deep underground, or at spawn like everyone else.", TOGGLE,
                (player, steps) -> game.setMinersStartUnderground(!game.doMinersStartUnderground())),

            new Setting(26, false, () -> Material.VAULT, "Relics per player", player -> relicLimit() == 0 ? "no limit" : "" + relicLimit(),
                player -> "How many relics from earlier runs each player can bring. Ones you win in this run come on top of that.", COUNT,
                (player, steps) -> game.setRelicLimit(Math.clamp(relicLimit() + steps, 0, Relics.MOST_RELICS))),

            new Setting(28, false, () -> Material.TRIAL_SPAWNER, "Trials", player -> game.getTrialDifficulty().title(),
                player -> "Easy has more time and fewer monsters, and hard has less time and more monsters.", "Left-click for harder, right-click for easier",
                (player, steps) -> {
                    TrialDifficulty[] all = TrialDifficulty.values();
                    game.setTrialDifficulty(all[Math.clamp(game.getTrialDifficulty().ordinal() + Integer.signum(steps), 0, all.length - 1)]);
                }),

            new Setting(29, false, () -> Material.DRAGON_HEAD, "Bosses", player -> (isLocked() ? game.hasHardBosses() : game.areBossesHardForNewRuns()) ? "hard" : "normal",
                player -> "Hard gives the Ender Dragon and the Wither new powers, and makes their fights much longer. Normal is like ordinary Minecraft.", TOGGLE,
                (player, steps) -> game.setHardBosses(!game.areBossesHardForNewRuns())),

            new Setting(37, true, () -> Material.RED_BED, "Always respawning", player -> onOrOff(game.alwaysRespawns(player)),
                player -> "When you die, you come back with your items instead of leaving a zombie behind.", TOGGLE,
                (player, steps) -> game.setPlayerHandicap(player.getUniqueId(), game.getPlayerHandicap(player).withRespawns(!game.alwaysRespawns(player)))),
            new Setting(38, true, () -> Material.SHIELD, "Damage reduction", player -> damageReduction(player) == 0 ? "off" : damageReduction(player) + "%",
                player -> "You take this much less damage from everything except falling out of the world.", COUNT,
                (player, steps) -> game.setPlayerHandicap(player.getUniqueId(),
                    game.getPlayerHandicap(player).withDamageReduction(Math.clamp(damageReduction(player) + steps * DAMAGE_STEP, 0, 100)))));
    }

    private Setting handicap(int slot, Material icon, Handicap handicap) {
        return new Setting(slot, false, () -> icon, handicap.title(), player -> nights(handicap) == 0 ? "off" : nights(handicap) == 1 ? "1 night" : nights(handicap) + " nights",
            player -> handicap.description(Math.max(1, nights(handicap))), COUNT,
            (player, steps) -> gameManager.setHandicap(handicap, Math.clamp(nights(handicap) + steps, 0, Handicap.MOST_NIGHTS)));
    }

    private int nights(Handicap handicap) {
        return isLocked() ? gameManager.getHandicapNights(handicap) : gameManager.getHandicapNightsForNewRuns(handicap);
    }

    private int potions() {
        return isLocked() ? gameManager.getHomeBasePotions() : gameManager.getHomeBasePotionsForNewRuns();
    }

    private int relicLimit() {
        return isLocked() ? gameManager.getRelicLimit() : gameManager.getRelicLimitForNewRuns();
    }

    private int damageReduction(Player player) {
        return gameManager.getPlayerHandicap(player).damageReduction();
    }

    private static String onOrOff(boolean enabled) {
        return enabled ? "on" : "off";
    }

    private static String nameOf(Material material) {
        String name = material.getKey().getKey().replace('_', ' ');
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    // ---------------------------------------------------------------- The page

    public void open(Player player) {
        Page page = new Page(player);
        draw(page);
        player.openInventory(page.getInventory());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player player) open(player);
        else sender.sendMessage("Only players can use this command.");
        return true;
    }

    private void draw(Page page) {
        Inventory inventory = page.getInventory();
        inventory.setItem(STATUS_SLOT, isLocked()
            ? MenuIcon.create(Material.RED_DYE, ChatColor.RED + "Locked", Lore.wrap(ChatColor.GRAY, "", "Someone has joined this run, so only your own handicaps can still change. The rest opens up again when a new run starts."))
            : MenuIcon.create(Material.LIME_DYE, ChatColor.GREEN + "Open", Lore.wrap(ChatColor.GRAY, "", "Anyone can change these until the first player joins the run. They stay like this for later runs too.")));
        inventory.setItem(9, MenuIcon.create(Material.OAK_SIGN, ChatColor.GOLD + "Handicaps for everyone", List.of()));
        inventory.setItem(18, MenuIcon.create(Material.OAK_SIGN, ChatColor.GOLD + "The run", List.of()));
        inventory.setItem(36, MenuIcon.create(Material.OAK_SIGN, ChatColor.GOLD + "Your own handicaps", Lore.wrap(ChatColor.GRAY, "", "You can change these at any time. They're only for you.")));
        // Players who are in the run already have a role
        if (!gameManager.playerHasJoined(page.viewer)) inventory.setItem(BACK_SLOT, MenuIcon.create(Material.ENDER_PEARL, ChatColor.WHITE + "Role Selector", List.of()));
        for (Setting setting : settings) inventory.setItem(setting.slot(), createItem(page.viewer, setting));
    }

    private ItemStack createItem(Player player, Setting setting) {
        boolean locked = isLocked() && !setting.personal();
        String value = setting.value().apply(player);
        boolean off = value.equals("off") || value.equals("no home base");

        List<String> lore = new ArrayList<>(Lore.wrap(ChatColor.GRAY, "", setting.description().apply(player)));
        lore.addAll(Lore.wrap(locked ? ChatColor.RED : ChatColor.YELLOW, "", locked ? "Locked during this run" : setting.help()));
        return MenuIcon.create(setting.icon().get(), ChatColor.WHITE + setting.title() + ": " + (off ? ChatColor.RED : ChatColor.GREEN) + value, lore);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Page page)) return;
        event.setCancelled(true);
        if (!page.getInventory().equals(event.getClickedInventory())) return;

        if (event.getSlot() == BACK_SLOT) {
            if (event.getCurrentItem() != null) page.viewer.performCommand("role"); // Opens the role selector
            return;
        }
        int steps = stepsFor(event.getClick());
        if (steps == 0) return;
        settings.stream().filter(setting -> setting.slot() == event.getSlot()).findFirst().ifPresent(setting -> change(page, setting, steps));
    }

    /** Fast clicking also sends double clicks, on top of the normal ones. Those and anything else don't count. */
    private static int stepsFor(ClickType click) {
        return switch (click) {
            case LEFT -> 1;
            case RIGHT -> -1;
            case SHIFT_LEFT -> STEPS_WITH_SHIFT;
            case SHIFT_RIGHT -> -STEPS_WITH_SHIFT;
            default -> 0;
        };
    }

    private void change(Page page, Setting setting, int steps) {
        // Someone may have joined since they opened the page
        if (setting.personal() || !isLocked()) {
            page.before.putIfAbsent(setting, setting.value().apply(page.viewer));
            setting.change().accept(page.viewer, steps);
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Page open) draw(open);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Page) event.setCancelled(true);
    }

    /** Tells everyone what changed, but only once they're done. */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof Page page)) return;

        List<Component> changes = new ArrayList<>();
        for (Setting setting : settings) {
            String before = page.before.get(setting);
            String now = setting.value().apply(page.viewer);
            if (before == null || before.equals(now)) continue;
            String title = (setting.personal() ? "For " + page.viewer.getName() + " only: " : "") + setting.title();
            changes.add(Component.text("- " + title + ": ", NamedTextColor.GRAY).append(Component.text(now, NamedTextColor.WHITE)));
        }
        if (changes.isEmpty()) return;
        Bukkit.broadcast(Component.text(page.viewer.getName() + " changed the settings:", NamedTextColor.GOLD));
        changes.forEach(Bukkit::broadcast);
    }
}
