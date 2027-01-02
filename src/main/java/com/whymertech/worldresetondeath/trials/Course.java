package com.whymertech.worldresetondeath.trials;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

import org.bukkit.Material;
import org.bukkit.util.BlockVector;
import org.bukkit.util.Vector;

/**
 * Blocks in the sky to get across. Positions are from the middle of the bottom. It starts on the first platform and
 * ends on the last one, and the ones in between are where someone who falls comes back.
 */
final class Course {

    /** @param radius 1 for 3 by 3 blocks */
    record Platform(BlockVector center, int radius) {}

    /** A wall that isn't always there. The phase is how many ticks it's ahead of the others. */
    record Gate(List<BlockVector> blocks, int phase) {}

    /** @param direction which way to go through it, level and one block long */
    record Ring(BlockVector center, Vector direction) {

        private static final double INSIDE = 3.2;

        /** Whether someone who went from one place to another went through it. Both are from the middle of it. */
        boolean isCrossed(Vector from, Vector to) {
            double before = from.dot(direction);
            double after = to.dot(direction);
            if (before >= 0 || after < 0) return false;
            return from.clone().add(to.clone().subtract(from).multiply(before / (before - after))).length() <= INSIDE;
        }
    }

    static final Material GATE = Material.RED_STAINED_GLASS;
    static final int RINGS_PER_SAVE = 5;
    private static final Material START = Material.SMOOTH_QUARTZ;
    private static final Material SAVED = Material.LIME_CONCRETE;
    private static final Material FINISH = Material.GOLD_BLOCK;
    private static final Material LIGHT = Material.SEA_LANTERN;
    private static final Material ALTAR = Material.LODESTONE;

    private final Map<BlockVector, Material> blocks = new LinkedHashMap<>();
    private final List<Platform> platforms = new ArrayList<>();
    /** Single blocks and platforms in the order they're meant to be reached in. */
    private final List<BlockVector> path = new ArrayList<>();
    private final List<Gate> gates = new ArrayList<>();
    private final List<Ring> rings = new ArrayList<>();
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

    List<Gate> gates() {
        return gates;
    }

    List<Ring> rings() {
        return rings;
    }

    Map<BlockVector, Material> blocksOf(Platform platform) {
        Map<BlockVector, Material> found = new LinkedHashMap<>();
        forEachOf(platform, offset -> found.put(offset, blocks.get(offset)));
        return found;
    }

