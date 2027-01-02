package com.whymertech.worldresetondeath.trials;

import java.util.List;
import java.util.function.Consumer;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.BlockVector;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.challenges.SiteFinder;

/**
 * A {@link Course} high up in the air, and the glowing pad on the ground that takes you there.
 *
 * @param pad  the block in the middle of the pad, level with the ground
 * @param seed what the course was made with
 */
record SkyPlace(Block pad, long seed, Course course) implements TrialPlace {

    /** Goes up when courses are built in another way, because only the seed is saved. */
    static final int LAYOUT = 2;
    /** Above every tree and mountain that it can be over. */
    static final int HEIGHT = 208;
    /** How far someone can fall below the course, and how much room there is around and above it. */
    static final int BELOW = 8;
    static final int AROUND = 12;
    private static final int ABOVE = 12;

    static SkyPlace load(ConfigurationSection section, World world, java.util.function.LongFunction<Course> maker) {
        List<Integer> pad = section.getIntegerList("pad");
        long seed = section.getLong("seed");
        return new SkyPlace(world.getBlockAt(pad.get(0), pad.get(1), pad.get(2)), seed, maker.apply(seed));
    }

    @Override
    public void save(ConfigurationSection section) {
        section.set("pad", List.of(pad.getX(), pad.getY(), pad.getZ()));
        section.set("seed", seed);
        section.set("layout", LAYOUT);
    }

    /** The middle of the bottom of the course. */
    @Override
    public Block center() {
        return pad.getWorld().getBlockAt(pad.getX(), HEIGHT, pad.getZ());
    }

    Block at(BlockVector offset) {
        return center().getRelative(offset.getBlockX(), offset.getBlockY(), offset.getBlockZ());
    }

    /** Where someone stands on a platform. */
    Location on(Course.Platform platform) {
        return at(platform.center()).getLocation().add(0.5, 1, 0.5);
    }

    boolean isOn(Course.Platform platform, Location location) {
        Vector offset = location.toVector().subtract(on(platform).toVector());
        double reach = platform.radius() + 0.8;
        return Math.abs(offset.getX()) <= reach && Math.abs(offset.getZ()) <= reach && offset.getY() > -0.1 && offset.getY() < 1.3;
    }

    /** Where it starts, looking at the next part. */
    Location start() {
        Location start = on(course.platforms().getFirst());
        return start.setDirection(at(course.path().get(1)).getLocation().add(0.5, 1, 0.5).subtract(start).toVector());
    }

    boolean isOnPad(Location location) {
        return isPad(location.getBlock().getRelative(0, -1, 0)) || isPad(location.getBlock());
    }

    private boolean isPad(Block block) {
        return block.getWorld().equals(pad.getWorld()) && block.getY() == pad.getY() && Math.abs(block.getX() - pad.getX()) <= 1 && Math.abs(block.getZ() - pad.getZ()) <= 1;
    }

    @Override
    public boolean isInRoom(Location location) {
        int reach = course.radius() + AROUND;
        return location.getWorld().equals(pad.getWorld())
            && Math.abs(location.getX() - pad.getX()) <= reach && Math.abs(location.getZ() - pad.getZ()) <= reach
            && location.getY() >= HEIGHT - BELOW && location.getY() <= HEIGHT + course.top() + ABOVE;
    }

    @Override
    public boolean contains(Location location) {
        return isInRoom(location) || isPad(location.getBlock());
    }

    @Override
    public boolean isOwnBlock(Block block) {
        return true;
    }

    @Override
    public boolean allowsBuilding() {
        return false;
    }

    /** Next to the pad, or someone who leaves would go right back up. */
    @Override
    public Location exit() {
        for (int[] side : new int[][] {{3, 0}, {0, 3}, {-3, 0}, {0, -3}}) {
            Block ground = SiteFinder.ground(pad.getWorld(), pad.getX() + side[0], pad.getZ() + side[1]);
            if (ground == null || Math.abs(ground.getY() - pad.getY()) > 3) continue;
            Location exit = ground.getLocation().add(0.5, 1, 0.5);
            return exit.setDirection(pad.getLocation().add(0.5, 1, 0.5).subtract(exit).toVector());
        }
        return pad.getLocation().add(3.5, 1, 0.5);
    }

    @Override
    public List<Location> spawnSpots() {
        return List.of(start());
    }

    @Override
    public Block entrance() {
        return pad;
    }

    @Override
    public boolean isAltar(Block block) {
        return block.equals(at(course.altar()));
    }

    @Override
    public void forEachBlock(Consumer<Block> action) {} // Nobody can leave anything there

    @Override
    public List<Piece> land() {
        return List.of(new Piece(pad.getLocation().add(-1, 0, -1), new BlockVector(3, 3, 3)));
    }

    @Override
    public void build(boolean first) {
        course.blocks().forEach((offset, material) -> at(offset).setType(course.stageOf(offset) == 0 ? material : Material.AIR, false));
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                pad.getRelative(x, 0, z).setType(x == 0 && z == 0 ? Material.SEA_LANTERN : Material.LIGHT_BLUE_GLAZED_TERRACOTTA, false);
                for (int y = 1; y <= 2; y++) pad.getRelative(x, y, z).setType(Material.AIR, false);
            }
        }
    }

    /** There was nothing but air. */
    @Override
    public void clear() {
        course.blocks().keySet().forEach(offset -> at(offset).setType(Material.AIR, false));
    }
}
