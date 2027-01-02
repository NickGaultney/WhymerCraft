package com.whymertech.worldresetondeath;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

/** A page with what a player has done in all of their runs together. */
public class StatsMenu implements Listener, TabExecutor {

    private static final int ROWS = 6;
    private static final int HEAD_SLOT = 4;
    private static final int TOP = 3;

    private static final double CM_PER_BLOCK = 100;
    /** Minecraft counts damage in tenths of half a heart. */
    private static final double DAMAGE_PER_HEART = 20;
    private static final int MARATHON = 42195;
    private static final int EVEREST = 8849;

    private static final List<Material> BLOCKS = Arrays.stream(Material.values()).filter(material -> !material.isLegacy() && material.isBlock() && !material.isAir()).toList();
    private static final List<Material> ITEMS = Arrays.stream(Material.values()).filter(material -> !material.isLegacy() && material.isItem() && !material.isAir()).toList();
    private static final List<EntityType> MOBS = Arrays.stream(EntityType.values()).filter(type -> type != EntityType.UNKNOWN && type != EntityType.PLAYER && type.isAlive()).toList();
    private static final List<EntityType> BOSSES = List.of(EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.WARDEN, EntityType.ELDER_GUARDIAN);

    private record Page(Inventory[] inventories) implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return inventories[0];
        }
    }

    private final GameManager gameManager;

    public StatsMenu(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public void open(Player viewer, Player subject) {
        Page page = new Page(new Inventory[1]);
        Inventory inventory = Bukkit.createInventory(page, ROWS * 9, Component.text("Stats of " + subject.getName(), NamedTextColor.DARK_PURPLE));
        page.inventories()[0] = inventory;

        inventory.setItem(HEAD_SLOT, createHead(subject));
        addRow(inventory, 1, runs(subject));
        addRow(inventory, 2, fighting(subject));
        addRow(inventory, 3, travel(subject));
        addRow(inventory, 4, work(subject));
        viewer.openInventory(inventory);
    }

    private static void addRow(Inventory inventory, int row, List<ItemStack> icons) {
        for (int i = 0; i < icons.size(); i++) inventory.setItem(row * 9 + 1 + i, icons.get(i));
    }

    // ---------------------------------------------------------------- The stats

    private ItemStack createHead(Player player) {
        int hours = player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20 / 3600; // It's in ticks, in spite of its name
        int minutes = player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20 / 60 % 60;
        ItemStack head = icon(Material.PLAYER_HEAD, player.getName(), "", hours + " hours and " + minutes + " minutes on this server", "Times logged off: " + count(player.getStatistic(Statistic.LEAVE_GAME)));
        head.editMeta(SkullMeta.class, meta -> meta.setOwningPlayer(player));
        return head;
    }

    private List<ItemStack> runs(Player player) {
        int played = 0, won = 0, ended = 0;
        Map<String, Long> roles = new HashMap<>();
        for (GameManager.PlayedRun run : gameManager.getRunsOf(player)) {
            played++;
            if (run.isWon()) won++;
            if (run.isEndedBy(player)) ended++;
            if (run.role() != null) roles.merge(run.role(), 1L, Long::sum);
        }
        int deaths = PlayerStats.getDeaths(player);
        int nights = PlayerStats.getMostNights(player);
        return List.of(
            icon(Material.GRASS_BLOCK, "Runs played", count(played), "Won: " + count(won)),
            icon(Material.SKELETON_SKULL, "Deaths", count(deaths), top("Killed by", PlayerStats.getDeathCauses(player))),
            icon(Material.TOTEM_OF_UNDYING, "Times revived", count(PlayerStats.getTimesRevived(player)), deaths == 0 ? "No need so far" : "Somebody cares about you"),
            icon(Material.TNT, "Runs you ended", count(ended), ended == 0 ? "Innocent" : "By dying at the wrong time"),
            icon(Material.CLOCK, "Longest run", nights + (nights == 1 ? " night" : " nights")),
            icon(Material.LEATHER_CHESTPLATE, "Favorite role", first(roles), top("Most played", roles)),
            icon(Material.ENDER_CHEST, "Objectives delivered", count(PlayerStats.getObjectives(player)), "Put in an ender chest by you"));
    }

    private static List<ItemStack> fighting(Player player) {
        Map<String, Long> kills = new HashMap<>();
        for (EntityType mob : MOBS) kills.put(name(mob), (long) player.getStatistic(Statistic.KILL_ENTITY, mob));
        long bosses = BOSSES.stream().mapToLong(boss -> player.getStatistic(Statistic.KILL_ENTITY, boss)).sum();
        double taken = player.getStatistic(Statistic.DAMAGE_TAKEN) / DAMAGE_PER_HEART;
        return List.of(
            icon(Material.IRON_SWORD, "Mobs killed", count(player.getStatistic(Statistic.MOB_KILLS)), top("Mostly", kills)),
            icon(Material.WITHER_SKELETON_SKULL, "Bosses killed", count(bosses), "Ender dragons, withers, wardens and elder guardians"),
            icon(Material.BLAZE_POWDER, "Damage dealt", hearts(player.getStatistic(Statistic.DAMAGE_DEALT) / DAMAGE_PER_HEART)),
            icon(Material.MACE, "Hardest hit", hearts(PlayerStats.getHardestHit(player) / 2), "In a single blow"),
            icon(Material.REDSTONE, "Damage taken", hearts(taken), "That's " + count((long) (taken / 10)) + " full health bars"),
            icon(Material.SHIELD, "Blocked with a shield", hearts(player.getStatistic(Statistic.DAMAGE_BLOCKED_BY_SHIELD) / DAMAGE_PER_HEART)),
            icon(Material.GOLDEN_SWORD, "Players killed", count(player.getStatistic(Statistic.PLAYER_KILLS)), player.getStatistic(Statistic.PLAYER_KILLS) == 0 ? "What a good friend" : "You're supposed to work together"));
    }

    private static List<ItemStack> travel(Player player) {
        long total = Stream.of(Statistic.values()).filter(statistic -> statistic.name().endsWith("_ONE_CM") && statistic != Statistic.FALL_ONE_CM)
            .mapToLong(player::getStatistic).sum();
        double blocks = total / CM_PER_BLOCK;
        double fallen = player.getStatistic(Statistic.FALL_ONE_CM) / CM_PER_BLOCK;
        int jumps = player.getStatistic(Statistic.JUMP);
        return List.of(
            icon(Material.COMPASS, "Blocks traveled", count((long) blocks), String.format(Locale.US, "That's %.1f marathons", blocks / MARATHON)),
            icon(Material.LEATHER_BOOTS, "On foot", distance(player, Statistic.WALK_ONE_CM, Statistic.SPRINT_ONE_CM, Statistic.CROUCH_ONE_CM), "Sprinting: " + distance(player, Statistic.SPRINT_ONE_CM), "Sneaking: " + distance(player, Statistic.CROUCH_ONE_CM)),
            icon(Material.ELYTRA, "With an elytra", distance(player, Statistic.AVIATE_ONE_CM)),
            icon(Material.OAK_BOAT, "On and in the water", distance(player, Statistic.BOAT_ONE_CM, Statistic.SWIM_ONE_CM, Statistic.WALK_ON_WATER_ONE_CM, Statistic.WALK_UNDER_WATER_ONE_CM, Statistic.NAUTILUS_ONE_CM), "By boat: " + distance(player, Statistic.BOAT_ONE_CM)),
            icon(Material.SADDLE, "On other rides", distance(player, Statistic.HORSE_ONE_CM, Statistic.PIG_ONE_CM, Statistic.STRIDER_ONE_CM, Statistic.MINECART_ONE_CM, Statistic.HAPPY_GHAST_ONE_CM), "Horses, pigs, striders, minecarts and happy ghasts"),
            icon(Material.FEATHER, "Fallen", count((long) fallen) + " blocks", String.format(Locale.US, "That's %.1f times down Mount Everest", fallen / EVEREST)),
            icon(Material.RABBIT_FOOT, "Jumps", count(jumps)));
    }

    private static List<ItemStack> work(Player player) {
        Map<String, Long> mined = count(player, Statistic.MINE_BLOCK, BLOCKS, block -> true);
        Map<String, Long> placed = count(player, Statistic.USE_ITEM, ITEMS, Material::isBlock);
        Map<String, Long> crafted = count(player, Statistic.CRAFT_ITEM, ITEMS, item -> true);
        Map<String, Long> eaten = count(player, Statistic.USE_ITEM, ITEMS, Material::isEdible);
        Map<String, Long> broken = count(player, Statistic.BREAK_ITEM, ITEMS, item -> true);
        int diamonds = player.getStatistic(Statistic.MINE_BLOCK, Material.DIAMOND_ORE) + player.getStatistic(Statistic.MINE_BLOCK, Material.DEEPSLATE_DIAMOND_ORE);
        int nightsSlept = player.getStatistic(Statistic.SLEEP_IN_BED);
        return List.of(
            icon(Material.DIAMOND_PICKAXE, "Blocks mined", count(sum(mined)), "Diamond ore: " + count(diamonds), top("Mostly", mined)),
            icon(Material.BRICKS, "Blocks placed", count(sum(placed)), top("Mostly", placed)),
            icon(Material.CRAFTING_TABLE, "Items crafted", count(sum(crafted)), "Tools worn out: " + count(sum(broken)), top("Mostly", crafted)),
            icon(Material.COOKED_BEEF, "Food eaten", count(sum(eaten)), top("Favorites", eaten)),
            icon(Material.FISHING_ROD, "Fish caught", count(player.getStatistic(Statistic.FISH_CAUGHT))),
            icon(Material.CHEST, "Chests opened", count(player.getStatistic(Statistic.CHEST_OPENED))),
            icon(Material.RED_BED, "Times slept", count(nightsSlept), "Animals bred: " + count(player.getStatistic(Statistic.ANIMALS_BRED)), "Items enchanted: " + count(player.getStatistic(Statistic.ITEM_ENCHANTED))));
    }

    // ---------------------------------------------------------------- Showing them

    /** Lines that start with a dash are items of a list. */
    private static ItemStack icon(Material icon, String title, String value, String... details) {
        List<String> lore = new ArrayList<>();
        for (String detail : details) {
            for (String line : detail.split("\n")) {
                if (!line.isEmpty()) lore.addAll(line.startsWith("- ") ? Lore.wrap(ChatColor.GRAY, "- ", line.substring(2)) : Lore.wrap(ChatColor.GRAY, "", line));
            }
        }
        return MenuIcon.create(icon, ChatColor.GOLD + title + (value.isEmpty() ? "" : ": " + ChatColor.WHITE + value), lore);
    }

    private static Map<String, Long> count(Player player, Statistic statistic, List<Material> things, Predicate<Material> filter) {
        Map<String, Long> counts = new HashMap<>();
        for (Material thing : things) {
            if (filter.test(thing)) counts.put(name(thing), (long) player.getStatistic(statistic, thing));
        }
        return counts;
    }

    private static long sum(Map<String, Long> counts) {
        return counts.values().stream().mapToLong(Long::longValue).sum();
    }

    private static Stream<Map.Entry<String, Long>> most(Map<String, Long> counts) {
        return counts.entrySet().stream().filter(entry -> entry.getValue() > 0)
            .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()));
    }

    private static String first(Map<String, Long> counts) {
        return most(counts).findFirst().map(Map.Entry::getKey).orElse("none yet");
    }

    /** The highest few as a list with this title, or nothing if they're all 0. */
    private static String top(String title, Map<String, Long> counts) {
        List<String> lines = most(counts).limit(TOP).map(entry -> "- " + entry.getKey() + ": " + count(entry.getValue())).toList();
        return lines.isEmpty() ? "" : title + ":\n" + String.join("\n", lines);
    }

    private static String name(Keyed thing) {
        return thing.getKey().getKey().replace('_', ' ');
    }

    private static String count(long number) {
        return String.format(Locale.US, "%,d", number);
    }

    private static String hearts(double hearts) {
        return hearts < 100 ? String.format(Locale.US, "%.1f hearts", hearts) : count((long) hearts) + " hearts";
    }

    private static String distance(Player player, Statistic... ways) {
        return count((long) (Stream.of(ways).mapToLong(player::getStatistic).sum() / CM_PER_BLOCK)) + " blocks";
    }

    // ---------------------------------------------------------------- Opening it

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.useItemInHand() == Event.Result.DENY || !event.getAction().isRightClick() || !LobbyManager.isStatsItem(event.getItem())) return;
        event.setCancelled(true);
        open(event.getPlayer(), event.getPlayer());
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Page) event.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Page) event.setCancelled(true);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player viewer)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }
        if (args.length > 1) return false; // Shows the usage message

        Player subject = args.length == 0 ? viewer : Bukkit.getPlayerExact(args[0]);
        if (subject == null) viewer.sendMessage(args[0] + " isn't online.");
        else open(viewer, subject);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) return List.of();
        return Bukkit.getOnlinePlayers().stream().map(Player::getName).filter(name -> name.toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
