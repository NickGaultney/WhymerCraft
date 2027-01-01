package com.whymertech.worldresetondeath.worlds;

import org.bukkit.block.Block;

/** Packs the position of a block into a number, because there can be hundreds of thousands to remember. */
final class Cells {

    /** In the order west, east, down, up, north, south, so that opposite sides are next to each other. */
    static final int[][] SIDES = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};

    private Cells() {}

    static long pack(int x, int y, int z) {
        return (x & 0x3FFFFFFL) << 38 | (z & 0x3FFFFFFL) << 12 | y & 0xFFFL;
    }

    static long of(Block block) {
        return pack(block.getX(), block.getY(), block.getZ());
    }

    static int x(long cell) {
        return (int) (cell >> 38);
    }

    static int y(long cell) {
        return (int) (cell << 52 >> 52);
    }

    static int z(long cell) {
        return (int) (cell << 26 >> 38);
    }

    static long move(long cell, int x, int y, int z) {
        return pack(x(cell) + x, y(cell) + y, z(cell) + z);
    }

    static long side(long cell, int side) {
        return move(cell, SIDES[side][0], SIDES[side][1], SIDES[side][2]);
    }

    /** The same as {@link org.bukkit.Chunk#getChunkKey()} for the chunk it's in. */
    static long chunk(long cell) {
        return org.bukkit.Chunk.getChunkKey(x(cell) >> 4, z(cell) >> 4);
    }
}
