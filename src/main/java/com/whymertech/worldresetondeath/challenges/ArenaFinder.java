package com.whymertech.worldresetondeath.challenges;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;
import org.bukkit.generator.structure.GeneratedStructure;
import org.bukkit.loot.Lootable;
import org.bukkit.util.BoundingBox;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/**
 * Looks for a place to put an arena: fairly flat ground with a way in, well away from anything players have built, from
 * spawn, and from villages and the like. It loads the world in the background, one place at a time.
 */
class ArenaFinder {

    record Site(Block center, BlockFace door) {}

    private static final int TRIES = 48;
    private static final int TRIES_PER_DISTANCE = 16;
    private static final int NEAREST = 100;
    private static final int DISTANCE_STEP = 100;
    private static final double DISTANCE_TO_SPAWN = 64;
    private static final int MARGIN_CHUNKS = 2;
    private static final int STRUCTURE_MARGIN = 16;
    private static final double PLAYER_MARGIN = 24;

    private static final int FLAT = 4;
    private static final int FAIRLY_FLAT = 8;
    private static final int TALLEST_TREE = 40;

    private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST);

    private final GameManager gameManager;
    private final WorldKeeper worlds;
    private final Predicate<Location> isNearArena;

    ArenaFinder(GameManager gameManager, WorldKeeper worlds, Predicate<Location> isNearArena) {
        this.gameManager = gameManager;
        this.worlds = worlds;
        this.isNearArena = isNearArena;
    }

    /** Calls the action on the main thread, with null if there's no good place. */
    void find(Location near, Consumer<Site> action) {
        tryNext(near.clone(), 0, gameManager.getGameNumber(), action);
    }

    private void tryNext(Location near, int tries, int gameNumber, Consumer<Site> action) {
        for (int i = tries; i < TRIES; i++) {
            if (!gameManager.isWorldReady() || gameManager.getGameNumber() != gameNumber) break;
            double distance = NEAREST + DISTANCE_STEP * (i / TRIES_PER_DISTANCE + ThreadLocalRandom.current().nextDouble());
            double angle = ThreadLocalRandom.current().nextDouble(2 * Math.PI);
            Location spot = near.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance).toBlockLocation();
            if (!isWorthLooking(spot)) continue;

            int next = i + 1;
            loadChunks(spot, 0, true).thenCompose(chunks -> {
                Site site = gameManager.isWorldReady() && gameManager.getGameNumber() == gameNumber ? checkGround(spot, next > TRIES_PER_DISTANCE ? FAIRLY_FLAT : FLAT) : null;
                if (site == null) return CompletableFuture.completedFuture(null);
                return loadChunks(spot, MARGIN_CHUNKS, false).thenApply(around -> isFree(site, around) ? site : null);
            }).whenComplete((site, error) -> {
                if (error != null) Bukkit.getLogger().log(java.util.logging.Level.WARNING, "Couldn't check a place for an arena", error);
                // Starts from scratch on the next tick, so that this doesn't pile up
                Bukkit.getScheduler().runTask(com.whymertech.worldresetondeath.Plugin.getPlugin(com.whymertech.worldresetondeath.Plugin.class), () -> {
                    boolean stillGoing = gameManager.isWorldReady() && gameManager.getGameNumber() == gameNumber;
                    if (site != null && stillGoing) action.accept(site);
                    else tryNext(near, next, gameNumber, action);
                });
            });
            return;
        }
        action.accept(null);
    }

    private static int firstChunk(int center, int margin) {
        return ((center - ArenaBlueprint.RADIUS) >> 4) - margin;
    }

    private static int lastChunk(int center, int margin) {
        return ((center + ArenaBlueprint.RADIUS) >> 4) + margin;
    }

    /** Everything that can be checked without loading that part of the world. */
    private boolean isWorthLooking(Location spot) {
        World world = spot.getWorld();
        Location spawn = world.getSpawnLocation();
        if (Math.hypot(spot.getX() - spawn.getX(), spot.getZ() - spawn.getZ()) < DISTANCE_TO_SPAWN || isNearArena.test(spot)) return false;

        for (int x = firstChunk(spot.getBlockX(), MARGIN_CHUNKS); x <= lastChunk(spot.getBlockX(), MARGIN_CHUNKS); x++) {
            for (int z = firstChunk(spot.getBlockZ(), MARGIN_CHUNKS); z <= lastChunk(spot.getBlockZ(), MARGIN_CHUNKS); z++) {
                if (worlds.isBuiltUp(x, z)) return false;
            }
        }
        String biome = world.vanillaBiomeProvider().getBiome(world, spot.getBlockX(), world.getSeaLevel(), spot.getBlockZ()).getKey().getKey();
        return !biome.contains("ocean") && !biome.contains("river");
    }

    /** Without generating them, chunks that nobody has been to are left out. */
    private static CompletableFuture<List<Chunk>> loadChunks(Location spot, int margin, boolean generate) {
        List<CompletableFuture<Chunk>> chunks = new ArrayList<>();
        for (int x = firstChunk(spot.getBlockX(), margin); x <= lastChunk(spot.getBlockX(), margin); x++) {
            for (int z = firstChunk(spot.getBlockZ(), margin); z <= lastChunk(spot.getBlockZ(), margin); z++) {
                chunks.add(spot.getWorld().getChunkAtAsync(x, z, generate));
            }
        }
        return CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new))
            .thenApply(done -> chunks.stream().map(CompletableFuture::join).filter(chunk -> chunk != null).toList());
    }

    /** The highest block that isn't part of a tree, or null if that's water, ice or lava. */
    private static Block ground(World world, int x, int z) {
        Block block = world.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        for (int i = 0; i < TALLEST_TREE && (Tag.LOGS.isTagged(block.getType()) || block.getType() == Material.SNOW || !block.isSolid() && !block.isLiquid()); i++) {
            block = block.getRelative(BlockFace.DOWN);
        }
        boolean frozenWater = block.getType() == Material.ICE;
        return block.isSolid() && !frozenWater && !Tag.LOGS.isTagged(block.getType()) ? block : null;
    }

    private static Site checkGround(Location spot, int tolerance) {
        World world = spot.getWorld();
        List<Integer> heights = new ArrayList<>();
        for (int x = -12; x <= 12; x += 3) {
            for (int z = -12; z <= 12; z += 3) {
                int blockX = spot.getBlockX() + Math.clamp(x, -ArenaBlueprint.RADIUS, ArenaBlueprint.RADIUS);
                int blockZ = spot.getBlockZ() + Math.clamp(z, -ArenaBlueprint.RADIUS, ArenaBlueprint.RADIUS);
                Block ground = ground(world, blockX, blockZ);
                if (ground == null) return null;
                heights.add(ground.getY());
            }
        }
        int[] sorted = heights.stream().mapToInt(Integer::intValue).sorted().toArray();
        if (sorted[sorted.length * 9 / 10] - sorted[sorted.length / 10] > tolerance) return null;

        Block center = world.getBlockAt(spot.getBlockX(), sorted[sorted.length / 2], spot.getBlockZ());
        if (center.getY() + ArenaBlueprint.TOP >= world.getMaxHeight() || center.getY() + ArenaBlueprint.BOTTOM < world.getMinHeight()) return null;
        return SIDES.stream().filter(side -> canWalkIn(center, side)).findFirst().map(side -> new Site(center, side)).orElse(null);
    }

    /** Whether the ground in front of this side is level with the floor. */
    private static boolean canWalkIn(Block center, BlockFace side) {
        for (int out = ArenaBlueprint.RADIUS + 1; out <= ArenaBlueprint.RADIUS + 3; out++) {
            int x = center.getX() + side.getModX() * out;
            int z = center.getZ() + side.getModZ() * out;
            if (!center.getWorld().isChunkLoaded(x >> 4, z >> 4)) return false;
            Block ground = ground(center.getWorld(), x, z);
            if (ground == null || Math.abs(ground.getY() - center.getY()) > 1) return false;
            if (!ground.getRelative(0, 1, 0).isPassable() || !ground.getRelative(0, 2, 0).isPassable()) return false;
        }
        return true;
    }

    private boolean isFree(Site site, List<Chunk> around) {
        if (around.stream().anyMatch(ArenaFinder::hasHomeIn)) return false; // From before this was recorded

        Block center = site.center();
        for (Player player : center.getWorld().getPlayers()) {
            Location location = player.getLocation();
            if (Math.max(Math.abs(location.getX() - center.getX()), Math.abs(location.getZ() - center.getZ())) < ArenaBlueprint.RADIUS + PLAYER_MARGIN) return false;
        }
        BoundingBox box = new BoundingBox(center.getX(), center.getY() + ArenaBlueprint.BOTTOM, center.getZ(), center.getX() + 1, center.getY() + ArenaBlueprint.TOP, center.getZ() + 1)
            .expand(ArenaBlueprint.RADIUS + STRUCTURE_MARGIN, 0, ArenaBlueprint.RADIUS + STRUCTURE_MARGIN);
        for (Chunk chunk : around) {
            for (GeneratedStructure structure : center.getWorld().getStructures(chunk.getX(), chunk.getZ())) {
                if (structure.getBoundingBox().overlaps(box)) return false;
            }
        }
        return true;
    }

    /** Chests that nobody has opened yet still have a loot table, so they're not a player's. */
    private static boolean hasHomeIn(Chunk chunk) {
        for (BlockState state : chunk.getTileEntities(false)) {
            Material type = state.getType();
            boolean usedByPlayers = state instanceof org.bukkit.block.Container || type == Material.ENDER_CHEST || type == Material.ENCHANTING_TABLE || Tag.BEDS.isTagged(type);
            if (usedByPlayers && state instanceof TileState && !(state instanceof Lootable lootable && lootable.hasLootTable())) return true;
        }
        return false;
    }

    /** Where players are put outside an arena: on the ground in front of its door, facing it. */
    static Location exit(ArenaBlueprint blueprint) {
        BlockFace door = blueprint.door();
        int out = ArenaBlueprint.RADIUS + 3;
        Block center = blueprint.center();
        Block ground = ground(center.getWorld(), center.getX() + door.getModX() * out, center.getZ() + door.getModZ() * out);
        // Someone may have dug it away in the meantime
        int y = ground != null && Math.abs(ground.getY() - center.getY()) <= 3 ? ground.getY() : center.getY();
        Location exit = new Location(center.getWorld(), center.getX() + door.getModX() * out + 0.5, y + 1, center.getZ() + door.getModZ() * out + 0.5);
        return exit.setDirection(door.getOppositeFace().getDirection());
    }
}
