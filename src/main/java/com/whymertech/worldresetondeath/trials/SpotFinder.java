package com.whymertech.worldresetondeath.trials;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.Protection;
import com.whymertech.worldresetondeath.challenges.SiteFinder;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/** Looks for a bit of level ground, 3 by 3 blocks. It gives the block in the middle. */
final class SpotFinder extends SiteFinder<Block> {

    private static final int TRIES = 48;

    private final Protection protection;
    private final double nearest;
    private final double farthest;
    private final Predicate<Location> condition;

    SpotFinder(GameManager gameManager, WorldKeeper worlds, Protection protection, double nearest, double farthest, Predicate<Location> condition) {
        super(gameManager, worlds, TRIES, 2);
        this.protection = protection;
        this.nearest = nearest;
        this.farthest = farthest;
        this.condition = condition;
    }

    @Override
    protected double distance(int tries) {
        return ThreadLocalRandom.current().nextDouble(nearest, farthest);
    }

    @Override
    protected boolean isWorthLooking(Location spot) {
        return condition.test(spot) && !protection.isNear(spot, 24) && !worlds.isBuiltUp(spot.getBlockX() >> 4, spot.getBlockZ() >> 4) && !isWater(spot);
    }

    @Override
    protected Block check(Location spot, int tries) {
        Block middle = ground(spot.getWorld(), spot.getBlockX(), spot.getBlockZ());
        if (middle == null) return null;
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                Block ground = ground(middle.getWorld(), middle.getX() + x, middle.getZ() + z);
                if (ground == null || ground.getY() != middle.getY()) return null;
                if (!ground.getRelative(0, 1, 0).isPassable() || !ground.getRelative(0, 2, 0).isPassable()) return null; // Low leaves
            }
        }
        return middle;
    }

    @Override
    protected boolean isFree(Block middle, List<Chunk> around) {
        BoundingBox box = BoundingBox.of(middle).expand(1, 0, 1).expand(0, 0, 0, 0, 2, 0);
        return !hasStructure(around, box) && !worlds.isTouched(middle.getWorld(), box) && !hasPlayer(middle, 0);
    }
}
