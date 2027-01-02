package com.whymertech.worldresetondeath.trials;

import java.util.Map;

import org.bukkit.Material;
import org.bukkit.util.BlockVector;

import com.whymertech.worldresetondeath.challenges.ArenaTheme.Decoration;
import com.whymertech.worldresetondeath.challenges.ArenaTheme.Look;

/** Challenges near spawn. Each one has its own relic. */
public enum Trial {
    HEADHUNTERS("The Headhunters", Place.UNDERGROUND, new Look(Material.DEEPSLATE_TILES, Material.DEEPSLATE_BRICKS, Material.RED_NETHER_BRICKS, Material.OCHRE_FROGLIGHT, Decoration.NONE), Map.of(), Relic.GIANT_SLAYER,
        "Beat 5 mini-bosses. The next one doesn't wait until the last one is dead.",
        "the best armor and sword you have, food"),
    SHOOTING_GALLERY("The Shooting Gallery", Place.UNDERGROUND, new Look(Material.POLISHED_ANDESITE, Material.STONE_BRICKS, Material.DARK_OAK_WOOD, Material.OCHRE_FROGLIGHT, Decoration.NONE), GalleryGame.ledges(), Relic.ENDLESS_BOW,
        "Archers shoot from ledges that you can't reach. Dodge, and shoot down 4 waves of them. You can borrow the bow.",
        "armor, a shield"),
    CHAINED("Chained", Place.UNDERGROUND, new Look(Material.POLISHED_TUFF, Material.TUFF_BRICKS, Material.RED_TERRACOTTA, Material.SHROOMLIGHT, Decoration.NONE), Map.of(), Relic.BLOOD_BOND,
        "Beat 4 waves while all of you share one health bar. Alone, you share it with an iron golem.",
        "armor for everyone, a sword, food"),
    HOLD_THE_BELL("Hold the Bell", Place.SURFACE, new Look(Material.OAK_PLANKS, Material.SPRUCE_PLANKS, Material.STRIPPED_OAK_WOOD, Material.SHROOMLIGHT, Decoration.NONE), BellGame.bell(), Relic.RAID_HORN,
        "5 waves of illagers attack 3 villagers. At least one of them has to survive.",
        "armor, a sword, a bow"),
    CLIMB("The Climb", Relic.WIND_BOOTS,
        "Jump up a tower of steps that crumble, and win a fight on each of 3 platforms. Skeletons shoot at you on the way. You can double jump in there.",
        "armor, a sword, a bow, a shield"),
    PHASE_RUN("Phase Run", Relic.BLINK_STONE,
        "Cross wide gaps, and walls that open for only a second, while shulkers shoot at you. There's a fight on each of 3 platforms. You can borrow the Blink Stone.",
        "armor, a sword, a shield, milk"),
    STEPPING_STONES("Stepping Stones", Relic.ENDLESS_PEARL,
        "Throw pearls to get across 8 stones, while phantoms dive at you. Small ones crumble, and there's a fight on each of the 3 big ones. You can borrow the pearl.",
        "armor, a sword, a bow"),
    RING_RACE("Ring Race", Relic.ELYTRA,
        "Glide through 20 rings past blazes, and land on 3 platforms with a fight on each. You can borrow an elytra and a few rockets.",
        "armor, a sword, a bow, Fire Resistance"),
    HEIST("The Heist", Place.UNDERGROUND, new Look(Material.POLISHED_BLACKSTONE, Material.DEEPSLATE_TILES, Material.GILDED_BLACKSTONE, Material.OCHRE_FROGLIGHT, Decoration.NONE), Map.of(), Relic.BACKPACK,
        "Get treasure out of a room with golems that nobody can hurt. Every piece slows you down, and an alarm brings in more guards. More players need more treasure.",
        "armor, a sword, Swiftness"),
    RUSH_HOUR("Rush Hour", Place.SURFACE, new Look(Material.SMOOTH_QUARTZ, Material.WHITE_TERRACOTTA, Material.ORANGE_TERRACOTTA, Material.PEARLESCENT_FROGLIGHT, Decoration.NONE), KitchenGame.kitchen(), Relic.ENDLESS_LUNCHBOX,
        "Cook for at least 12 hungry customers. Angry ones attack you, and there are 2 robberies. More players get more customers.",
        "armor, a sword"),
    TREASURE_HUNT("Treasure Hunt", Place.CAMP, null, Map.of(), Relic.SEEKERS_COMPASS,
        "Follow clues to 4 chests, all within 300 blocks. Each one has many guards, and the last one also has a mini-boss.",
        "full iron armor, a sword, a bow, food");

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
    private final String bring;

    /** For one in the sky. */
    Trial(String title, Relic prize, String goal, String bring) {
        this(title, Place.SKY, null, Map.of(), prize, goal, bring);
    }

    Trial(String title, Place place, Look look, Map<BlockVector, Material> extras, Relic prize, String goal, String bring) {
        this.title = title;
        this.place = place;
        this.look = look;
        this.extras = extras;
        this.prize = prize;
        this.goal = goal;
        this.bring = bring;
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

    /** What's good to have for it. */
    public String bring() {
        return bring;
    }
}
