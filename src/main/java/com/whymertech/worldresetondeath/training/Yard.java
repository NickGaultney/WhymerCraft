package com.whymertech.worldresetondeath.training;

import com.whymertech.worldresetondeath.trials.Relic;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.block.data.type.Lantern;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.util.BlockVector;

/**
 * What a training room looks like: a yard with something for every role, and a hall with the relics behind it. Places are
 * counted from the corner of the yard, and 0 is the height of the grass.
 */
final class Yard {

    /** The yard is this long and wide. */
    static final int SIZE = 48;
    /** How far the hall goes. */
    static final int END = 64;
    static final int BOTTOM = -6;
    static final int TOP = 43;

    /** Where players start, looking at the yard. */
    static final BlockVector START = new BlockVector(23, 1, 42);
    static final BlockVector HALL_START = new BlockVector(23, 1, 50);
    static final BlockVector PLATFORM = new BlockVector(16, 31, 3);
    static final BlockVector EXIT = new BlockVector(SIZE, 1, 42);
    static final BlockVector MONSTERS = new BlockVector(23, 1, 22);
    static final BlockVector DUMMY = new BlockVector(20, 1, 37);

    private static final int HALL_WEST = 9;
    private static final int HALL_EAST = 38;
    private static final int HALL_HEIGHT = 6;
    private static final int FIELD_X = 4;
    private static final int FIELD_Z = 28;
    private static final int FIELD_SIZE = 9;
    private static final Material[] CROPS = {Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS};
    private static final Material[] ORES = {Material.COAL_ORE, Material.COPPER_ORE, Material.IRON_ORE, Material.GOLD_ORE, Material.REDSTONE_ORE,
        Material.LAPIS_ORE, Material.DIAMOND_ORE, Material.EMERALD_ORE, Material.NETHER_QUARTZ_ORE, Material.NETHER_GOLD_ORE};

    private static final int WIDTH = SIZE + 2;
    private static final int LENGTH = END + 2;
    /** Every block from the lowest layer up, with null for air. */
    private static BlockData[] blocks;

    private Yard() {}

    static int count() {
        return WIDTH * LENGTH * (TOP - BOTTOM + 1);
    }

    static BlockVector place(int index) {
        return new BlockVector(index % WIDTH - 1, index / (WIDTH * LENGTH) + BOTTOM, index / WIDTH % LENGTH - 1);
    }

    static BlockData block(int index) {
        return blocks[index];
    }

    /** Drawing it takes a moment, so that happens before anyone plays. */
    static void prepare() {
        if (blocks == null) blocks = draw();
    }

    static boolean contains(double x, double y, double z) {
        return x >= 0 && x < SIZE && z >= 0 && z < END && y > BOTTOM && y < TOP;
    }

    /** What nobody can change: the walls around it, the bottom, and the hall. */
    static boolean isFixed(int x, int y, int z) {
        return x < 0 || x >= SIZE || z < 0 || z >= SIZE || y <= BOTTOM || y >= TOP;
    }

    static List<BlockVector> field() {
        List<BlockVector> field = new ArrayList<>();
        for (int x = 0; x < FIELD_SIZE; x++) {
            for (int z = 0; z < FIELD_SIZE; z++) field.add(new BlockVector(FIELD_X + x, 1, FIELD_Z + z));
        }
        return field;
    }

    /** Where the stand of each relic is. There's room for 21. */
    static BlockVector stand(int relic) {
        return new BlockVector(12 + relic % 7 * 4, 1, new int[] {52, 60, 56}[relic / 7]);
    }

    static int stands() {
        return 21;
    }

    // ---------------------------------------------------------------- Drawing it

    private static int index(int x, int y, int z) {
        return x + 1 + (z + 1) * WIDTH + (y - BOTTOM) * WIDTH * LENGTH;
    }

    private static BlockData[] draw() {
        Drawing drawing = new Drawing(new BlockData[count()]);
        drawing.ground();
        drawing.walls();
        drawing.water();
        drawing.field();
        drawing.rock();
        drawing.tower();
        drawing.trees();
        drawing.targets();
        drawing.house();
        drawing.hall();
        return drawing.blocks;
    }

    private record Drawing(BlockData[] blocks) {

        private void set(int x, int y, int z, BlockData data) {
            blocks[index(x, y, z)] = data;
        }

        private void set(int x, int y, int z, Material type) {
            set(x, y, z, type.isAir() ? null : type.createBlockData());
        }

