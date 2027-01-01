package com.whymertech.worldresetondeath;

import org.bukkit.Material;

/** Something that gets worse for the rest of the run each time players clear an objective. They vote for one of three. */
public enum Curse {

    // Only these three are made for it. The others are augments that never go away
    ELITES("Elites", "1 in 10 monsters is a mini-boss with two powers. They drop something good.", Material.GOLDEN_HELMET),
    HUNTED("Hunted", "The Hunter comes for you every third night, and it knows where you are.", Material.CROSSBOW),
    ENDLESS_NIGHT("Endless Night", "The sun never comes up, and days go by more than twice as fast.", Material.BLACK_CONCRETE),

    DOUBLE_HEALTH(Augment.DOUBLE_HEALTH, Material.GOLDEN_APPLE),
    HEAVY_HITTERS(Augment.HEAVY_HITTERS, Material.ANVIL),
    VENOMOUS(Augment.VENOMOUS, Material.SPIDER_EYE),
    VAMPIRES(Augment.VAMPIRES, Material.REDSTONE),
    REGROWTH(Augment.REGROWTH, Material.GHAST_TEAR),
    SHARPSHOOTERS(Augment.SHARPSHOOTERS, Material.BOW),
    TWO_FOR_ONE(Augment.TWO_FOR_ONE, Material.ROTTEN_FLESH),
    RELENTLESS(Augment.RELENTLESS, Material.CLOCK);

    private final String title;
    private final String description;
    private final Material icon;
    private final Augment augment;

    Curse(String title, String description, Material icon) {
        this.title = title;
        this.description = description;
        this.icon = icon;
        this.augment = null;
    }

    Curse(Augment augment, Material icon) {
        this.title = augment.title();
        this.description = augment.description();
        this.icon = icon;
        this.augment = augment;
    }

    public String title() {
        return title;
    }

    public String description() {
        return description;
    }

    public Material icon() {
        return icon;
    }

    /** The augment this makes permanent, or null if it's something of its own. */
    public Augment augment() {
        return augment;
    }
}
