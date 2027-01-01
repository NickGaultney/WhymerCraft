package com.whymertech.worldresetondeath;

/** Something that changes for one day and night. {@link AugmentEffects} does the actual work. */
public enum Augment {

    // Stronger mobs
    DOUBLE_HEALTH("Double Health", "Mobs have twice as much health."),
    DOUBLE_SPEED("Double Speed", "Mobs move twice as fast."),
    HEAVY_HITTERS("Heavy Hitters", "Mobs knock you much further back."),
    VENOMOUS("Venomous", "Getting hit by a mob poisons you."),
    VAMPIRES("Vampires", "Mobs heal themselves when they hurt you."),
    REGROWTH("Regrowth", "Mobs slowly heal."),
    THORNY("Thorny", "Hitting a mob up close hurts you a little too."),
    SUNPROOF("Sunproof", "Mobs don't burn in daylight."),
    UNSEEN("Unseen", "Mobs are invisible, but not what they wear or hold."),
    SHARPSHOOTERS("Sharpshooters", "Skeletons shoot twice as fast."),
    WEB_SLINGERS("Web Slingers", "Spiders trap you in cobwebs when they hit you."),
    ANGRY_ENDERMEN("Angry Endermen", "Every enderman is out to get you."),
    GIANTS("Giants", "Mobs are bigger and hit 50% harder.", Group.SIZE),
    TINY_TERRORS("Tiny Terrors", "Mobs are half as big and a bit faster.", Group.SIZE),

    // More or different mobs
    EXTRA_SPAWNS("Extra Spawns", "Up to twice as many mobs spawn."),
    TWO_FOR_ONE("Two for One", "Some mobs you kill are replaced by another one."),
    RELENTLESS("Relentless", "A monster comes after every player every 30 seconds, unless everything around them is lit."),
    BIG_BOOMS("Big Booms", "Explosions are twice as big, and there are more creepers.", Group.SPAWNS),
    CHARGED_CREEPERS("Charged Creepers", "Every creeper is charged, and there are more of them.", Group.SPAWNS),
    CREEPERS_ONLY("Creepers Only", "Creepers are the only monsters that spawn in the overworld.", Group.SPAWNS),
    ONE_OF_A_KIND("One of a Kind", "Only one kind of monster spawns in the overworld today:", Group.SPAWNS),
    BABY_BOOM("Baby Boom", "Only baby monsters spawn in the overworld, and there are more of them.", Group.SPAWNS),
    INVASION("Invasion", "Mobs from other places show up.", Group.SPAWNS),
    ZOMBIE_SWARMS("Zombie Swarms", "Zombies come in packs of 5 and notice you from 3 times as far.", Group.SPAWNS),

    // Weather
    HOT_SUN("Super Hot Sun", "Sunlight burns you. Stay in the shade or wear a helmet, which slowly wears out.", Group.WEATHER),
    BITTER_COLD("Bitter Cold", "You freeze under the open sky. Stay near a light, get under cover or wear leather.", Group.WEATHER),
    WATERLOGGED("Waterlogged", "It rains all day, and wet hands sometimes drop what they're holding.", Group.WEATHER),
    THUNDERSTORM("Thunderstorm", "Lightning keeps striking near anyone under the open sky.", Group.WEATHER),

    // Everything else
    HOT_FEET("Hot Feet", "Fire sometimes breaks out right where you're standing."),
    PITCH_BLACK("Pitch Black", "Darkness closes in on you at night."),
    INSOMNIA("Insomnia", "Nobody can sleep tonight."),
    FAMINE("Famine", "You get hungry twice as fast."),
    NO_REST("No Rest", "A full stomach doesn't heal you. Potions and golden apples still do."),
    GLASS_CANNONS("Glass Cannons", "Players and mobs both hit each other 50% harder."),
    MOON_GRAVITY("Moon Gravity", "Everyone jumps higher and falls slower, and so do the mobs."),
    JACKPOT("Jackpot", "A lucky day: mobs drop twice as much loot and experience.");

    /** Only one augment of each group can be active at a time. */
    public enum Group { SIZE, SPAWNS, WEATHER }

    private final String title;
    private final String description;
    private final Group group;

    Augment(String title, String description) {
        this(title, description, null);
    }

    Augment(String title, String description, Group group) {
        this.title = title;
        this.description = description;
        this.group = group;
    }

    public String title() {
        return title;
    }

    public String description() {
        return description;
    }

    public boolean fitsWith(Augment other) {
        return other != this && (group == null || group != other.group);
    }

    /** Nobody has a helmet, a torch or a roof yet when a run starts. */
    public boolean canBeFirst() {
        return this != HOT_SUN && this != BITTER_COLD;
    }
}
