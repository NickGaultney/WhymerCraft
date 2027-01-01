package com.whymertech.worldresetondeath;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

/**
 * Finds the places around a player that a mob could come from. Both the {@link Ambushes} and the {@link LightView} use
 * this, so that nothing can come from a place that the light view calls safe.
 */
public final class DarkSpots {

    public static final int RADIUS = 16;
    private static final int HEIGHT = 6;
    private static final int WIDTH = 2 * RADIUS + 1;

    /** Minecraft only spawns its own monsters in places that aren't any brighter than this. */
    private static final int DARK = 7;

    private DarkSpots() {}

    /** Whether a monster could spawn here now. */
    public static boolean isDark(Block block) {
        return isDarkAtNight(block) && block.getLightLevel() <= DARK;
    }

    /** Whether a monster could spawn here once the sun is gone, which is any place without light from a block. */
    public static boolean isDarkAtNight(Block block) {
        return block.getLightFromBlocks() == 0;
    }

    public static double distance(Block spot, Block start) {
        return Math.hypot(spot.getX() - start.getX(), spot.getZ() - start.getZ());
    }

    /** Everywhere on land from where a mob can walk here, no matter how dark it is. */
    public static List<Block> onLand(Block start) {
        return find(start, false);
    }

    /** Everywhere from where a mob can swim to this water. */
    public static List<Block> inWater(Block start) {
        Block water = findWater(start);
        return water == null ? List.of() : find(water, true);
    }

    /** Players can be in the water with their feet in some other block, such as seagrass. */
    private static Block findWater(Block feet) {
        for (int y = 0; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    Block block = feet.getRelative(x, y, z);
                    if (isWater(block)) return block;
                }
            }
        }
        return null;
    }

    private static boolean isOpen(Block block) {
        return block.isEmpty() || block.isPassable() && !block.isLiquid();
    }

    private static boolean isWater(Block block) {
        return block.getType() == Material.WATER;
    }

    /**
     * Spreads out from the start through blocks a mob can move through, so that there's always a way from
     * these spots to the player.
     */
    private static List<Block> find(Block start, boolean water) {
        World world = start.getWorld();
        int centerX = start.getX(), centerY = start.getY(), centerZ = start.getZ();
        int size = WIDTH * WIDTH * (2 * HEIGHT + 1);
        boolean[] seen = new boolean[size];
        int[] queue = new int[size];
        int read = 0, added = 0;
        List<Block> spots = new ArrayList<>();

        int first = index(0, 0, 0);
        seen[first] = true;
        queue[added++] = first;

        while (read < added) {
            int index = queue[read++];
            int x = index % WIDTH - RADIUS;
            int z = index / WIDTH % WIDTH - RADIUS;
            int y = index / (WIDTH * WIDTH) - HEIGHT;

            Block block = world.getBlockAt(centerX + x, centerY + y, centerZ + z);
            Block above = block.getRelative(BlockFace.UP);
            if (water ? isWater(above) : block.getRelative(BlockFace.DOWN).isSolid() && isOpen(above)) spots.add(block);

            for (int side = 0; side < 6; side++) {
                int nextX = x + (side == 0 ? 1 : side == 1 ? -1 : 0);
                int nextZ = z + (side == 2 ? 1 : side == 3 ? -1 : 0);
                int nextY = y + (side == 4 ? 1 : side == 5 ? -1 : 0);
                if (Math.abs(nextY) > HEIGHT || nextX * nextX + nextZ * nextZ > RADIUS * RADIUS) continue;
                int next = index(nextX, nextY, nextZ);
                if (seen[next]) continue;
                seen[next] = true;
                if (!world.isChunkLoaded((centerX + nextX) >> 4, (centerZ + nextZ) >> 4)) continue;
                Block neighbor = world.getBlockAt(centerX + nextX, centerY + nextY, centerZ + nextZ);
                if (water ? isWater(neighbor) : isOpen(neighbor)) queue[added++] = next;
            }
        }
        return spots;
    }

    private static int index(int x, int y, int z) {
        return (y + HEIGHT) * WIDTH * WIDTH + (z + RADIUS) * WIDTH + x + RADIUS;
    }

    /** The middle of the floor of this block. */
    public static Location bottom(Block block) {
        return block.getLocation().add(0.5, 0, 0.5);
    }
}
