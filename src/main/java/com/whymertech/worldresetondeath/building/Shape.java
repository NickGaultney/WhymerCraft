package com.whymertech.worldresetondeath.building;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

/** What the wand builds between the two corners. */
public enum Shape {
    FILL("Fill", 1),
    WALLS("Walls", 3),
    ROOM("Room", 5),
    EXTEND("Extend", 0),
    BLUEPRINT("Blueprint", 0);

    public static final int LONGEST_SIDE = 32;
    public static final int MOST_BLOCKS = 1000;

    private final String title;
    private final int defaultHeight;

    Shape(String title, int defaultHeight) {
        this.title = title;
        this.defaultHeight = defaultHeight;
    }

    public String title() {
        return title;
    }

    public boolean usesCorners() {
        return defaultHeight > 0;
    }

    /** A box from one block to another, including both. */
    public record Box(Block min, Block max) {
        static Box between(Block a, Block b) {
            return new Box(a.getWorld().getBlockAt(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())),
                a.getWorld().getBlockAt(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ())));
        }

        int width() {
            return max.getX() - min.getX() + 1;
        }

        int height() {
            return max.getY() - min.getY() + 1;
        }

        int depth() {
            return max.getZ() - min.getZ() + 1;
        }

        boolean isTooLong() {
            return Math.max(width(), Math.max(height(), depth())) > LONGEST_SIDE;
        }
    }

    /** Corners on the same level don't say how high it should be, so each shape has its own height for that. */
    Box boxBetween(Block a, Block b) {
        Box box = Box.between(a, b);
        return box.height() > 1 || defaultHeight <= 1 ? box : new Box(box.min(), box.max().getRelative(0, defaultHeight - 1, 0));
    }

    /** All blocks of this shape, from the bottom up. */
    List<Block> blocksIn(Box box) {
        List<Block> blocks = new ArrayList<>();
        for (int y = 0; y < box.height(); y++) {
            for (int x = 0; x < box.width(); x++) {
                for (int z = 0; z < box.depth(); z++) {
                    boolean side = x == 0 || z == 0 || x == box.width() - 1 || z == box.depth() - 1;
                    boolean end = y == 0 || y == box.height() - 1;
                    if (this == FILL || side || this == ROOM && end) blocks.add(box.min().getRelative(x, y, z));
                }
            }
        }
        return blocks;
    }

    /** The blocks of the same kind next to this one that still have room on this side. */
    static List<Block> surface(Block start, BlockFace side) {
        List<Block> found = new ArrayList<>();
        Material type = start.getType();
        Set<Block> seen = new HashSet<>(Set.of(start));
        ArrayDeque<Block> queue = new ArrayDeque<>(seen);
        while (!queue.isEmpty() && found.size() <= MOST_BLOCKS) {
            Block block = queue.poll();
            if (!BuildBlocks.isFree(block.getRelative(side))) continue;
            found.add(block);
            for (BlockFace direction : List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN)) {
                if (direction == side || direction == side.getOppositeFace()) continue;
                Block next = block.getRelative(direction);
                int distance = Math.max(Math.abs(next.getX() - start.getX()), Math.max(Math.abs(next.getY() - start.getY()), Math.abs(next.getZ() - start.getZ())));
                if (distance < LONGEST_SIDE / 2 && next.getType() == type && seen.add(next)) queue.add(next);
            }
        }
        return found;
    }
}
