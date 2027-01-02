package com.whymertech.worldresetondeath.worlds;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import io.papermc.paper.block.TileStateInventoryHolder;

/** The handicap that saves some of what players find for all of their next runs. What they have is counted in parts, such as nuggets, and what's saved in items. */
public final class KeptResources {

    private static final int SLOTS = 27;
    private static final int MOST_STACKS = 2 * SLOTS;
    private static final int SEARCH_RANGE = 12;

    private KeptResources() {}

    /** Adds what a player carries. */
    public static void count(Player player, Map<Material, Integer> total) {
        Resources.count(Arrays.asList(player.getInventory().getContents()), total);
        Resources.count(List.of(player.getItemOnCursor()), total);
    }

    public static void count(Inventory inventory, Map<Material, Integer> total) {
        Resources.count(inventory, total);
    }

    /** Adds what's in every chest that players could have put something in, wherever it is. They have to be loaded for that. */
    public static void countWorlds(WorldKeeper keeper, List<World> worlds, Map<Material, Integer> total) {
        for (World world : worlds) {
            WorldRecord record = keeper.record(world);
            if (record == null) continue;
            Set<Long> chunks = new HashSet<>(record.loot.keySet());
            chunks.addAll(record.placed.keySet());
            if (world.equals(worlds.getFirst())) chunks.addAll(keeper.info().builtBefore());
            for (Chunk chunk : world.getLoadedChunks()) chunks.add(chunk.getChunkKey());

            for (long key : chunks) {
                int x = (int) key;
                int z = (int) (key >> 32);
                if (!world.isChunkLoaded(x, z) && !ChangeListener.hasContainers(record, key) && !(keeper.info().isOld() && world.isChunkGenerated(x, z))) continue;
                Chunk chunk = world.getChunkAt(x, z);
                for (BlockState state : chunk.getTileEntities(false)) {
                    if (state instanceof org.bukkit.loot.Lootable lootable && lootable.hasLootTable()) continue;
                    if (state instanceof Chest chest) Resources.count(chest.getBlockInventory(), total);
                    else if (state instanceof TileStateInventoryHolder holder) Resources.count(holder.getInventory(), total);
                }
            }
            for (Entity entity : world.getEntities()) {
                if (entity instanceof Item item) Resources.count(List.of(item.getItemStack()), total);
                else if (entity instanceof Player || entity instanceof StorageMinecart cart && cart.hasLootTable()) continue;
                else if (entity instanceof InventoryHolder holder) Resources.count(holder.getInventory(), total);
            }
        }
    }

    /**
     * @param saved what the run started with
     * @param total what there was at the end of it, in parts
     * @param remainders what was too little to save in earlier runs. This changes it
     * @param limited whether there's a limit to how much of the rare things is saved
     * @return what the next run starts with. Never less than what was saved already
     */
    public static Map<Material, Integer> add(Map<Material, Integer> saved, Map<Material, Integer> total, int percent, Map<Material, Integer> remainders, boolean limited) {
        Map<Material, Integer> sum = new EnumMap<>(Material.class);
        sum.putAll(saved);
        Resources.share(Resources.withoutSaved(total, saved), percent, remainders).forEach((resource, amount) -> {
            int before = saved.getOrDefault(resource, 0);
            int after = before + amount;
            if (limited) after = Math.max(before, Math.min(after, Resources.limitOf(resource)));
            if (after > 0) sum.put(resource, after);
        });
        return sum;
    }

    /**
     * Puts it in chests near a place.
     *
     * @param first a chest to fill first, if it's still there
     * @return the chests
     */
    public static List<Block> putDown(WorldKeeper keeper, Map<Material, Integer> resources, Block first, Location near) {
        List<ItemStack> stacks = new ArrayList<>(Resources.toStacks(resources, MOST_STACKS));
        List<Block> chests = new ArrayList<>();
        if (first != null && first.getState(false) instanceof Chest chest) {
            fill(chest.getInventory(), stacks);
            chests.add(first);
        }
        // The ones from the last time are still there
        for (int distance = 2; distance <= SEARCH_RANGE && !stacks.isEmpty(); distance++) {
            for (Block spot : spotsAround(near, distance)) {
                if (stacks.isEmpty()) break;
                if (chests.contains(spot)) continue;
                boolean isOurs = keeper.info().getPosition("kept_chest_" + spot.getX() + "_" + spot.getY() + "_" + spot.getZ()).size() == 3 && spot.getType() == Material.CHEST;
                if (!isOurs) {
                    if (!hasRoom(spot)) continue;
                    spot.setType(Material.CHEST, false);
                    keeper.markBuilt(spot);
                    keeper.info().setPosition("kept_chest_" + spot.getX() + "_" + spot.getY() + "_" + spot.getZ(), List.of(spot.getX(), spot.getY(), spot.getZ()));
                }
                if (spot.getState(false) instanceof Chest chest && chest.getBlockInventory().isEmpty()) {
                    fill(chest.getBlockInventory(), stacks);
                    chests.add(spot);
                }
            }
        }
        if (!stacks.isEmpty()) stacks.forEach(stack -> near.getWorld().dropItem(near, stack)); // Somewhere without any room
        keeper.saveInfo();
        return chests;
    }

    private static void fill(Inventory chest, List<ItemStack> stacks) {
        List<ItemStack> left = new ArrayList<>(chest.addItem(stacks.toArray(ItemStack[]::new)).values());
        stacks.clear();
        stacks.addAll(left);
    }

    /** The edge of a square around it. On each spot, the highest one at about the same height. */
    private static List<Block> spotsAround(Location near, int distance) {
        List<Block> spots = new ArrayList<>();
        for (int x = -distance; x <= distance; x++) {
            for (int z = -distance; z <= distance; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) != distance) continue;
                for (int y = 3; y >= -3; y--) {
                    Block block = near.getBlock().getRelative(x, y, z);
                    if (block.getType() != Material.CHEST && !hasRoom(block)) continue;
                    spots.add(block);
                    break;
                }
            }
        }
        return spots;
    }

    private static boolean hasRoom(Block block) {
        Block floor = block.getRelative(BlockFace.DOWN);
        return (block.isEmpty() || block.isReplaceable() && !block.isLiquid()) && block.getRelative(BlockFace.UP).isEmpty() && floor.isSolid() && floor.getType() != Material.CHEST;
    }

    /** For example "12 diamonds, 40 iron ingots". */
    public static String describe(Map<Material, Integer> resources) {
        List<String> parts = new ArrayList<>();
        new EnumMap<>(resources).forEach((resource, amount) -> parts.add(amount + " " + resource.getKey().getKey().replace('_', ' ')));
        return String.join(", ", parts);
    }
}
