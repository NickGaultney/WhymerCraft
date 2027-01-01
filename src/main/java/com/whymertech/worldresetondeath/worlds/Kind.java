package com.whymertech.worldresetondeath.worlds;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;

/** What a block that isn't a natural part of the world says about the place it's in. The order is how they're saved. */
enum Kind {
    /** Beds, doors, chests and so on. */
    HOME,
    /** Anything else that nobody would put down without wanting to build something. */
    BUILDING,
    /** What miners also use to climb or to block off lava. It takes a lot of it to be a building. */
    COMMON,
    /** Only there to see something, so it's gone if the place is filled in. */
    LIGHT,
    /** Grew or formed there. */
    GROWN,
    /** Would win the next run right away, so it doesn't stay. */
    TREASURE;

    boolean isBuilt() {
        return this == HOME || this == BUILDING;
    }

    static Kind of(Block block) {
        Material type = block.getType();
        if (type == Material.DRAGON_EGG || type == Material.HEAVY_CORE) return TREASURE;
        if (Tag.SAPLINGS.isTagged(type)) return GROWN;
        return switch (type) {
            case TORCH, WALL_TORCH, SOUL_TORCH, SOUL_WALL_TORCH, COPPER_TORCH, COPPER_WALL_TORCH, FIRE, SOUL_FIRE, SCAFFOLDING -> LIGHT;
            case DIRT, COARSE_DIRT, GRASS_BLOCK, MUD, CLAY, SAND, RED_SAND, GRAVEL, STONE, COBBLESTONE, DEEPSLATE, COBBLED_DEEPSLATE, ANDESITE, DIORITE, GRANITE,
                 TUFF, CALCITE, DRIPSTONE_BLOCK, NETHERRACK, BASALT, BLACKSTONE, SOUL_SAND, SOUL_SOIL, END_STONE, OBSIDIAN -> COMMON;
            default -> Tag.BEDS.isTagged(type) || Tag.DOORS.isTagged(type) || type == Material.CRAFTING_TABLE || block.getState(false) instanceof TileState ? HOME : BUILDING;
        };
    }
}
