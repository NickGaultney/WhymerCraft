package com.whymertech.worldresetondeath.trials;

import java.util.Map;

import org.bukkit.Material;
import org.bukkit.util.BlockVector;

import com.whymertech.worldresetondeath.challenges.ArenaTheme.Decoration;
import com.whymertech.worldresetondeath.challenges.ArenaTheme.Look;

/** Challenges near spawn. Each one has its own relic. */
public enum Trial {
    HEADHUNTERS("The Headhunters", Place.UNDERGROUND, new Look(Material.DEEPSLATE_TILES, Material.DEEPSLATE_BRICKS, Material.RED_NETHER_BRICKS, Material.OCHRE_FROGLIGHT, Decoration.NONE), Map.of(), Relic.GIANT_SLAYER,
        "Beat 5 mini-bosses. A new one walks in every minute, whether the last one is dead or not."),
    SHOOTING_GALLERY("The Shooting Gallery", Place.UNDERGROUND, new Look(Material.POLISHED_ANDESITE, Material.STONE_BRICKS, Material.DARK_OAK_WOOD, Material.OCHRE_FROGLIGHT, Decoration.NONE), GalleryGame.ledges(), Relic.ENDLESS_BOW,
        "Archers shoot from ledges that you can't reach. Dodge, and shoot down 4 waves of them. You can borrow the bow."),
    CHAINED("Chained", Place.UNDERGROUND, new Look(Material.POLISHED_TUFF, Material.TUFF_BRICKS, Material.RED_TERRACOTTA, Material.SHROOMLIGHT, Decoration.NONE), Map.of(), Relic.BLOOD_BOND,
        "Beat 4 waves while all of you share one health bar. Alone, you share it with an iron golem."),
    HOLD_THE_BELL("Hold the Bell", Place.SURFACE, new Look(Material.OAK_PLANKS, Material.SPRUCE_PLANKS, Material.STRIPPED_OAK_WOOD, Material.SHROOMLIGHT, Decoration.NONE), BellGame.bell(), Relic.RAID_HORN,
        "5 waves of illagers attack 3 villagers. At least one of them has to survive."),
    CLIMB("The Climb", Relic.WIND_BOOTS,
        "Jump up a tower in 4 minutes. You can double jump in there, and falling only costs you time."),
    PHASE_RUN("Phase Run", Relic.BLINK_STONE,
        "Cross gaps that are too wide to jump, and walls that open for only a moment. You can borrow the Blink Stone."),
    STEPPING_STONES("Stepping Stones", Relic.ENDLESS_PEARL,
        "Throw pearls to get to 8 stones, one after another. They get smaller, and they crumble. You can borrow the pearl."),
    RING_RACE("Ring Race", Relic.ELYTRA,
        "Glide through 20 rings in 3 minutes. You can borrow an elytra and a few rockets."),
    HEIST("The Heist", Place.UNDERGROUND, new Look(Material.POLISHED_BLACKSTONE, Material.DEEPSLATE_TILES, Material.GILDED_BLACKSTONE, Material.OCHRE_FROGLIGHT, Decoration.NONE), Map.of(), Relic.BACKPACK,
        "Get 30 pieces of treasure out of the room in 3 minutes. Every piece slows you down, and golems patrol."),
    RUSH_HOUR("Rush Hour", Place.SURFACE, new Look(Material.SMOOTH_QUARTZ, Material.WHITE_TERRACOTTA, Material.ORANGE_TERRACOTTA, Material.PEARLESCENT_FROGLIGHT, Decoration.NONE), KitchenGame.kitchen(), Relic.ENDLESS_LUNCHBOX,
        "Cook for 12 hungry customers in 6 minutes, before too many of them leave angry. More players get more customers."),
    TREASURE_HUNT("Treasure Hunt", Place.CAMP, null, Map.of(), Relic.SEEKERS_COMPASS,
        "Follow clues to 4 guarded chests, all within 300 blocks, in 8 minutes.");

    public enum Place {
        UNDERGROUND("Underground"), SURFACE("On the surface"), SKY("In the sky"),
        /** Only where it starts. The rest is spread out. */
        CAMP("All around");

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
    private final Map<BlockVector, Material> extras;
    private final Relic prize;
    private final String goal;

    /** For one in the sky. */
    Trial(String title, Relic prize, String goal) {
        this(title, Place.SKY, null, Map.of(), prize, goal);
    }

    Trial(String title, Place place, Look look, Map<BlockVector, Material> extras, Relic prize, String goal) {
        this.title = title;
        this.place = place;
        this.look = look;
        this.extras = extras;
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
        return extras;
    }

    public Relic prize() {
        return prize;
    }

    public String goal() {
        return goal;
    }
}
