package com.whymertech.worldresetondeath;

/** Something that changes about the mobs for one day and night. {@link Augments} does the actual work. */
public enum Augment {

    DOUBLE_HEALTH("Double Health", "Mobs have twice as much health."),
    DOUBLE_SPEED("Double Speed", "Mobs move twice as fast."),
    EXTRA_SPAWNS("Extra Spawns", "Up to twice as many mobs spawn."),
    BIG_BOOMS("Big Booms", "Explosions are twice as big, and there are more creepers."),
    INVASION("Invasion", "Mobs from other places show up."),
    ANGRY_ENDERMEN("Angry Endermen", "Every enderman is out to get you."),
    ZOMBIE_SWARMS("Zombie Swarms", "Zombies come in packs of 5 and notice you from 3 times as far."),
    SHARPSHOOTERS("Sharpshooters", "Skeletons shoot twice as fast."),
    VENOMOUS("Venomous", "Getting hit by a mob poisons you."),
    VAMPIRES("Vampires", "Mobs heal themselves when they hurt you."),
    SUNPROOF("Sunproof", "Mobs don't burn in daylight."),
    HEAVY_HITTERS("Heavy Hitters", "Mobs knock you much further back.");

    private final String title;
    private final String description;

    Augment(String title, String description) {
        this.title = title;
        this.description = description;
    }

    public String title() {
        return title;
    }

    public String description() {
        return description;
    }
}
