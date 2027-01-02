package com.whymertech.worldresetondeath.training;

import com.whymertech.worldresetondeath.DifficultyScaler;
import com.whymertech.worldresetondeath.Lore;
import com.whymertech.worldresetondeath.MenuIcon;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.listeners.LobbyItemListener;
import com.whymertech.worldresetondeath.trials.PracticeTrial;
import com.whymertech.worldresetondeath.trials.Trial;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

/** The two items that everyone has in a training room, and the menus behind them. */
final class ControlPanel implements Listener {

    private enum Page { MAIN, ROLES, INVITE, TRIALS }

    private record Menu(Page page, List<Runnable> actions) implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null; // Only used to recognise the menu
        }
    }

    private static final NamespacedKey KEY = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "training_item");
    private static final String PANEL = "panel";
    private static final String LEAVE = "leave";
    private static final int PANEL_SLOT = 7;
    private static final int LEAVE_SLOT = 8;

    private static final int SIZE = 54;
    private static final int[] NIGHTS = {1, 5, 10, 20};
    static final int STRONGEST_RELIC = 5;
    private static final Map<EntityType, Material> MONSTERS = Map.ofEntries(
        Map.entry(EntityType.ZOMBIE, Material.ZOMBIE_SPAWN_EGG), Map.entry(EntityType.SKELETON, Material.SKELETON_SPAWN_EGG),
        Map.entry(EntityType.SPIDER, Material.SPIDER_SPAWN_EGG), Map.entry(EntityType.CREEPER, Material.CREEPER_SPAWN_EGG),
        Map.entry(EntityType.ENDERMAN, Material.ENDERMAN_SPAWN_EGG), Map.entry(EntityType.WITCH, Material.WITCH_SPAWN_EGG),
        Map.entry(EntityType.PILLAGER, Material.PILLAGER_SPAWN_EGG), Map.entry(EntityType.VINDICATOR, Material.VINDICATOR_SPAWN_EGG),
        Map.entry(EntityType.DROWNED, Material.DROWNED_SPAWN_EGG), Map.entry(EntityType.CAVE_SPIDER, Material.CAVE_SPIDER_SPAWN_EGG),
        Map.entry(EntityType.BLAZE, Material.BLAZE_SPAWN_EGG), Map.entry(EntityType.WITHER_SKELETON, Material.WITHER_SKELETON_SPAWN_EGG));
    private static final List<EntityType> MONSTER_ORDER = List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER, EntityType.CREEPER, EntityType.ENDERMAN,
        EntityType.WITCH, EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.DROWNED, EntityType.CAVE_SPIDER, EntityType.BLAZE, EntityType.WITHER_SKELETON);
    private static final int[] MONSTER_SLOTS = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32};

    /** Enough to try what every role can do. */
    private static final List<Material> SUPPLIES = List.of(
        Material.BREAD, Material.COOKED_BEEF, Material.GOLDEN_APPLE, Material.GOLDEN_CARROT, Material.PUMPKIN_PIE, Material.MELON_SLICE, Material.RED_MUSHROOM, Material.BROWN_MUSHROOM, Material.ROTTEN_FLESH,
        Material.WHEAT, Material.EGG, Material.SUGAR, Material.PUMPKIN, Material.BEETROOT, Material.BOWL, Material.BONE_MEAL, Material.WHEAT_SEEDS, Material.CARROT,
        Material.ARROW, Material.BOW, Material.SHIELD, Material.STRING, Material.STICK, Material.LEATHER, Material.PAPER, Material.GUNPOWDER, Material.FIREWORK_ROCKET,
        Material.COAL, Material.IRON_INGOT, Material.GOLD_INGOT, Material.DIAMOND, Material.EMERALD, Material.LAPIS_LAZULI, Material.REDSTONE, Material.QUARTZ, Material.EXPERIENCE_BOTTLE,
        Material.IRON_SWORD, Material.IRON_PICKAXE, Material.IRON_AXE, Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS, Material.BOOK, Material.OAK_BOAT,
        Material.OAK_PLANKS, Material.COBBLESTONE, Material.GLASS, Material.TORCH, Material.WATER_BUCKET);

    private final Training training;

    ControlPanel(Training training) {
        this.training = training;
    }

    // ---------------------------------------------------------------- The items

    private static ItemStack createItem(Material material, String id, String name, String description) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(Component.text(name, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
            meta.setLore(Lore.wrap(ChatColor.GRAY, "", description));
            meta.setMaxStackSize(1);
            meta.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, id);
        });
        return item;
    }

    private static String idOf(ItemStack item) {
        return item == null || item.isEmpty() ? null : item.getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
    }

    /**
     * Puts both where they belong. Whatever is there instead goes somewhere else, if there's room.
     *
     * @param hasPanel whether they get more than the one to leave
     */
    static void giveItems(Player player, boolean hasPanel) {
        PlayerInventory inventory = player.getInventory();
        if (hasPanel) put(inventory, PANEL_SLOT, PANEL, () -> createItem(Material.COMPARATOR, PANEL, "Control Panel", "Right-click to change your role, call monsters and everything else."));
        else take(inventory, PANEL);
        put(inventory, LEAVE_SLOT, LEAVE, () -> createItem(Material.BARRIER, LEAVE, "Back to where you were", "Right-click to leave. You get everything back that you had before."));
    }

    private static void take(PlayerInventory inventory, String id) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (id.equals(idOf(inventory.getItem(slot)))) inventory.setItem(slot, null);
        }
    }

    private static void put(PlayerInventory inventory, int place, String id, Supplier<ItemStack> item) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (slot != place && id.equals(idOf(inventory.getItem(slot)))) inventory.setItem(slot, null);
        }
        ItemStack there = inventory.getItem(place);
        if (id.equals(idOf(there))) return;
        inventory.setItem(place, item.get());
        if (there != null && !there.isEmpty()) inventory.addItem(there);
    }

    /** For anyone who isn't practicing anymore. There shouldn't be any, but these could never be thrown away. */
    static void takeItems(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (idOf(inventory.getItem(slot)) != null) inventory.setItem(slot, null);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent event) {
        String id = idOf(event.getItem());
        if (id == null) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!event.getAction().isRightClick() || !training.isIn(player)) return;
        if (id.equals(PANEL)) open(player);
        else training.leaveSoon(player);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (idOf(event.getItemDrop().getItemStack()) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (idOf(event.getMainHandItem()) != null || idOf(event.getOffHandItem()) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (idOf(event.getItemInHand()) != null) event.setCancelled(true);
    }

    // ---------------------------------------------------------------- The menus

    private static final class Builder {

        private final List<Runnable> actions = new ArrayList<>();
        private final Inventory inventory;

        private Builder(Page page, String title) {
            for (int i = 0; i < SIZE; i++) actions.add(null);
            inventory = Bukkit.createInventory(new Menu(page, actions), SIZE, Component.text(title, NamedTextColor.DARK_PURPLE));
        }

        private void button(int slot, Material icon, String name, String description, Runnable action) {
            button(slot, MenuIcon.create(icon, ChatColor.GOLD + name, Lore.wrap(ChatColor.GRAY, "", description)), action);
        }

        private void button(int slot, ItemStack icon, Runnable action) {
            inventory.setItem(slot, icon);
            actions.set(slot, action);
        }
    }

    /** Whether one of the menus is in the way of everything else. */
    static boolean isOpenFor(Player player) {
        return player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu;
    }

    void open(Player player) {
        Practice practice = training.practiceOf(player);
        Area area = practice.area;
        TrainingRoom room = practice.room;
        Builder menu = new Builder(Page.MAIN, "Control Panel");

        menu.button(0, LobbyItemListener.icons().getOrDefault(training.menuName(practice.role), Material.PLAYER_HEAD), "Role: " + training.menuName(practice.role),
            "Click to change it. Ones you haven't unlocked work here too.", () -> openRoles(player));
        menu.button(1, Material.CHEST, "Supplies", "Food, tools and everything else that you may need to try something.", () -> {
            if (!training.isBusy(player)) openSupplies(player);
        });
        menu.button(2, Material.NETHER_STAR, "Relics", "Go to the hall with every relic. Click on a stand to take one or put it back.", () -> training.go(player, Yard.HALL_START));
        menu.button(3, Material.FEATHER, "High platform", "Go 30 blocks up, to jump or fly from there.", () -> training.go(player, Yard.PLATFORM));
        menu.button(5, Material.GOLDEN_APPLE, "Full health and food", "", () -> {
            if (!training.isBusy(player)) training.refresh(practice);
        });
        menu.button(6, Material.CLOCK, "No more waiting", "Everything that you have to wait for is ready again.", () -> {
            if (!training.isBusy(player)) training.makeReady(player);
        });
        boolean isOwner = room.owner.equals(player.getUniqueId());
        menu.button(7, Material.TNT, "Start the room over", isOwner ? "Everything in it is like new again. Takes a few seconds." : "Only whoever's room this is can do that.", () -> training.startOver(player));
        menu.button(8, Material.PLAYER_HEAD, "Invite someone", "Up to " + Training.MOST_PLAYERS + " players can be in a room.", () -> openInvite(player));

        menu.button(10, Material.TARGET, "Role yard", "Something to try for every role.", () -> training.go(player, Yard.START));
        menu.button(11, Material.ROTTEN_FLESH, "Graveyard", "Practice how to bring someone back who's dead.", () -> training.go(player, Graveyard.START));
        menu.button(12, Material.TORCH, "Night street", "See where ambushes come from, and keep them away with light.", () -> training.go(player, Street.START));
        menu.button(13, Material.LEATHER_BOOTS, "First steps", "A whole run in 5 minutes, for someone new.", () -> training.go(player, FirstSteps.START));
        menu.button(14, Material.TRIDENT, "Practice a trial", "Nothing to lose, and nothing to win.", () -> openTrials(player));
        if (area instanceof Yard) {
            boolean learning = practice.lesson != null;
            menu.button(16, Material.WRITABLE_BOOK, learning ? "Skip the tasks" : "Show me the tasks", learning ? "Just try whatever you want. You can come back to them here." : "3 things to try with your role.", () -> {
                player.closeInventory();
                if (learning) training.lessons().stop(practice);
                else training.lessons().begin(practice);
            });
        }

        // A trial brings its own
        for (int i = 0; i < MONSTER_SLOTS.length && !(area instanceof TrialGround); i++) {
            EntityType type = MONSTER_ORDER.get(i);
            menu.button(MONSTER_SLOTS[i], MONSTERS.get(type), nameOf(type), "Click to call " + (room.monsterCount == 1 ? "one." : room.monsterCount + " of them."), () -> {
                if (!area.spawn(type)) player.sendActionBar(Component.text("There are too many monsters already", NamedTextColor.RED));
            });
        }
        if (area instanceof Yard yard) menu.button(33, Material.ARMOR_STAND, "Dummy", "Stands still, and shows how much damage you do.", yard::putDummy);
        if (!(area instanceof TrialGround)) menu.button(34, Material.STRUCTURE_VOID, "Remove all monsters", "", area::removeMonsters);

        menu.button(37, count(Material.BONE, "Monsters at once: " + room.monsterCount, "From 1 to 5.", room.monsterCount), () -> {
            room.monsterCount = room.monsterCount % 5 + 1;
            open(player);
        });
        menu.button(38, Material.SKELETON_SKULL, "Monsters are like on night " + nightOf(room), strength(room), () -> {
            room.nights = NIGHTS[(indexOfNight(room) + 1) % NIGHTS.length];
            area.updateMonsters();
            open(player);
        });
        menu.button(39, room.night ? Material.BLACK_BED : Material.SUNFLOWER, room.night ? "It's night" : "It's day", "Click to change it.", () -> {
            room.night = !room.night;
            training.updateSky(room);
            open(player);
        });
        menu.button(40, room.rain ? Material.WATER_BUCKET : Material.BUCKET, room.rain ? "It's raining" : "It's dry", "Click to change it.", () -> {
            room.rain = !room.rain;
            training.updateSky(room);
            open(player);
        });
        menu.button(41, count(Material.ANVIL, "Relics are like after " + room.relicStrength + (room.relicStrength == 1 ? " objective" : " objectives"),
            "Weapons and armor get stronger with every objective that's cleared in a run.", room.relicStrength), () -> {
            room.relicStrength = (room.relicStrength + 1) % (STRONGEST_RELIC + 1);
            training.updateRelics(room);
            open(player);
        });
        menu.button(53, Material.BARRIER, "Leave", "You get everything back that you had before.", () -> training.leaveSoon(player));
        player.openInventory(menu.inventory);
    }

    private static ItemStack count(Material icon, String name, String description, int amount) {
        ItemStack item = MenuIcon.create(icon, ChatColor.GOLD + name, Lore.wrap(ChatColor.GRAY, "", description + " Click to change it."));
        item.setAmount(Math.max(1, amount));
        return item;
    }

    private static int indexOfNight(TrainingRoom room) {
        for (int i = 0; i < NIGHTS.length; i++) {
            if (NIGHTS[i] == room.nights) return i;
        }
        return 0;
    }

    private static int nightOf(TrainingRoom room) {
        return NIGHTS[indexOfNight(room)];
    }

    private static String strength(TrainingRoom room) {
        long faster = DifficultyScaler.percentFaster(DifficultyScaler.normalLevel(room.nights));
        return (faster == 0 ? "They have their normal speed." : "They move " + faster + "% faster.") + " Click to change it.";
    }

    private static String nameOf(EntityType type) {
        String name = type.getKey().getKey().replace('_', ' ');
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    void openRoles(Player player) {
        Builder menu = new Builder(Page.ROLES, "Try a role");
        int i = 0;
        for (Map.Entry<String, Material> role : LobbyItemListener.icons().entrySet()) {
            int slot = 10 + i / 7 * 9 + i % 7;
            List<String> lore = new ArrayList<>();
            training.summaryOf(player, role.getKey()).forEach(line -> lore.add((line.startsWith("-") ? ChatColor.RED : ChatColor.GREEN) + line));
            menu.button(slot, MenuIcon.create(role.getValue(), ChatColor.GOLD + role.getKey(), lore), () -> {
                player.closeInventory();
                training.changeRole(player, role.getKey());
            });
            i++;
        }
        menu.button(45, Material.COMPARATOR, "Back to the control panel", "", () -> open(player));
        player.openInventory(menu.inventory);
    }

    void openTrials(Player player) {
        Builder menu = new Builder(Page.TRIALS, "Practice a trial");
        int i = 0;
        for (Trial trial : PracticeTrial.allowedFor(player)) {
            menu.button(10 + i / 7 * 9 + i % 7, trial.prize().material(), trial.title(), trial.goal() + " Good to have: " + trial.bring() + ".", () -> training.go(player, TrialGround.START.with(trial)));
            i++;
        }
        menu.button(45, Material.COMPARATOR, "Back to the control panel", "", () -> open(player));
        menu.button(49, Material.PAPER, "What about the others?", "These work like in a run. Every other trial has to be faced for real.", () -> {});
        player.openInventory(menu.inventory);
    }

    private void openInvite(Player player) {
        Builder menu = new Builder(Page.INVITE, "Invite someone");
        int slot = 0;
        for (Player other : training.invitable(player)) {
            if (slot >= 45) break;
            menu.button(slot++, Material.PLAYER_HEAD, other.getName(), "Click to invite them into this room.", () -> {
                player.closeInventory();
                training.invite(player, other);
            });
        }
        if (slot == 0) menu.button(22, Material.STRUCTURE_VOID, "Nobody can come right now", "Players can come from the lobby, or while they wait to be revived.", () -> {});
        menu.button(45, Material.COMPARATOR, "Back to the control panel", "", () -> open(player));
        player.openInventory(menu.inventory);
    }

    /** A chest that's full again every time. Nothing in it can ever leave the room. */
    private void openSupplies(Player player) {
        Inventory supplies = Bukkit.createInventory(null, SIZE, Component.text("Supplies"));
        for (Material type : SUPPLIES) supplies.addItem(new ItemStack(type, Math.min(32, type.getMaxStackSize())));
        player.openInventory(supplies);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(InventoryClickEvent event) {
        Player player = (Player) event.getWhoClicked();
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu menu) {
            event.setCancelled(true);
            int slot = event.getRawSlot();
            Runnable action = slot >= 0 && slot < SIZE ? menu.actions().get(slot) : null;
            // They may have been moved out of there with the menu still open
            if (action == null || !training.isIn(player) || event.getClick() == ClickType.DOUBLE_CLICK) return;
            // Opening another menu or moving someone isn't safe in the middle of a click
            Bukkit.getScheduler().runTask(training.plugin(), () -> {
                if (training.isIn(player) && player.isOnline()) action.run();
            });
            return;
        }
        ItemStack swapped = event.getClick() == ClickType.NUMBER_KEY ? player.getInventory().getItem(event.getHotbarButton()) : null;
        if (idOf(event.getCurrentItem()) != null || idOf(event.getCursor()) != null || idOf(swapped) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu || idOf(event.getOldCursor()) != null) event.setCancelled(true);
    }
}
