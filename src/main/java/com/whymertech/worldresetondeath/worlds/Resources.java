package com.whymertech.worldresetondeath.worlds;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;

import org.bukkit.Material;
import org.bukkit.block.Container;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;

import com.whymertech.worldresetondeath.building.LentItems;
import com.whymertech.worldresetondeath.trials.Relic;

/**
 * What's worth saving for the next run: everything that comes out of the ground, and the rare things that are needed to finish one.
 * Counts how much there is in parts, whether it's in nuggets, ingots or blocks. A part is a nugget, or for rare things whatever they're split into.
 */
final class Resources {

    /** For everything that isn't in {@link #RARE}. */
    private static final int NUGGETS_PER_ITEM = 9;
    private static final int NUGGETS_PER_BLOCK = 81;

    /** One kind of item, and how much of the resource it's worth in parts. */
    private record Worth(Material resource, int amount) {}

    /** Something that saves a whole part of a run, so there's a limit to how much of it can be saved. */
    private record Rare(int parts, int limit) {}

    private static final Map<Material, Worth> WORTH = new EnumMap<>(Material.class);
    private static final Map<Material, Rare> RARE = new EnumMap<>(Material.class);
    /** In the order they're put in chests. */
    private static final Map<Material, Material> BLOCKS = new java.util.LinkedHashMap<>();

    static {
        add(Material.DIAMOND, Material.DIAMOND_BLOCK, Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE);
        add(Material.NETHERITE_INGOT, Material.NETHERITE_BLOCK);
        add(Material.ANCIENT_DEBRIS, null);
        add(Material.NETHERITE_SCRAP, null);
        add(Material.EMERALD, Material.EMERALD_BLOCK, Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE);
        add(Material.GOLD_INGOT, Material.GOLD_BLOCK);
        add(Material.RAW_GOLD, Material.RAW_GOLD_BLOCK, Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE);
        add(Material.IRON_INGOT, Material.IRON_BLOCK);
        add(Material.RAW_IRON, Material.RAW_IRON_BLOCK, Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE);
        add(Material.COPPER_INGOT, Material.COPPER_BLOCK);
        add(Material.RAW_COPPER, Material.RAW_COPPER_BLOCK, Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE);
        add(Material.LAPIS_LAZULI, Material.LAPIS_BLOCK, Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE);
        add(Material.REDSTONE, Material.REDSTONE_BLOCK, Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE);
        add(Material.COAL, Material.COAL_BLOCK, Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE);
        add(Material.QUARTZ, null, Material.NETHER_QUARTZ_ORE); // Four make a block, and they can't be taken apart again
        addRare(Material.BLAZE_ROD, 2, 4);
        addRare(Material.ENDER_PEARL, 1, 8);
        addRare(Material.NETHER_WART, 1, 16);
        addRare(Material.WITHER_SKELETON_SKULL, 1, 2);
        addRare(Material.SOUL_SAND, 1, 16);
        addRare(Material.GHAST_TEAR, 1, 2);
        addRare(Material.GUNPOWDER, 1, 32);
        addRare(Material.GLOWSTONE_DUST, 1, 32);
        WORTH.put(Material.BLAZE_POWDER, new Worth(Material.BLAZE_ROD, 1));
        WORTH.put(Material.ENDER_EYE, new Worth(Material.ENDER_PEARL, 1));
        WORTH.put(Material.NETHER_WART_BLOCK, new Worth(Material.NETHER_WART, 9));
        WORTH.put(Material.SOUL_SOIL, new Worth(Material.SOUL_SAND, 1));
        WORTH.put(Material.GLOWSTONE, new Worth(Material.GLOWSTONE_DUST, 4));
        WORTH.put(Material.GOLD_NUGGET, new Worth(Material.GOLD_INGOT, 1));
        WORTH.put(Material.IRON_NUGGET, new Worth(Material.IRON_INGOT, 1));
        WORTH.put(Material.COPPER_NUGGET, new Worth(Material.COPPER_INGOT, 1));
    }

    /** What resources become in a furnace. */
    private static final Map<Material, Material> SMELTED = Map.of(Material.RAW_IRON, Material.IRON_INGOT, Material.RAW_GOLD, Material.GOLD_INGOT,
        Material.RAW_COPPER, Material.COPPER_INGOT, Material.ANCIENT_DEBRIS, Material.NETHERITE_SCRAP);

    private Resources() {}

    private static void add(Material item, Material block, Material... ores) {
        WORTH.put(item, new Worth(item, NUGGETS_PER_ITEM));
        if (block != null) WORTH.put(block, new Worth(item, NUGGETS_PER_BLOCK));
        for (Material ore : ores) WORTH.put(ore, new Worth(item, NUGGETS_PER_ITEM));
        BLOCKS.put(item, block);
    }

