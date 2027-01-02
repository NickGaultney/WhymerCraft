package com.whymertech.worldresetondeath.roles;

import java.util.List;

import org.bukkit.Location;
import org.bukkit.Material;

public interface Role {
    Location getRoleSpawnLocation();
    void preparePlayer();

    /** The same, but without touching the world of the run. */
    default void prepareForTraining() {
        preparePlayer();
    }

    void resetPlayer();
    boolean canDoubleJump();
    String name();
    void addEffects();
    Material favoriteFood();

    /** Whether this role is allowed to eat this food. */
    default boolean canEat(Material food) {
        return true;
    }

    /** How hard this role hits with whatever it's holding, compared to a normal player. */
    default double meleeDamage() {
        return 1;
    }

    /** Called every second while the player is in the run. */
    default void everySecond() {
    }

    /** Whether two rows of the player's inventory are locked. */
    default boolean hasHalfInventory() {
        return false;
    }

    /** The role in a few lines of at most 28 characters, because longer ones don't fit on small screens. They start with + or -. */
    List<String> summary();

    /** Everything that's good and bad about the role, for the book that explains it. */
    List<String> pros();
    List<String> cons();
}
