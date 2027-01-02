package com.whymertech.worldresetondeath.bosses;

import net.kyori.adventure.text.format.NamedTextColor;

/** What a crystal gives the dragon. Each of the ten towers has another one, in another order every run. */
enum Power {

    SHIELD("Shield", NamedTextColor.BLUE, "it takes less damage"),
    HEALING("Healing", NamedTextColor.LIGHT_PURPLE, "it heals all the time"),
    FIRE_RAIN("Fire Rain", NamedTextColor.GOLD, "fire falls on marked spots"),
    LIGHTNING("Lightning", NamedTextColor.YELLOW, "it strikes where you just were"),
    DEEP_BREATH("Deep Breath", NamedTextColor.DARK_PURPLE, "its breath is bigger and lasts longer"),
    GUSTS("Gusts", NamedTextColor.WHITE, "wind blows you toward the edge, less so while you sneak"),
    ENDERMEN("Endermen", NamedTextColor.DARK_AQUA, "they attack without being looked at"),
    DARKNESS("Darkness", NamedTextColor.GRAY, "you can't see for a few seconds"),
    LIFT("Lift", NamedTextColor.AQUA, "it throws someone into the air"),
    MIRROR("Mirror", NamedTextColor.GREEN, "some arrows fly back at whoever shot them");

    private final String title;
    private final NamedTextColor color;
    private final String description;

    Power(String title, NamedTextColor color, String description) {
        this.title = title;
        this.color = color;
        this.description = description;
    }

    String title() {
        return title;
    }

    NamedTextColor color() {
        return color;
    }

    String description() {
        return description;
    }
}
