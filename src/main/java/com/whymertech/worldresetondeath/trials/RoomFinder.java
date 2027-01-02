package com.whymertech.worldresetondeath.trials;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.util.BoundingBox;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.ArenaBlueprint;
import com.whymertech.worldresetondeath.challenges.Protection;
import com.whymertech.worldresetondeath.challenges.SiteFinder;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/** Looks for ground that's good enough for a room with a staircase. Only the top of the stairs shows. */
final class RoomFinder extends SiteFinder<RoomFinder.Site> {

    /** @param center the middle of the floor */
    record Site(Block center, BlockFace door) {}

    private static final int TRIES = 48;
    private static final int TRIES_NEARBY = 32;
    private static final int REACH = RoomPlace.TO_STAIRS + ArenaBlueprint.RADIUS + 1;
    private static final int ABOVE_BEDROCK = 6;
    private static final int UNEVEN = 2;
    private static final int TO_WAY_OUT = 3;
    private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST);

    private final Protection protection;

    RoomFinder(GameManager gameManager, WorldKeeper worlds, Protection protection) {
        super(gameManager, worlds, TRIES, REACH);
        this.protection = protection;
    }

    @Override
    protected double distance(int tries) {
        return tries < TRIES_NEARBY ? ThreadLocalRandom.current().nextDouble(Trials.NEAREST, Trials.FARTHEST) : ThreadLocalRandom.current().nextDouble(Trials.FARTHEST, 2 * Trials.FARTHEST);
    }

    /** The spot is where the stairs come up. */
    @Override
    protected boolean isWorthLooking(Location spot) {
        return !protection.isNear(spot, Trials.DISTANCE_BETWEEN) && !isBuiltUp(spot) && !isWater(spot);
    }

    @Override
    protected Site check(Location spot, int tries) {
        Block middle = ground(spot.getWorld(), spot.getBlockX(), spot.getBlockZ());
        if (middle == null || middle.getY() - RoomPlace.USUAL_DEPTH + ArenaBlueprint.BOTTOM < middle.getWorld().getMinHeight() + ABOVE_BEDROCK) return null;
        for (int x = -2; x <= 2; x += 2) {
            for (int z = -2; z <= 2; z += 2) {
                Block ground = ground(middle.getWorld(), middle.getX() + x, middle.getZ() + z);
                if (ground == null || Math.abs(ground.getY() - middle.getY()) > UNEVEN) return null;
            }
        }
        for (BlockFace side : SIDES) {
            // Right outside the door, and a step further
            Block near = ground(middle.getWorld(), middle.getX() + TO_WAY_OUT * side.getModX(), middle.getZ() + TO_WAY_OUT * side.getModZ());
            Block far = ground(middle.getWorld(), middle.getX() + (TO_WAY_OUT + 1) * side.getModX(), middle.getZ() + (TO_WAY_OUT + 1) * side.getModZ());
            if (near == null || far == null || near.getY() != middle.getY() || Math.abs(far.getY() - middle.getY()) > 1) continue;
            if (isBlocked(near) || isBlocked(far)) continue;
            return new Site(middle.getRelative(side.getOppositeFace(), RoomPlace.TO_STAIRS).getRelative(0, -RoomPlace.USUAL_DEPTH, 0), side);
        }
        return null;
    }

    /** For example by a tree. Leaves don't count, because those are cleared away. */
    private static boolean isBlocked(Block ground) {
        for (int y = 1; y <= 3; y++) {
            Block block = ground.getRelative(0, y, 0);
            if (!block.isPassable() && !block.isReplaceable() && !Tag.LEAVES.isTagged(block.getType())) return true;
        }
        return false;
    }

    @Override
    protected boolean isFree(Site site, List<Chunk> around) {
        BoundingBox room = RoomPlace.roomBox(site.center());
        BoundingBox stairs = RoomPlace.stairsBox(site.center(), site.door(), RoomPlace.USUAL_DEPTH);
        return !hasHome(around) && !hasStructure(around, room.clone().expand(0, 2, 0)) && !hasStructure(around, stairs)
            && !worlds.isTouched(site.center().getWorld(), room) && !worlds.isTouched(site.center().getWorld(), stairs)
            && !hasPlayer(site.center(), REACH);
    }
}
