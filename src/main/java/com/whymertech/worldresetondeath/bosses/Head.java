package com.whymertech.worldresetondeath.bosses;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.boss.BarColor;

/** The three that the Wither splits into. */
enum Head {

    THIEF("The Thief", NamedTextColor.GREEN, BarColor.GREEN, 60, "steals your potion effects and uses them itself. Poison too"),
    GRAVEDIGGER("The Gravedigger", NamedTextColor.YELLOW, BarColor.YELLOW, 70, "raises wither skeletons from graves, until you break the graves"),
    GUNNER("The Gunner", NamedTextColor.RED, BarColor.RED, 28, "shoots fast, and aims where you're going to be");

    private final String title;
    private final NamedTextColor color;
    private final BarColor bar;
    private final int ticksBetweenShots;
    private final String description;

    Head(String title, NamedTextColor color, BarColor bar, int ticksBetweenShots, String description) {
        this.title = title;
        this.color = color;
        this.bar = bar;
        this.ticksBetweenShots = ticksBetweenShots;
        this.description = description;
    }

    String title() {
        return title;
    }

    NamedTextColor color() {
        return color;
    }

    BarColor bar() {
        return bar;
    }

    int ticksBetweenShots() {
        return ticksBetweenShots;
    }

    String description() {
        return description;
    }
}
