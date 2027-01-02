package com.whymertech.worldresetondeath.duelists;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Campfire;
import org.bukkit.util.BlockVector;

import com.whymertech.worldresetondeath.challenges.Ground;
import com.whymertech.worldresetondeath.challenges.SiteFinder;

/**
 * A duelist's camp, and the ring around it where the duel is. Only the camp itself changes the land. Nobody can change
 * any blocks in the ring during a duel, and outside of a duel it's like everywhere else.
 */
final class DuelPlace implements Ground {

    static final int RADIUS = 16;
    static final BlockVector CAMP_SIZE = new BlockVector(3, 3, 3);
    private static final int UP = 24;
    private static final int DOWN = 12;
    private static final int DIRECTIONS = 16;
    private static final double START_DISTANCE = 12;
    private static final double OUTSIDE = RADIUS + 3;

    /** Level with the ground, in the middle of the camp. */
    private final Block center;
    private boolean closed;

    DuelPlace(Block center) {
        this.center = center;
    }

    /** Whether there's level ground with enough room above it for a camp. */
    static boolean hasRoomForCamp(Block center) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                Block ground = center.getRelative(x, 0, z);
                if (!ground.isSolid() || !isFree(ground)) return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- The camp

    Location corner() {
        return center.getLocation().add(-1, 0, -1);
    }

    void build() {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                for (int y = 1; y <= 2; y++) center.getRelative(x, y, z).setType(Material.AIR, false);
            }
        }
        center.setType(Material.HAY_BLOCK, false); // Makes the smoke go higher
        light(true);
    }

    void putUp(Material banner) {
        center.getRelative(1, 1, 0).setType(banner, false);
    }

    /** The fire is out during a duel, so that it isn't in the way. */
    private void light(boolean lit) {
        Campfire fire = (Campfire) Material.CAMPFIRE.createBlockData();
        fire.setSignalFire(true);
        fire.setLit(lit);
        center.getRelative(0, 1, 0).setBlockData(fire, false);
    }

    /** Where the duelist waits. */
    Location home() {
        return center.getLocation().add(0.5, 1, 1.5);
    }

    Location besideCamp() {
        List<Location> spots = spots(4);
        return spots.isEmpty() ? exit() : spots.getFirst();
    }

    boolean isLoaded() {
        return center.getWorld().isChunkLoaded(center.getX() >> 4, center.getZ() >> 4);
    }

    private boolean isInCamp(Location location) {
        return Math.abs(location.getBlockX() - center.getX()) <= 1 && Math.abs(location.getBlockZ() - center.getZ()) <= 1
            && location.getBlockY() >= center.getY() && location.getBlockY() <= center.getY() + 2;
    }

    // ---------------------------------------------------------------- The ring

    void close() {
        closed = true;
        light(false);
    }

    void open() {
        closed = false;
        light(true);
    }

    boolean isClosed() {
        return closed;
    }

    boolean isInRing(Location location) {
        if (!location.getWorld().equals(center.getWorld()) || location.getY() < center.getY() - DOWN || location.getY() > center.getY() + UP) return false;
        return Math.hypot(location.getX() - center.getX() - 0.5, location.getZ() - center.getZ() - 0.5) <= RADIUS;
    }

    /** Nobody should stand in lava, on a cactus and so on. */
    private static boolean isFree(Block ground) {
        if (ground.getType() == Material.MAGMA_BLOCK || ground.getType() == Material.CACTUS || ground.getType() == Material.CAMPFIRE) return false;
        for (int y = 1; y <= 2; y++) {
            Block above = ground.getRelative(0, y, 0);
            if (!above.isPassable() || above.isLiquid() || Tag.FIRE.isTagged(above.getType())
                || above.getType() == Material.POWDER_SNOW || above.getType() == Material.COBWEB || above.getType() == Material.SWEET_BERRY_BUSH) return false;
        }
        return true;
    }

    /** The place to stand in this direction, looking at the middle, or null if there isn't any. */
    private Location spot(int direction, double distance) {
        double angle = 2 * Math.PI * direction / DIRECTIONS;
        Location middle = center.getLocation().add(0.5, 1, 0.5);
        Location there = middle.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
        Block ground = SiteFinder.ground(center.getWorld(), there.getBlockX(), there.getBlockZ());
        if (ground == null || Math.abs(ground.getY() - center.getY()) > DOWN || !isFree(ground)) return null;
        Location spot = ground.getLocation().add(0.5, 1, 0.5);
        return spot.setDirection(middle.toVector().subtract(spot.toVector()).setY(0));
    }

    private List<Location> spots(double distance) {
        List<Location> spots = new ArrayList<>();
        for (int direction = 0; direction < DIRECTIONS; direction++) {
            Location spot = spot(direction, distance);
            if (spot != null) spots.add(spot);
        }
        return spots;
    }

    /**
     * Where both start, across from each other and about as high.
     *
     * @return the one closest to the player first, or an empty list if there's no room for a duel here
     */
    List<Location> sides(Location player) {
        List<Location> best = List.of();
        double leastDifference = Double.MAX_VALUE;
        for (int direction = 0; direction < DIRECTIONS / 2; direction++) {
            Location one = spot(direction, START_DISTANCE);
            Location other = spot(direction + DIRECTIONS / 2, START_DISTANCE);
            if (one == null || other == null) continue;
            double difference = Math.abs(one.getY() - other.getY());
            if (difference >= leastDifference) continue;
            leastDifference = difference;
            best = one.distanceSquared(player) <= other.distanceSquared(player) ? List.of(one, other) : List.of(other, one);
        }
        return best;
    }

    /** Points on the edge, just above the ground, each of them equally far from the next. */
    List<Location> edge(int points) {
        World world = center.getWorld();
        List<Location> edge = new ArrayList<>();
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            Location point = center.getLocation().add(0.5 + Math.cos(angle) * RADIUS, 0, 0.5 + Math.sin(angle) * RADIUS);
            Block ground = SiteFinder.ground(world, point.getBlockX(), point.getBlockZ());
            // In water it's on the surface
            point.setY(1 + (ground != null ? ground.getY() : world.getHighestBlockYAt(point.getBlockX(), point.getBlockZ(), HeightMap.MOTION_BLOCKING_NO_LEAVES)));
            edge.add(point);
        }
        return edge;
    }

    // ---------------------------------------------------------------- What the game needs to know about it

    @Override
    public Block center() {
        return center;
    }

    @Override
    public boolean contains(Location location) {
        if (!location.getWorld().equals(center.getWorld())) return false;
        return isInCamp(location) || closed && isInRing(location);
    }

    @Override
    public boolean isInRoom(Location location) {
        return isInRing(location);
    }

    @Override
    public boolean isOwnBlock(Block block) {
        return true;
    }

    @Override
    public boolean allowsBuilding() {
        return false;
    }

    @Override
    public Location exit() {
        List<Location> spots = spots(OUTSIDE);
        return spots.isEmpty() ? home() : spots.getFirst();
    }

    @Override
    public List<Location> spawnSpots() {
        List<Location> spots = spots(START_DISTANCE);
        spots.add(home());
        return spots;
    }

    @Override
    public void forEachBlock(Consumer<Block> action) {} // Nobody can leave anything there
}