    /** These are never made into blocks, because most of those can't be taken apart again. */
    private static void addRare(Material item, int parts, int limit) {
        WORTH.put(item, new Worth(item, parts));
        RARE.put(item, new Rare(parts, limit));
        BLOCKS.put(item, null);
    }

    /** How many parts one item is. */
    static int partsOf(Material resource) {
        Rare rare = RARE.get(resource);
        return rare == null ? NUGGETS_PER_ITEM : rare.parts();
    }

    /** The most items of it that are saved, if there's a limit. */
    static int limitOf(Material resource) {
        Rare rare = RARE.get(resource);
        return rare == null ? Integer.MAX_VALUE : rare.limit();
    }

    /** The Healing Rod and the Role Selector look like something rare, but aren't. */
    private static boolean isOurs(ItemStack item, Worth worth) {
        return RARE.containsKey(worth.resource()) && !item.getPersistentDataContainer().isEmpty();
    }

    /** Whether this natural block is worth mining, given as block data. */
    static boolean isOre(String block) {
        int end = block.indexOf('[');
        String name = end < 0 ? block : block.substring(0, end);
        return name.endsWith("_ore") || switch (name.substring(name.indexOf(':') + 1)) {
            case "ancient_debris", "raw_iron_block", "raw_copper_block", "gilded_blackstone", "glowstone", "amethyst_block", "budding_amethyst" -> true;
            default -> false;
        };
    }

    /** Adds up what's in there, in parts. Also looks inside shulker boxes and bundles. */
    static void count(Iterable<ItemStack> items, Map<Material, Integer> total) {
        for (ItemStack item : items) {
            if (item == null || item.isEmpty() || LentItems.isLent(item) || Relic.isRelic(item)) continue;
            Worth worth = WORTH.get(item.getType());
            if (worth != null) {
                if (!isOurs(item, worth)) total.merge(worth.resource(), worth.amount() * item.getAmount(), Integer::sum);
            } else if (!item.hasItemMeta()) continue;
            else if (item.getItemMeta() instanceof BundleMeta bundle) count(bundle.getItems(), total);
            else if (item.getItemMeta() instanceof BlockStateMeta meta && meta.hasBlockState() && meta.getBlockState() instanceof Container container) {
                count(container.getInventory(), total);
            }
        }
    }

    /**
     * What's left without what the run started with. Otherwise that would be saved again in every run.
     *
     * @param total in parts
     * @param saved in whole items
     */
    static Map<Material, Integer> withoutSaved(Map<Material, Integer> total, Map<Material, Integer> saved) {
        Map<Material, Integer> found = new EnumMap<>(Material.class);
        found.putAll(total);
        Map<Material, Integer> missing = new EnumMap<>(Material.class);
        saved.forEach((resource, amount) -> missing.put(resource, take(found, resource, amount * partsOf(resource))));
        SMELTED.forEach((raw, smelted) -> take(found, smelted, missing.getOrDefault(raw, 0)));
        return found;
    }

    /** Returns how much there wasn't enough for. */
    private static int take(Map<Material, Integer> from, Material resource, int amount) {
        int taken = Math.min(amount, from.getOrDefault(resource, 0));
        if (taken > 0) from.merge(resource, -taken, Integer::sum);
        return amount - taken;
    }

    /**
     * Takes a percentage of it, in whole items.
     *
     * @param total      in parts
     * @param remainders what wasn't enough for a whole item in earlier runs, in hundredths of a part. What's left now replaces it
     */
    static Map<Material, Integer> share(Map<Material, Integer> total, int percent, Map<Material, Integer> remainders) {
        Map<Material, Integer> share = new EnumMap<>(Material.class);
        total.forEach((resource, amount) -> {
            long hundredths = (long) amount * percent + remainders.getOrDefault(resource, 0);
            long perItem = 100L * partsOf(resource);
            if (hundredths >= perItem) share.put(resource, (int) (hundredths / perItem));
            remainders.put(resource, (int) (hundredths % perItem));
        });
        return share;
    }

    /** As stacks. They're only made into blocks if there would be too many otherwise. */
    static java.util.List<ItemStack> toStacks(Map<Material, Integer> resources, int mostStacks) {
        java.util.List<ItemStack> loose = new java.util.ArrayList<>();
        java.util.List<ItemStack> packed = new java.util.ArrayList<>();
        BLOCKS.forEach((resource, block) -> {
            int amount = resources.getOrDefault(resource, 0);
            addStacks(loose, resource, amount);
            addStacks(packed, block, block == null ? 0 : amount / 9);
            addStacks(packed, resource, block == null ? amount : amount % 9);
        });
        return loose.size() <= mostStacks ? loose : packed;
    }

    private static void addStacks(Collection<ItemStack> stacks, Material type, int amount) {
        for (int left = amount; left > 0; left -= type.getMaxStackSize()) stacks.add(new ItemStack(type, Math.min(left, type.getMaxStackSize())));
    }
}
