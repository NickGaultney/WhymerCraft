package com.whymertech.worldresetondeath.trials;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Up a tower, with boots that can jump twice. */
final class ClimbGame extends CourseGame {

    private static final int SECONDS = 240;

    ClimbGame(Plugin plugin, GameManager gameManager, Trial trial, SkyPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome, SECONDS);
    }

    @Override
    protected int slotsNeeded() {
        return 1;
    }

    @Override
    protected Relic borrowed() {
        return Relic.WIND_BOOTS;
    }

    @Override
    protected void lend(Player player) {
        lendArmor(player, EquipmentSlot.FEET, Relic.WIND_BOOTS);
        player.sendMessage(Component.text("You can borrow the Wind Boots. Press jump again in the air for the blue blocks. It works every 3 seconds.", NamedTextColor.GOLD));
    }
}
