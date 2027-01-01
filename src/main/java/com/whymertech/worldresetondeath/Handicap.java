package com.whymertech.worldresetondeath;

/** Something that makes the first few nights of a run easier. They're chosen before the run starts. */
public enum Handicap {

    CALM("Calm start", "There are no augments or extra difficulty for the %s."),
    RESPAWN("Respawning", "Anyone who dies in the %s respawns with their items.");

    public static final int DEFAULT_NIGHTS = 2;
    public static final int MOST_NIGHTS = 100;

    private final String title;
    private final String description;

    Handicap(String title, String description) {
        this.title = title;
        this.description = description;
    }

    public String title() {
        return title;
    }

    public String description(int nights) {
        return String.format(description, nights == 1 ? "first night" : "first " + nights + " nights");
    }

    /** What it's called in commands and in the game log. */
    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
