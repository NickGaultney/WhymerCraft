package com.whymertech.worldresetondeath;

/** Something that makes the first {@link #NIGHTS} nights of a run easier. They're chosen before the run starts. */
public enum Handicap {

    CALM("Calm start", "There are no augments or extra difficulty for the first 2 nights."),
    RESPAWN("Respawning", "Anyone who dies in the first 2 nights respawns with their items.");

    public static final int NIGHTS = 2;

    private final String title;
    private final String description;

    Handicap(String title, String description) {
        this.title = title;
        this.description = description;
    }

    public String title() {
        return title;
    }

    public String description() {
        return description;
    }

    /** What it's called in commands and in the game log. */
    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
