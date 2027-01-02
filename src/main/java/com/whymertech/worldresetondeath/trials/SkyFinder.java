package com.whymertech.worldresetondeath.trials;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.Protection;
import com.whymertech.worldresetondeath.challenges.SiteFinder;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/** Looks for some open ground with nothing but air high above it. */
final class SkyFinder extends SiteFinder<Block> {

    private static final int TRIES = 48;
    private static final int TRIES_NEARBY = 32;

    private final Protection protection;
    private final int radius;

    /** @param radius how much it takes up around its middle */
    SkyFinder(GameManager gameManager, WorldKeeper worlds, Protection protection, int radius) {
        super(gameManager, worlds, TRIES, radius);
        this.protection = protection;
        this.radius = radius;
    }

    @Override
    protected double distance(int tries) {
        return tries < TRIES_NEARBY ? ThreadLocalRandom.current().nextDouble(Trials.NEAREST, Trials.FARTHEST) : ThreadLocalRandom.current().nextDouble(Trials.FARTHEST, 2 * Trials.FARTHEST);
    }

    @Override
    protected boolean isWorthLooking(Location spot) {
        // Flying over a base is fine, as long as the pad isn't in it
        return !protection.isNear(spot, Trials.DISTANCE_BETWEEN) && !worlds.isBuiltUp(spot.getBlockX() >> 4, spot.getBlockZ() >> 4) && !isWater(spot);
    }

    @Override
    protected Block check(Location spot, int tries) {
        World world = spot.getWorld();
        Block pad = ground(world, spot.getBlockX(), spot.getBlockZ());
        if (pad == null) return null;
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                Block ground = ground(world, pad.getX() + x, pad.getZ() + z);
                if (ground == null || Math.abs(ground.getY() - pad.getY()) > (Math.max(Math.abs(x), Math.abs(z)) <= 1 ? 0 : 1)) return null;
            }
        }
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                // A Hat's island could be there
                if (world.getHighestBlockYAt(pad.getX() + x, pad.getZ() + z, HeightMap.WORLD_SURFACE) >= SkyPlace.HEIGHT - SkyPlace.BELOW - 1) return null;
            }
        }
        return pad;
    }

    @Override
    protected boolean isFree(Block pad, List<Chunk> around) {
        BoundingBox box = BoundingBox.of(pad).expand(1, 0, 1).expand(0, 0, 0, 0, 2, 0);
        return !hasStructure(around, box) && !worlds.isTouched(pad.getWorld(), box) && !hasPlayer(pad, 0);
    }
}
