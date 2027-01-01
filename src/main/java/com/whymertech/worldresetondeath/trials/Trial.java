package com.whymertech.worldresetondeath.trials;

import java.util.Map;

import org.bukkit.Material;
import org.bukkit.util.BlockVector;

import com.whymertech.worldresetondeath.challenges.ArenaTheme.Decoration;
import com.whymertech.worldresetondeath.challenges.ArenaTheme.Look;

/** Challenges near spawn. Each one has its own relic. */
public enum Trial {
    HEADHUNTERS("The Headhunters", new Look(Material.DEEPSLATE_TILES, Material.DEEPSLATE_BRICKS, Material.RED_NETHER_BRICKS, Material.OCHRE_FROGLIGHT, Decoration.NONE), Relic.GIANT_SLAYER,
        "Beat 5 mini-bosses. A new one walks in every minute, whether the last one is dead or not."),
    CLIMB("The Climb", Relic.WIND_BOOTS,
        "Jump up a tower in 4 minutes. You can double jump in there, and falling only costs you time.");

    public enum Place {
        UNDERGROUND("Underground"), SKY("In the sky");

        private final String title;

        Place(String title) {
            this.title = title;
        }

        public String title() {
            return title;
        }
    }

    private final String title;
    private final Place place;
    private final Look look;
    private final Relic prize;
    private final String goal;

    /** For one in the sky. */
    Trial(String title, Relic prize, String goal) {
        this(title, Place.SKY, null, prize, goal);
    }

    /** For one underground. */
    Trial(String title, Look look, Relic prize, String goal) {
        this(title, Place.UNDERGROUND, look, prize, goal);
    }

    Trial(String title, Place place, Look look, Relic prize, String goal) {
        this.title = title;
        this.place = place;
        this.look = look;
        this.prize = prize;
        this.goal = goal;
    }

    public String title() {
        return title;
    }

    public Place place() {
        return place;
    }

    /** What the room is made of. */
    Look look() {
        return look;
    }

    /** What else is in the room, by how far it is from the middle of the floor. */
    Map<BlockVector, Material> extras() {
        return Map.of();
    }

    public Relic prize() {
        return prize;
    }

    public String goal() {
        return goal;
    }
}