        private void box(int x1, int y1, int z1, int x2, int y2, int z2, Material type) {
            BlockData data = type.isAir() ? null : type.createBlockData();
            for (int x = x1; x <= x2; x++) {
                for (int y = y1; y <= y2; y++) {
                    for (int z = z1; z <= z2; z++) set(x, y, z, data);
                }
            }
        }

        private void ground() {
            box(-1, BOTTOM, -1, SIZE, BOTTOM, END, Material.BEDROCK);
            box(0, BOTTOM + 1, 0, SIZE - 1, -2, END - 1, Material.STONE);
            box(0, -1, 0, SIZE - 1, -1, END - 1, Material.DIRT);
            box(0, 0, 0, SIZE - 1, 0, END - 1, Material.GRASS_BLOCK);
            box(23, 0, 5, 24, 0, SIZE - 1, Material.DIRT_PATH);
            for (int z : new int[] {8, 20, 32, 44}) {
                for (int x : new int[] {21, 26}) {
                    set(x, 1, z, Material.COBBLESTONE_WALL);
                    set(x, 2, z, Material.LANTERN);
                }
            }
        }

        private void walls() {
            box(-1, TOP, -1, SIZE, TOP, END, Material.BARRIER);
            for (int y = BOTTOM + 1; y < TOP; y++) {
                Material type = y <= 0 ? Material.BEDROCK : y <= 3 ? Material.STONE_BRICKS : Material.BARRIER;
                box(-1, y, -1, SIZE, y, -1, type);
                box(-1, y, END, SIZE, y, END, type);
                box(-1, y, -1, -1, y, END, type);
                box(SIZE, y, -1, SIZE, y, END, type);
            }
            for (Bisected.Half half : Bisected.Half.values()) {
                BlockData door = Material.IRON_DOOR.createBlockData(data -> {
                    ((Bisected) data).setHalf(half);
                    ((Directional) data).setFacing(BlockFace.EAST);
                });
                set(EXIT.getBlockX(), half == Bisected.Half.BOTTOM ? 1 : 2, EXIT.getBlockZ(), door);
            }
        }

        private void water() {
            box(4, -4, 4, 13, -4, 13, Material.CLAY);
            box(4, -3, 4, 13, 0, 13, Material.WATER);
            for (int z = 5; z <= 9; z++) box(3, 1, z, 3, z % 2 + 1, z, Material.SUGAR_CANE);
            box(37, -2, 3, 42, 0, 8, Material.STONE_BRICKS);
            box(38, -1, 4, 41, 0, 7, Material.LAVA);
        }

        private void field() {
            BlockData soil = Material.FARMLAND.createBlockData(data -> ((Farmland) data).setMoisture(7));
            for (BlockVector spot : Yard.field()) {
                int row = spot.getBlockX() - FIELD_X;
                int column = spot.getBlockZ() - FIELD_Z;
                if (row == FIELD_SIZE / 2 && column == FIELD_SIZE / 2) {
                    set(spot.getBlockX(), 0, spot.getBlockZ(), Material.WATER);
                    continue;
                }
                set(spot.getBlockX(), 0, spot.getBlockZ(), soil);
                set(spot.getBlockX(), 1, spot.getBlockZ(), CROPS[row % CROPS.length].createBlockData(data -> {
                    Ageable crop = (Ageable) data;
                    crop.setAge(column % 2 == 0 ? crop.getMaximumAge() : crop.getMaximumAge() / 2);
                }));
            }
            set(14, 1, 29, Material.PUMPKIN);
            set(14, 1, 31, Material.PUMPKIN);
            set(14, 1, 33, Material.MELON);
            set(14, 1, 35, Material.MELON);
        }

        private void rock() {
            Random random = new Random(7); // The same rock every time
            for (int y = 1; y <= 7; y++) {
                int inset = (y - 1) / 2;
                for (int x = 34 + inset; x <= 44 - inset; x++) {
                    for (int z = 17 + inset; z <= 27 - inset; z++) {
                        set(x, y, z, random.nextInt(5) == 0 ? ORES[random.nextInt(ORES.length)] : Material.STONE);
                    }
                }
            }
            // None of them can be missing
            for (int i = 0; i < ORES.length; i++) set(34, 1 + i % 2, 17 + i, ORES[i]);
        }

