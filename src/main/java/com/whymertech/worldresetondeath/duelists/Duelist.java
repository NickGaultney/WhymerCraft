package com.whymertech.worldresetondeath.duelists;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;

import com.whymertech.worldresetondeath.challenges.BossAbility;

/** Someone who offers players a duel, and gives the winner a prize. They're monsters, but ones with good manners. */
enum Duelist {
    ASH_KNIGHT("The Ash Knight", EntityType.BLAZE, 0.23, Material.BLAZE_POWDER, Material.ORANGE_BANNER,
        "My fire needs a worthy opponent. Is that you?",
        "Throws fireballs, and makes fire burst out of the floor where you stand. Keep moving, and hide behind trees and hills.",
        "An Archer, or anyone with Fire Resistance",
        BossAbility.ERUPT, Material.BLAZE_ROD, 4, "blaze rods");

    private final String title;
    private final EntityType type;
    private final double speed;
    private final Material icon;
    private final Material banner;
    private final String greeting;
    private final String style;
    private final String match;
    private final BossAbility move;
    private final Material prize;
    private final int prizeCount;
    private final String prizeName;

    Duelist(String title, EntityType type, double speed, Material icon, Material banner, String greeting, String style, String match,
            BossAbility move, Material prize, int prizeCount, String prizeName) {
        this.title = title;
        this.type = type;
        this.speed = speed;
        this.icon = icon;
        this.banner = banner;
        this.greeting = greeting;
        this.style = style;
        this.match = match;
        this.move = move;
        this.prize = prize;
        this.prizeCount = prizeCount;
        this.prizeName = prizeName;
    }

    String title() {
        return title;
    }

    EntityType type() {
        return type;
    }

    double speed() {
        return speed;
    }

    Material icon() {
        return icon;
    }

    /** What stands next to their campfire. */
    Material banner() {
        return banner;
    }

    String greeting() {
        return greeting;
    }

    String style() {
        return style;
    }

    /** Who has a good chance against them. */
    String match() {
        return match;
    }

    BossAbility move() {
        return move;
    }

    ItemStack prize() {
        return new ItemStack(prize, prizeCount);
    }

    String describePrize() {
        return prizeCount + " " + prizeName;
    }
}
