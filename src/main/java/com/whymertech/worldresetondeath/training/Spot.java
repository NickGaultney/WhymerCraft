package com.whymertech.worldresetondeath.training;

import com.whymertech.worldresetondeath.trials.Trial;
import org.bukkit.util.BlockVector;

/**
 * Somewhere in a training room that players can go to.
 *
 * @param trial what they want to practice there, or null
 */
record Spot(Scene scene, BlockVector place, float yaw, Trial trial) {

    static final float SOUTH = 0;
    static final float WEST = 90;
    static final float NORTH = 180;

    Spot(Scene scene, int x, int y, int z, float yaw) {
        this(scene, new BlockVector(x, y, z), yaw, null);
    }

    Spot with(Trial trial) {
        return new Spot(scene, place, yaw, trial);
    }
}
