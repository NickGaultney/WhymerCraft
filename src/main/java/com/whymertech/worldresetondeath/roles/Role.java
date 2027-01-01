package com.whymertech.worldresetondeath.roles;

import java.util.List;

import org.bukkit.Location;
import org.bukkit.Material;

public interface Role {
    Location getRoleSpawnLocation();
    void preparePlayer();
    void resetPlayer();
    boolean canDoubleJump();
    String name();
    void addEffects();
    Material favoriteFood();

    /** Whether this role is allowed to eat this food. */
    default boolean canEat(Material food) {
        return true;
    }

    /** Called every second while the player is in the run. */
    default void everySecond() {
    }

    /** Whether two rows of the player's inventory are locked. */
    default boolean hasHalfInventory() {
        return false;
    }

    /** What's good and bad about the role, for the description players get when they enter a run. */
    List<String> pros();
    List<String> cons();
}