    private static void forEachOf(Platform platform, Consumer<BlockVector> action) {
        for (int x = -platform.radius(); x <= platform.radius(); x++) {
            for (int z = -platform.radius(); z <= platform.radius(); z++) action.accept(platform.center().clone().add(new BlockVector(x, 0, z)).toBlockVector());
        }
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

    /** To the side of the first platform that nobody takes off from. */
    private void moveAltar() {
        Platform start = platforms.getFirst();
        Vector way = path.get(1).clone().subtract(start.center());
        boolean alongX = Math.abs(way.getX()) > Math.abs(way.getZ());
        blocks.remove(altar);
        altar = start.center().clone().add(new Vector(alongX ? -Math.signum(way.getX()) * start.radius() : 0, 1, alongX ? 0 : -Math.signum(way.getZ()) * start.radius())).toBlockVector();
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
        return around(angle, TOWER_RADIUS, y);
    }

    private static BlockVector around(double angle, double radius, int y) {
        return new BlockVector((int) Math.round(Math.cos(angle) * radius), y, (int) Math.round(Math.sin(angle) * radius));
    }

    // ---------------------------------------------------------------- Phase Run

    private static final int CORNER = 14;
    private static final int SIDES = 3;
    private static final int NARROWEST_GAP = 5;
    private static final int WIDEST_GAP = 7;
    private static final int GATE_HEIGHT = 4;

    /** Along three sides of a square. Each has a gap, a narrow bridge with two walls, and another gap. */
    static Course phaseRun(Random random) {
        Course course = new Course();
        int turn = random.nextBoolean() ? 1 : -1;
        BlockVector direction = new BlockVector(1, 0, 0);
        BlockVector last = new BlockVector(-CORNER, 0, -CORNER * turn);
        course.start(last, 1);
        for (int side = 1; side <= SIDES; side++) {
            int first = 2 + random.nextInt(NARROWEST_GAP, WIDEST_GAP + 1);
            int end = 2 * CORNER - 2 - random.nextInt(NARROWEST_GAP, WIDEST_GAP + 1);
            for (int step = first; step <= end; step++) {
                BlockVector at = along(last, direction, step);
                if (step == first || step == end) course.step(at, Material.LIGHT_BLUE_CONCRETE);
                else course.put(at.getBlockX(), at.getBlockY(), at.getBlockZ(), Material.WHITE_CONCRETE);
                if (step != first && step != end) continue;
                // A bit wider, so that it isn't too hard to aim for
                for (int sideways = -1; sideways <= 1; sideways += 2) {
                    course.put(at.getBlockX() + direction.getBlockZ() * sideways, at.getBlockY(), at.getBlockZ() + direction.getBlockX() * sideways, Material.LIGHT_BLUE_CONCRETE);
                }
            }
            for (int gate = 1; gate <= 2; gate++) {
                BlockVector middle = along(last, direction, first + (end - first) * gate / 3);
                List<BlockVector> wall = new ArrayList<>();
                for (int sideways = -2; sideways <= 2; sideways++) {
                    for (int y = 1; y <= GATE_HEIGHT; y++) {
                        BlockVector block = new BlockVector(middle.getBlockX() + direction.getBlockZ() * sideways, middle.getBlockY() + y, middle.getBlockZ() + direction.getBlockX() * sideways);
                        wall.add(block);
                        course.blocks.put(block, GATE);
                    }
                }
                course.gates.add(new Gate(List.copyOf(wall), random.nextInt(80)));
            }
            last = along(last, direction, 2 * CORNER);
            course.platform(last, 1, side == SIDES ? FINISH : SAVED);
            direction = new BlockVector(-direction.getBlockZ() * turn, 0, direction.getBlockX() * turn);
        }
        course.moveAltar();
        return course;
    }

    private static BlockVector along(BlockVector from, BlockVector direction, int steps) {
        return new BlockVector(from.getBlockX() + direction.getBlockX() * steps, from.getBlockY(), from.getBlockZ() + direction.getBlockZ() * steps);
    }

    // ---------------------------------------------------------------- Stepping Stones

    private static final int CIRCLE_RADIUS = 22;
    private static final int[] STONES = {3, 2, 2, 2, 1, 1, 1, 1, 1};
    private static final double STONE_ANGLE = Math.toRadians(39);

    /** Around a circle, a bit up or down every time. */
    static Course steppingStones(Random random) {
        Course course = new Course();
        int turn = random.nextBoolean() ? 1 : -1;
        double angle = random.nextDouble(2 * Math.PI);
        int height = 8;
        for (int i = 0; i < STONES.length; i++) {
            BlockVector center = around(angle + i * turn * STONE_ANGLE, CIRCLE_RADIUS + random.nextInt(-1, 2), height);
            if (i == 0) course.start(center, STONES[i]);
            else course.platform(center, STONES[i], i == STONES.length - 1 ? FINISH : SAVED);
            height = Math.clamp(height + random.nextInt(-3, 4), 2, 16);
        }
        course.moveAltar();
        return course;
    }

    // ---------------------------------------------------------------- Ring Race

    private static final int RINGS = 20;
    private static final int RACE_RADIUS = 32;
    private static final double RING_DISTANCE = 14;
    private static final double DOWN_PER_RING = 3.5;
    private static final int LOWEST_RING = 6;
    private static final double RING_SIZE = 4;
    /** Platforms to start from are above the way, so that nobody flies into them. */
    private static final int PLATFORM_ABOVE = 10;

    /** A spiral down. */
    static Course ringRace(Random random) {
        Course course = new Course();
        int turn = random.nextBoolean() ? 1 : -1;
        double step = turn * RING_DISTANCE / RACE_RADIUS;
        double angle = random.nextDouble(2 * Math.PI);
        for (int i = 0; i < RINGS; i++) {
            int height = LOWEST_RING + (int) Math.round((RINGS - 1 - i) * DOWN_PER_RING);
            if (i % RINGS_PER_SAVE == 0) {
                BlockVector above = around(angle - step, RACE_RADIUS, height + PLATFORM_ABOVE);
                if (i == 0) course.start(above, 2);
                else course.platform(above, 1, SAVED);
            }
            BlockVector center = around(angle, RACE_RADIUS, height);
            Vector direction = new Vector(-Math.sin(angle) * turn, 0, Math.cos(angle) * turn);
            course.ring(center, direction, i % RINGS_PER_SAVE == RINGS_PER_SAVE - 1 ? Material.LIME_STAINED_GLASS : Material.YELLOW_STAINED_GLASS);
            angle += step;
        }
        course.moveAltar();
        return course;
    }

    private void ring(BlockVector center, Vector direction, Material material) {
        rings.add(new Ring(center, direction));
        path.add(center);
        Vector sideways = new Vector(-direction.getZ(), 0, direction.getX());
        int points = 48;
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            Vector offset = sideways.clone().multiply(Math.cos(angle) * RING_SIZE).setY(Math.sin(angle) * RING_SIZE);
            put((int) Math.round(center.getX() + offset.getX()), (int) Math.round(center.getY() + offset.getY()), (int) Math.round(center.getZ() + offset.getZ()),
                i % 12 == 0 ? LIGHT : material);
        }
    }
}
