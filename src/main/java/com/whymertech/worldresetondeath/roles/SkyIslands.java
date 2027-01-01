package com.whymertech.worldresetondeath.roles;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.inventory.ItemStack;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/** The islands that Hats started on. They stay in the world, so that the next ones start there too, with full chests. */
final class SkyIslands {

    private static final String PATH = "islands";
    private static final int FLOOR_DEPTH = 4;

    private final WorldKeeper worlds;

    SkyIslands(WorldKeeper worlds) {
        this.worlds = worlds;
    }

    static List<Chest> findChests(Location island, int size) {
        List<Chest> chests = new ArrayList<>();
        for (int x = island.getBlockX() - size >> 4; x <= island.getBlockX() + size >> 4; x++) {
            for (int z = island.getBlockZ() - size >> 4; z <= island.getBlockZ() + size >> 4; z++) {
                for (BlockState state : island.getWorld().getChunkAt(x, z).getTileEntities(block -> block.getType() == Material.CHEST, false)) {
                    if (state instanceof Chest chest && chest.getY() >= island.getBlockY() && chest.getY() < island.getBlockY() + 2 * size) chests.add(chest);
                }
            }
        }
        return chests;
    }

    void remember(Location island, int size, Location spawn) {
        var yaml = worlds.info().yaml();
        int number = 1;
        while (yaml.contains(PATH + "." + number)) number++;
        String path = PATH + "." + number + ".";
        yaml.set(path + "run", worlds.run());
        yaml.set(path + "spawn", List.of(spawn.getX(), spawn.getY(), spawn.getZ()));
        int count = 0;
        for (Chest chest : findChests(island, size)) {
            String chestPath = path + "chests." + ++count + ".";
            yaml.set(chestPath + "position", List.of(chest.getX(), chest.getY(), chest.getZ()));
            yaml.set(chestPath + "block", chest.getBlockData().getAsString());
            yaml.set(chestPath + "items", Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(chest.getBlockInventory().getContents())));
        }
        worlds.saveInfo();
    }

    /** Returns where to start, or null if there's no island that nobody has started on in this run. */
    Location reuse(World world) {
        var yaml = worlds.info().yaml();
        var islands = yaml.getConfigurationSection(PATH);
        if (islands == null) return null;
        for (String number : islands.getKeys(false)) {
            if (islands.getInt(number + ".run") == worlds.run()) continue;
            List<Double> spawn = islands.getDoubleList(number + ".spawn");
            Location start = new Location(world, spawn.get(0), spawn.get(1), spawn.get(2));
            if (!hasFloor(start.getBlock())) continue;

            islands.set(number + ".run", worlds.run());
            worlds.saveInfo();
            var chests = islands.getConfigurationSection(number + ".chests");
            if (chests != null) chests.getKeys(false).forEach(chest -> refill(world, chests.getIntegerList(chest + ".position"), chests.getString(chest + ".block"), chests.getString(chest + ".items")));
            return GameManager.findRoom(start);
        }
        return null;
    }

    /** Someone may have taken the whole island apart. */
    private static boolean hasFloor(Block feet) {
        for (int depth = 1; depth <= FLOOR_DEPTH; depth++) {
            if (feet.getRelative(BlockFace.DOWN, depth).isSolid()) return true;
        }
        return false;
    }

    private static void refill(World world, List<Integer> position, String data, String items) {
        Block block = world.getBlockAt(position.get(0), position.get(1), position.get(2));
        if (block.getType() != Material.CHEST) block.setBlockData(org.bukkit.Bukkit.createBlockData(data), false);
        if (block.getState(false) instanceof Chest chest) chest.getBlockInventory().setContents(ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(items)));
    }
}
