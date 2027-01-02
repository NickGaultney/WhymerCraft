package com.whymertech.worldresetondeath.training;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;

/** Someone who stands there in place of another player. */
final class StandIn {

    private StandIn() {}

    static Mannequin create(Location location, String name) {
        return location.getWorld().spawn(location, Mannequin.class, mannequin -> {
            mannequin.setPersistent(false);
            mannequin.setDescription(null);
            mannequin.customName(Component.text(name, NamedTextColor.GREEN));
            mannequin.setCustomNameVisible(true);
        });
    }

    static void showHealth(LivingEntity standIn) {
        long hearts = Math.round(standIn.getHealth()) / 2;
        long most = Math.round(standIn.getAttribute(Attribute.MAX_HEALTH).getValue()) / 2;
        standIn.customName(Component.text("Teammate ", NamedTextColor.GREEN).append(Component.text(hearts + " of " + most + " hearts", hearts < most ? NamedTextColor.RED : NamedTextColor.GRAY)));
    }
}
