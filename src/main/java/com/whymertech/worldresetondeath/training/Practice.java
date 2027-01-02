package com.whymertech.worldresetondeath.training;

import com.whymertech.worldresetondeath.roles.Role;
import com.whymertech.worldresetondeath.trials.Relic;
import java.util.EnumSet;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/** Someone who's in a training room. */
final class Practice {

    private static final int BACKPACK_SIZE = 18;

    final Player player;
    final TrainingRoom room;
    final SavedPlayer saved;
    final Set<Relic> relics = EnumSet.noneOf(Relic.class);
    final Set<Relic> takenOut = EnumSet.noneOf(Relic.class);
    final Inventory backpack = Bukkit.createInventory(null, BACKPACK_SIZE, Component.text("Backpack"));
    /** The part of the room that they're in, and where they want to go next. */
    Area area;
    Spot goingTo;
    Role role;
    Lesson lesson;
    /** Whether one starts as soon as they've closed the menu. */
    boolean wantsLesson;
    boolean hasLearned;

    Practice(Player player, TrainingRoom room, SavedPlayer saved, Area area) {
        this.player = player;
        this.room = room;
        this.saved = saved;
        this.area = area;
    }
}
