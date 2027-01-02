package com.whymertech.worldresetondeath.challenges;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.util.BoundingBox;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/**
 * Looks for a place to put an arena: fairly flat ground with a way in, well away from anything players have built, from
 * spawn, and from villages and the like.
 */
public class ArenaFinder extends SiteFinder<ArenaFinder.Site> {

    public record Site(Block center, BlockFace door) {}

    private static final int TRIES = 48;
    private static final int TRIES_PER_DISTANCE = 16;
    private static final int NEAREST = 100;
    private static final int DISTANCE_STEP = 100;
    private static final double DISTANCE_TO_SPAWN = 64;

    private static final int FLAT = 4;
    private static final int FAIRLY_FLAT = 8;

    private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST);

    private final Predicate<Location> isNearArena;

    public ArenaFinder(GameManager gameManager, WorldKeeper worlds, Predicate<Location> isNearArena) {
        super(gameManager, worlds, TRIES, ArenaBlueprint.RADIUS);
        this.isNearArena = isNearArena;
    }

    @Override
    protected double distance(int tries) {
        return NEAREST + DISTANCE_STEP * (tries / TRIES_PER_DISTANCE + ThreadLocalRandom.current().nextDouble());
    }

    @Override
    protected boolean isWorthLooking(Location spot) {
        Location spawn = spot.getWorld().getSpawnLocation();
        return Math.hypot(spot.getX() - spawn.getX(), spot.getZ() - spawn.getZ()) >= DISTANCE_TO_SPAWN && !isNearArena.test(spot) && !isBuiltUp(spot) && !isWater(spot);
    }

    @Override
    protected Site check(Location spot, int tries) {
        return checkGround(spot, tries >= TRIES_PER_DISTANCE ? FAIRLY_FLAT : FLAT);
    }

    private static Site checkGround(Location spot, int tolerance) {
        World world = spot.getWorld();
        List<Integer> heights = new ArrayList<>();
        for (int x = -12; x <= 12; x += 3) {
            for (int z = -12; z <= 12; z += 3) {
                int blockX = spot.getBlockX() + Math.clamp(x, -ArenaBlueprint.RADIUS, ArenaBlueprint.RADIUS);
                int blockZ = spot.getBlockZ() + Math.clamp(z, -ArenaBlueprint.RADIUS, ArenaBlueprint.RADIUS);
                Block ground = ground(world, blockX, blockZ);
                if (ground == null) return null;
                heights.add(ground.getY());
            }
        }
        int[] sorted = heights.stream().mapToInt(Integer::intValue).sorted().toArray();
        if (sorted[sorted.length * 9 / 10] - sorted[sorted.length / 10] > tolerance) return null;

        Block center = world.getBlockAt(spot.getBlockX(), sorted[sorted.length / 2], spot.getBlockZ());
        if (center.getY() + ArenaBlueprint.TOP >= world.getMaxHeight() || center.getY() + ArenaBlueprint.BOTTOM < world.getMinHeight()) return null;
        return SIDES.stream().filter(side -> canWalkIn(center, side)).findFirst().map(side -> new Site(center, side)).orElse(null);
    }

    /** Whether the ground in front of this side is level with the floor. */
    private static boolean canWalkIn(Block center, BlockFace side) {
        for (int out = ArenaBlueprint.RADIUS + 1; out <= ArenaBlueprint.RADIUS + 3; out++) {
            int x = center.getX() + side.getModX() * out;
            int z = center.getZ() + side.getModZ() * out;
            if (!center.getWorld().isChunkLoaded(x >> 4, z >> 4)) return false;
            Block ground = ground(center.getWorld(), x, z);
            if (ground == null || Math.abs(ground.getY() - center.getY()) > 1) return false;
            if (!ground.getRelative(0, 1, 0).isPassable() || !ground.getRelative(0, 2, 0).isPassable()) return false;
        }
        return true;
    }

    @Override
    protected boolean isFree(Site site, List<Chunk> around) {
        Block center = site.center();
        return !hasHome(around) && !hasStructure(around, new BoundingBox(center.getX(), center.getY() + ArenaBlueprint.BOTTOM, center.getZ(), center.getX() + 1, center.getY() + ArenaBlueprint.TOP, center.getZ() + 1)
            .expand(ArenaBlueprint.RADIUS, 0, ArenaBlueprint.RADIUS)) && !hasPlayer(center, ArenaBlueprint.RADIUS);
    }

    /** Where players are put outside an arena: on the ground in front of its door, facing it. */
    static Location exit(ArenaBlueprint blueprint) {
        BlockFace door = blueprint.door();
        int out = ArenaBlueprint.RADIUS + 3;
        Block center = blueprint.center();
        Block ground = ground(center.getWorld(), center.getX() + door.getModX() * out, center.getZ() + door.getModZ() * out);
        // Someone may have dug it away in the meantime
        int y = ground != null && Math.abs(ground.getY() - center.getY()) <= 3 ? ground.getY() : center.getY();
        Location exit = new Location(center.getWorld(), center.getX() + door.getModX() * out + 0.5, y + 1, center.getZ() + door.getModZ() * out + 0.5);
        return exit.setDirection(door.getOppositeFace().getDirection());
    }
}
