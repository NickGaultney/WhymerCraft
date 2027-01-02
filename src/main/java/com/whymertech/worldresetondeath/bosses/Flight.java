package com.whymertech.worldresetondeath.bosses;

import org.bukkit.Location;
import org.bukkit.entity.EnderDragon;
import org.bukkit.util.Vector;

/** Flies a dragon by hand, because by itself it only circles around the middle of a world. */
final class Flight {

    private static final float MOST_TURN = 9;

    private final EnderDragon dragon;
    private Location at;

    Flight(EnderDragon dragon) {
        this.dragon = dragon;
        this.at = dragon.getLocation();
    }

    Location location() {
        return at.clone();
    }

    /** Call this every tick, even if it should stay where it is. Returns whether it's there. */
    boolean moveTo(Location goal, double speed) {
        Vector way = goal.toVector().subtract(at.toVector());
        double distance = way.length();
        if (distance > 0.01) {
            at.add(way.clone().multiply(Math.min(1, speed / distance)));
            if (Math.hypot(way.getX(), way.getZ()) > 1) turnTo(way);
        }
        // It would fly off on its own otherwise. Going back to hovering makes it forget where it wanted to go
        dragon.setPhase(EnderDragon.Phase.CIRCLING);
        dragon.setPhase(EnderDragon.Phase.HOVER);
        dragon.setVelocity(new Vector());
        dragon.teleport(at);
        return distance <= speed;
    }

    /** Dragons look backward, compared to everything else. */
    private void turnTo(Vector way) {
        float wanted = (float) Math.toDegrees(Math.atan2(-way.getX(), way.getZ())) + 180;
        float turn = Location.normalizeYaw(wanted - at.getYaw());
        at.setYaw(Location.normalizeYaw(at.getYaw() + Math.clamp(turn, -MOST_TURN, MOST_TURN)));
    }
}
