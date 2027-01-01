package com.whymertech.worldresetondeath.challenges;

import java.util.List;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;

/**
 * What the arena for each {@link Feat} looks like and who you fight there. The monsters are listed from easy to hard,
 * and the harder ones only show up in later waves. This is all that decides how hard a fight is, apart from how many
 * players take part.
 */
public enum ArenaTheme {

    ROGUE(5, List.of(EntityType.CAVE_SPIDER, EntityType.STRAY, EntityType.VINDICATOR),
        new Boss("The Nightblade", EntityType.WITHER_SKELETON, 110, 6, 0.32, 1.2, BossAbility.VANISH, BossAbility.VOLLEY),
        new Look(Material.DEEPSLATE_TILES, Material.POLISHED_BLACKSTONE_BRICKS, Material.GILDED_BLACKSTONE, Material.OCHRE_FROGLIGHT, Decoration.NONE)),
    DROWNED(5, List.of(EntityType.DROWNED, EntityType.SLIME, EntityType.DROWNED),
        new Boss("The Drowned King", EntityType.DROWNED, 130, 6, 0.27, 1.6, BossAbility.PULL, BossAbility.SUMMON),
        new Look(Material.PRISMARINE_BRICKS, Material.DARK_PRISMARINE, Material.PRISMARINE, Material.SEA_LANTERN, Decoration.NONE)),
    BLACKSMITH(7, List.of(EntityType.MAGMA_CUBE, EntityType.HUSK, EntityType.BLAZE),
        new Boss("The Forgemaster", EntityType.PIGLIN_BRUTE, 160, 7, 0.28, 1.5, BossAbility.ERUPT, BossAbility.SLAM),
        new Look(Material.POLISHED_BASALT, Material.NETHER_BRICKS, Material.IRON_BLOCK, Material.SHROOMLIGHT, Decoration.NONE)),
    ENCHANTER(7, List.of(EntityType.SKELETON, EntityType.WITCH, EntityType.VINDICATOR),
        new Boss("The Archmage", EntityType.EVOKER, 120, 6, 0.5, 1.3, BossAbility.VANISH, BossAbility.ERUPT),
        new Look(Material.DARK_OAK_PLANKS, Material.BOOKSHELF, Material.LAPIS_BLOCK, Material.PEARLESCENT_FROGLIGHT, Decoration.NONE)),
    THE_HAT(10, List.of(EntityType.HUSK, EntityType.STRAY, EntityType.BREEZE),
        new Boss("The Gale", EntityType.BREEZE, 180, 6, 0.63, 1.7, BossAbility.LAUNCH, BossAbility.SUMMON),
        new Look(Material.SMOOTH_QUARTZ, Material.QUARTZ_BRICKS, Material.LIGHT_BLUE_CONCRETE, Material.SEA_LANTERN, Decoration.PLATFORMS)),
    UNDEAD(5, List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.WITHER_SKELETON),
        new Boss("The Gravelord", EntityType.WITHER_SKELETON, 130, 6, 0.27, 1.5, BossAbility.SUMMON, BossAbility.DRAIN),
        new Look(Material.SOUL_SOIL, Material.MOSSY_COBBLESTONE, Material.BONE_BLOCK, Material.VERDANT_FROGLIGHT, Decoration.NONE)),
    BARBARIAN(5, List.of(EntityType.ZOMBIE, EntityType.HUSK, EntityType.VINDICATOR),
        new Boss("The Warlord", EntityType.PIGLIN_BRUTE, 140, 7, 0.3, 1.6, BossAbility.CHARGE, BossAbility.SLAM),
        new Look(Material.PACKED_MUD, Material.STRIPPED_SPRUCE_WOOD, Material.RED_TERRACOTTA, Material.SHROOMLIGHT, Decoration.NONE)),
    MAD_SCIENTIST(5, List.of(EntityType.SLIME, EntityType.CAVE_SPIDER, EntityType.WITCH),
        new Boss("Doctor Plague", EntityType.WITCH, 120, 5, 0.28, 1.5, BossAbility.POTIONS, BossAbility.VANISH),
        new Look(Material.WAXED_OXIDIZED_CUT_COPPER, Material.WHITE_CONCRETE, Material.LIME_CONCRETE, Material.VERDANT_FROGLIGHT, Decoration.NONE)),
    BLOOD_MEDIC(5, List.of(EntityType.ZOMBIE, EntityType.BOGGED, EntityType.WITCH),
        new Boss("The Bloodletter", EntityType.HUSK, 120, 6, 0.28, 1.5, BossAbility.DRAIN, BossAbility.POTIONS),
        new Look(Material.RED_NETHER_BRICKS, Material.SMOOTH_QUARTZ, Material.RED_CONCRETE, Material.PEARLESCENT_FROGLIGHT, Decoration.NONE)),
    SCOUT(5, List.of(EntityType.SPIDER, EntityType.STRAY, EntityType.CAVE_SPIDER),
        new Boss("Fleetfoot", EntityType.HUSK, 110, 5, 0.36, 1.2, BossAbility.LEAP, BossAbility.CHARGE),
        new Look(Material.SMOOTH_SANDSTONE, Material.CUT_SANDSTONE, Material.LIGHT_BLUE_TERRACOTTA, Material.OCHRE_FROGLIGHT, Decoration.PLATFORMS)),
    TRAIL_BLAZER(5, List.of(EntityType.SPIDER, EntityType.BOGGED, EntityType.CREEPER),
        new Boss("The Overgrowth", EntityType.BOGGED, 120, 6, 0.27, 1.8, BossAbility.WEBS, BossAbility.VOLLEY),
        new Look(Material.MOSS_BLOCK, Material.MOSSY_STONE_BRICKS, Material.STRIPPED_JUNGLE_WOOD, Material.VERDANT_FROGLIGHT, Decoration.NONE)),
    TRAPPER(5, List.of(EntityType.SPIDER, EntityType.SILVERFISH, EntityType.CAVE_SPIDER),
        new Boss("The Broodmother", EntityType.SPIDER, 140, 6, 0.32, 2, BossAbility.WEBS, BossAbility.SUMMON),
        new Look(Material.COBBLED_DEEPSLATE, Material.DEEPSLATE_BRICKS, Material.BLACK_TERRACOTTA, Material.OCHRE_FROGLIGHT, Decoration.COBWEBS)),
    GLUTTON(5, List.of(EntityType.SLIME, EntityType.ZOMBIE, EntityType.MAGMA_CUBE),
        new Boss("The Devourer", EntityType.RAVAGER, 150, 8, 0.3, 1.2, BossAbility.PULL, BossAbility.SLAM),
        new Look(Material.BROWN_TERRACOTTA, Material.PINK_TERRACOTTA, Material.WHITE_TERRACOTTA, Material.SHROOMLIGHT, Decoration.NONE)),
    /** Has some rules of its own, see {@link Siege}. */
    BUILDER(5, List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER, EntityType.CREEPER, EntityType.VINDICATOR),
        new Boss("The Wrecker", EntityType.HOGLIN, 150, 6, 0.3, 1.6, BossAbility.SMASH, BossAbility.SUMMON),
        new Look(Material.SMOOTH_STONE, Material.BRICKS, Material.YELLOW_TERRACOTTA, Material.OCHRE_FROGLIGHT, Decoration.NONE));

    /** Minecraft makes monsters hit 50% harder on Hard, on top of this damage. */
    public record Boss(String name, EntityType type, double health, double damage, double speed, double size, BossAbility first, BossAbility second) {}

    public record Look(Material floor, Material walls, Material accent, Material light, Decoration decoration) {}

    public enum Decoration { NONE, PLATFORMS, COBWEBS }

    private static final int FEWEST_MONSTERS = 3;
    private static final int MOST_MONSTERS = 8;
    private static final double MORE_PER_PLAYER = 0.5;

    private final int waves;
    private final List<EntityType> monsters;
    private final Boss boss;
    private final Look look;

    ArenaTheme(int waves, List<EntityType> monsters, Boss boss, Look look) {
        this.waves = waves;
        this.monsters = monsters;
        this.boss = boss;
        this.look = look;
    }

    public static ArenaTheme of(Feat feat) {
        return valueOf(feat.name());
    }

    public int waves() {
        return waves;
    }

    /** The kinds of monsters that can be in a wave. The first wave is number 1. */
    public List<EntityType> monstersIn(int wave) {
        return monsters.subList(0, Math.clamp((int) Math.ceil((double) monsters.size() * wave / waves), 1, monsters.size()));
    }

    public static int countIn(int wave, int players) {
        return (int) Math.round(Math.min(MOST_MONSTERS, FEWEST_MONSTERS + wave - 1) * playerFactor(players));
    }

    public double bossHealth(int players) {
        return boss.health() * playerFactor(players);
    }

    private static double playerFactor(int players) {
        return 1 + MORE_PER_PLAYER * (players - 1);
    }

    public Boss boss() {
        return boss;
    }

    public Look look() {
        return look;
    }
}
