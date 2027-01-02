package com.whymertech.worldresetondeath.training;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.util.BlockVector;

/** What an area looks like, drawn once for all rooms. Places are counted from its corner, and 0 is the height of the ground. */
final class Blueprint {

    private final BlockVector min;
    private final int width;
    private final int height;
    private final int length;
    /** Every block from the lowest layer up, with null for air. */
    private final BlockData[] blocks;

    /** Both corners are part of it. */
    Blueprint(BlockVector min, BlockVector max) {
        this.min = min;
        width = max.getBlockX() - min.getBlockX() + 1;
        height = max.getBlockY() - min.getBlockY() + 1;
        length = max.getBlockZ() - min.getBlockZ() + 1;
        blocks = new BlockData[width * height * length];
    }

    BlockVector min() {
        return min;
    }

    BlockVector max() {
        return new BlockVector(min.getBlockX() + width - 1, min.getBlockY() + height - 1, min.getBlockZ() + length - 1);
    }

    int count() {
        return blocks.length;
    }

    BlockVector place(int index) {
        return new BlockVector(index % width + min.getBlockX(), index / (width * length) + min.getBlockY(), index / width % length + min.getBlockZ());
    }

    BlockData block(int index) {
        return blocks[index];
    }

    boolean contains(int x, int y, int z) {
        BlockVector max = max();
        return x >= min.getBlockX() && x <= max.getBlockX() && y >= min.getBlockY() && y <= max.getBlockY() && z >= min.getBlockZ() && z <= max.getBlockZ();
    }

    /** Returns null for air. */
    BlockData at(int x, int y, int z) {
        return blocks[index(x, y, z)];
    }

    private int index(int x, int y, int z) {
        return x - min.getBlockX() + (z - min.getBlockZ()) * width + (y - min.getBlockY()) * width * length;
    }

    void set(int x, int y, int z, BlockData data) {
        blocks[index(x, y, z)] = data;
    }

    void set(int x, int y, int z, Material type) {
        set(x, y, z, type.isAir() ? null : type.createBlockData());
    }

    /** @param type with its properties, such as "oak_stairs[facing=east]" */
    void set(int x, int y, int z, String type) {
        set(x, y, z, Bukkit.createBlockData(type));
    }

    void box(int x1, int y1, int z1, int x2, int y2, int z2, Material type) {
        BlockData data = type.isAir() ? null : type.createBlockData();
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) set(x, y, z, data);
            }
        }
    }

    /** Invisible walls and a ceiling on the edge of it, with something solid up to a height. */
    void walls(int solidUpTo, Material solid) {
        int x1 = min.getBlockX();
        int z1 = min.getBlockZ();
        int x2 = x1 + width - 1;
        int z2 = z1 + length - 1;
        int top = min.getBlockY() + height - 1;
        box(x1, top, z1, x2, top, z2, Material.BARRIER);
        for (int y = min.getBlockY() + 1; y < top; y++) {
            Material type = y <= 0 ? Material.BEDROCK : y <= solidUpTo ? solid : Material.BARRIER;
            box(x1, y, z1, x2, y, z1, type);
            box(x1, y, z2, x2, y, z2, type);
            box(x1, y, z1, x1, y, z2, type);
            box(x2, y, z1, x2, y, z2, type);
        }
    }
}