        private void tower() {
            int top = PLATFORM.getBlockY() - 1;
            for (int x : new int[] {14, 18}) {
                for (int z : new int[] {1, 4}) box(x, 1, z, x, top, z, Material.OAK_LOG);
            }
            box(16, 1, 4, 16, top, 4, Material.OAK_LOG);
            BlockData ladder = Material.LADDER.createBlockData(data -> ((Directional) data).setFacing(BlockFace.SOUTH));
            for (int y = 1; y <= top; y++) set(16, y, 5, ladder);
            box(13, top, 1, 19, top, 4, Material.OAK_PLANKS);
        }

        private void trees() {
            BlockData leaves = Material.OAK_LEAVES.createBlockData(data -> ((Leaves) data).setPersistent(true));
            for (int[] tree : new int[][] {{5, 21}, {12, 19}, {30, 38}}) {
                for (int y = 4; y <= 7; y++) {
                    int reach = y < 6 ? 2 : 1;
                    for (int x = -reach; x <= reach; x++) {
                        for (int z = -reach; z <= reach; z++) {
                            if (reach == 2 && Math.abs(x) == 2 && Math.abs(z) == 2) continue;
                            set(tree[0] + x, y, tree[1] + z, leaves);
                        }
                    }
                }
                box(tree[0], 1, tree[1], tree[0], 6, tree[1], Material.OAK_LOG);
            }
        }

        private void targets() {
            for (int x : new int[] {28, 31, 34}) {
                BlockData post = Material.OAK_LOG.createBlockData(data -> ((Orientable) data).setAxis(Axis.Y));
                set(x, 1, 2, post);
                set(x, 2, 2, Material.TARGET);
            }
            box(28, 0, 27, 32, 0, 27, Material.WHITE_CONCRETE); // 25 blocks away
        }

        private void house() {
            box(36, 0, 32, 43, 0, 39, Material.SPRUCE_PLANKS);
            box(36, 1, 32, 43, 3, 39, Material.OAK_PLANKS);
            box(37, 1, 33, 42, 3, 38, Material.AIR);
            box(36, 4, 32, 43, 4, 39, Material.SPRUCE_PLANKS);
            box(36, 1, 35, 36, 2, 36, Material.AIR);
            box(39, 2, 32, 40, 2, 32, Material.GLASS);
            box(39, 2, 39, 40, 2, 39, Material.GLASS);
            set(37, 1, 33, Material.CRAFTING_TABLE);
            set(38, 1, 33, Material.FURNACE);
            set(39, 1, 33, Material.SMITHING_TABLE);
            set(40, 1, 33, Material.GRINDSTONE);
            set(42, 1, 33, Material.ENCHANTING_TABLE);
            set(37, 1, 38, Material.ANVIL);
            set(39, 1, 38, Material.BREWING_STAND);
            set(41, 1, 38, Material.CHEST);
            for (int z : new int[] {34, 37}) set(40, 3, z, Material.LANTERN.createBlockData(data -> ((Lantern) data).setHanging(true)));
        }

        private void hall() {
            box(HALL_WEST, 0, SIZE, HALL_EAST, 0, END - 1, Material.POLISHED_DEEPSLATE);
            box(HALL_WEST, 1, SIZE, HALL_EAST, HALL_HEIGHT, END - 1, Material.DEEPSLATE_TILES);
            box(HALL_WEST + 1, 1, SIZE + 1, HALL_EAST - 1, HALL_HEIGHT - 1, END - 2, Material.AIR);
            // A wall on both sides of it, and a way in
            box(0, 1, SIZE, HALL_WEST - 1, 3, SIZE, Material.STONE_BRICKS);
            box(HALL_EAST + 1, 1, SIZE, SIZE - 1, 3, SIZE, Material.STONE_BRICKS);
            box(22, 1, SIZE, 25, 3, SIZE, Material.AIR);
            for (int x = HALL_WEST + 3; x < HALL_EAST; x += 4) {
                for (int z : new int[] {54, 58}) set(x, HALL_HEIGHT - 1, z, Material.LANTERN.createBlockData(data -> ((Lantern) data).setHanging(true)));
            }
            for (int i = 0; i < stands(); i++) {
                if (i < Relic.values().length) {
                    BlockVector stand = stand(i);
                    set(stand.getBlockX(), 1, stand.getBlockZ(), Material.CHISELED_QUARTZ_BLOCK);
                }
            }
        }
    }
}
