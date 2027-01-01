package com.whymertech.worldresetondeath.challenges;

import java.util.List;
import java.util.function.Consumer;

import org.bukkit.Location;
import org.bukkit.block.Block;

/** A place that the game has put in the world for a while, like an arena or a trial. */
public interface Ground {

    /** The middle of it. */
    Block center();

    boolean contains(Location location);

    default boolean contains(Block block) {
        return contains(block.getLocation());
    }

    /** Whether this is where the fight is, and not in a wall, a doorway or on the stairs. */
    boolean isInRoom(Location location);

    /** Whether this block belongs to the place, and not to a player. Only ask this about blocks that are inside it. */
    boolean isOwnBlock(Block block);

    /** Whether players may put blocks down in the parts that are empty. */
    default boolean allowsBuilding() {
        return true;
    }

    /** Where players are put when they're out of it. */
    Location exit();

    /** Where monsters can show up. Players may have put something there. */
    List<Location> spawnSpots();

    /** Everywhere that players may have left something. */
    void forEachBlock(Consumer<Block> action);
}
