package com.whymertech.worldresetondeath.trials;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.bukkit.Material;
import org.bukkit.util.BlockVector;

/**
 * Blocks in the sky to get across. Positions are from the middle of the bottom. It starts on the first platform and
 * ends on the last one, and the ones in between are where someone who falls comes back.
 */
final class Course {

    /** @param radius 1 for 3 by 3 blocks */
    record Platform(BlockVector center, int radius) {}

    private static final Material START = Material.SMOOTH_QUARTZ;
    private static final Material SAVED = Material.LIME_CONCRETE;
    private static final Material FINISH = Material.GOLD_BLOCK;
    private static final Material LIGHT = Material.SEA_LANTERN;
    private static final Material ALTAR = Material.LODESTONE;

    private final Map<BlockVector, Material> blocks = new LinkedHashMap<>();
    private final List<Platform> platforms = new ArrayList<>();
    /** Single blocks and platforms in the order they're meant to be reached in. */
    private final List<BlockVector> path = new ArrayList<>();
    private BlockVector altar;

    Map<BlockVector, Material> blocks() {
        return blocks;
    }

    List<Platform> platforms() {
        return platforms;
    }

    List<BlockVector> path() {
        return path;
    }

    BlockVector altar() {
        return altar;
    }

    /** How far it goes from the middle, to any side. */
    int radius() {
        return blocks.keySet().stream().mapToInt(block -> Math.max(Math.abs(block.getBlockX()), Math.abs(block.getBlockZ()))).max().orElse(0);
    }

    int top() {
        return blocks.keySet().stream().mapToInt(BlockVector::getBlockY).max().orElse(0);
    }

    // ---------------------------------------------------------------- Building blocks

    private void put(int x, int y, int z, Material material) {
        blocks.put(new BlockVector(x, y, z), material);
    }

    private void step(BlockVector at, Material material) {
        path.add(at);
        blocks.put(at, material);
    }

    private void platform(BlockVector center, int radius, Material material) {
        path.add(center);
        platforms.add(new Platform(center, radius));
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) put(center.getBlockX() + x, center.getBlockY(), center.getBlockZ() + z, x == 0 && z == 0 ? LIGHT : material);
        }
    }

    /** With the altar at the edge. */
    private void start(BlockVector center, int radius) {
        platform(center, radius, START);
        altar = new BlockVector(center.getBlockX() + radius, center.getBlockY() + 1, center.getBlockZ());
        blocks.put(altar, ALTAR);
    }

    // ---------------------------------------------------------------- The Climb

    private static final int TOWER_RADIUS = 7;
    private static final int SECTIONS = 3;
    private static final int STEPS_PER_SECTION = 11;
    private static final double JUMP = 2.8;
    private static final double DOUBLE_JUMP = 3.6;

    /** A spiral around a pillar. Every third step is so high that it takes a double jump. */
    static Course climb(Random random) {
        Course course = new Course();
        int turn = random.nextBoolean() ? 1 : -1;
        double angle = random.nextDouble(2 * Math.PI);
        BlockVector last = around(angle, 0);
        course.start(last, 2);
        int extra = 2; // Platforms are bigger, so what comes next is farther from the middle of it
        for (int section = 1; section <= SECTIONS; section++) {
            for (int i = 1; i <= STEPS_PER_SECTION; i++) {
                boolean isDouble = i % 3 == 0;
                boolean isPlatform = i == STEPS_PER_SECTION;
                double distance = (isDouble ? DOUBLE_JUMP : JUMP) + extra + (isPlatform ? 1 : 0);
                int height = last.getBlockY() + (isDouble ? 2 : 1);
                BlockVector next = around(angle, height);
                while (Math.hypot(next.getX() - last.getX(), next.getZ() - last.getZ()) < distance) next = around(angle += turn * 0.02, height);
                if (isPlatform) course.platform(next, 1, section == SECTIONS ? FINISH : SAVED);
                else course.step(next, isDouble ? Material.LIGHT_BLUE_CONCRETE : Material.WHITE_CONCRETE);
                extra = isPlatform ? 1 : 0;
                last = next;
            }
        }
        for (int y = 0; y <= last.getBlockY() + 2; y++) {
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    if (Math.abs(x) + Math.abs(z) == 3) course.put(x, y, z, y % 6 == 3 ? LIGHT : Material.QUARTZ_BRICKS);
                }
            }
        }
        return course;
    }

    private static BlockVector around(double angle, int y) {
        return new BlockVector((int) Math.round(Math.cos(angle) * TOWER_RADIUS), y, (int) Math.round(Math.sin(angle) * TOWER_RADIUS));
    }
}
