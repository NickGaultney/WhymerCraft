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
    Role role;

    Practice(Player player, TrainingRoom room, SavedPlayer saved) {
        this.player = player;
        this.room = room;
        this.saved = saved;
    }
}
