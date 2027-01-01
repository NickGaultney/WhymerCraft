package com.whymertech.worldresetondeath.challenges;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.logging.Level;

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
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/** Looks for a place where something fits. It loads the world in the background, one place at a time. */
public abstract class SiteFinder<S> {

    private static final int MARGIN_CHUNKS = 2;
    private static final int STRUCTURE_MARGIN = 16;
    private static final double PLAYER_MARGIN = 24;
    private static final int TALLEST_TREE = 40;

    protected final GameManager gameManager;
    protected final WorldKeeper worlds;
    private final int mostTries;
    private final int radius;

    /** @param radius how far it reaches from the spot, to all sides */
    protected SiteFinder(GameManager gameManager, WorldKeeper worlds, int mostTries, int radius) {
        this.gameManager = gameManager;
        this.worlds = worlds;
        this.mostTries = mostTries;
        this.radius = radius;
    }

    /** How far away to look, the first time being number 0. */
    protected abstract double distance(int tries);

    /** Everything that can be checked without loading that part of the world. */
    protected abstract boolean isWorthLooking(Location spot);

    /** Called when the spot itself is loaded. Returns null if it isn't any good. */
    protected abstract S check(Location spot, int tries);

    /** @param around every chunk nearby that somebody has been to */
    protected abstract boolean isFree(S site, List<Chunk> around);

    /** Calls the action on the main thread, with null if there's no good place. */
    public void find(Location near, Consumer<S> action) {
        tryNext(near.clone(), 0, gameManager.getGameNumber(), action);
    }

    private void tryNext(Location near, int tries, int gameNumber, Consumer<S> action) {
        for (int i = tries; i < mostTries; i++) {
            if (!gameManager.isWorldReady() || gameManager.getGameNumber() != gameNumber) break;
            double distance = distance(i);
            double angle = ThreadLocalRandom.current().nextDouble(2 * Math.PI);
            Location spot = near.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance).toBlockLocation();
            if (!isWorthLooking(spot)) continue;

            int current = i;
            loadChunks(spot, 0, true).thenCompose(chunks -> {
                S site = gameManager.isWorldReady() && gameManager.getGameNumber() == gameNumber ? check(spot, current) : null;
                if (site == null) return CompletableFuture.<S>completedFuture(null);
                return loadChunks(spot, MARGIN_CHUNKS, false).thenApply(around -> isFree(site, around) ? site : null);
            }).whenComplete((site, error) -> {
                if (error != null) Bukkit.getLogger().log(Level.WARNING, "Couldn't check a place", error);
                // Starts from scratch on the next tick, so that this doesn't pile up
                Bukkit.getScheduler().runTask(Plugin.getPlugin(Plugin.class), () -> {
                    boolean stillGoing = gameManager.isWorldReady() && gameManager.getGameNumber() == gameNumber;
                    if (site != null && stillGoing) action.accept(site);
                    else tryNext(near, current + 1, gameNumber, action);
                });
            });
            return;
        }
        action.accept(null);
    }

    private int firstChunk(int center, int margin) {
        return ((center - radius) >> 4) - margin;
    }

    private int lastChunk(int center, int margin) {
        return ((center + radius) >> 4) + margin;
    }

    /** Without generating them, chunks that nobody has been to are left out. */
    private CompletableFuture<List<Chunk>> loadChunks(Location spot, int margin, boolean generate) {
        List<CompletableFuture<Chunk>> chunks = new ArrayList<>();
        for (int x = firstChunk(spot.getBlockX(), margin); x <= lastChunk(spot.getBlockX(), margin); x++) {
            for (int z = firstChunk(spot.getBlockZ(), margin); z <= lastChunk(spot.getBlockZ(), margin); z++) {
                chunks.add(spot.getWorld().getChunkAtAsync(x, z, generate));
            }
        }
        return CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new))
            .thenApply(done -> chunks.stream().map(CompletableFuture::join).filter(chunk -> chunk != null).toList());
    }

    // ---------------------------------------------------------------- Things to check

    /** Whether players have built something near this spot. */
    protected boolean isBuiltUp(Location spot) {
        for (int x = firstChunk(spot.getBlockX(), MARGIN_CHUNKS); x <= lastChunk(spot.getBlockX(), MARGIN_CHUNKS); x++) {
            for (int z = firstChunk(spot.getBlockZ(), MARGIN_CHUNKS); z <= lastChunk(spot.getBlockZ(), MARGIN_CHUNKS); z++) {
                if (worlds.isBuiltUp(x, z)) return true;
            }
        }
        return false;
    }

    protected static boolean isWater(Location spot) {
        World world = spot.getWorld();
        String biome = world.vanillaBiomeProvider().getBiome(world, spot.getBlockX(), world.getSeaLevel(), spot.getBlockZ()).getKey().getKey();
        return biome.contains("ocean") || biome.contains("river");
    }

    /** The highest block that isn't part of a tree, or null if that's water, ice or lava. */
    public static Block ground(World world, int x, int z) {
        Block block = world.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        for (int i = 0; i < TALLEST_TREE && (Tag.LOGS.isTagged(block.getType()) || block.getType() == Material.SNOW || !block.isSolid() && !block.isLiquid()); i++) {
            block = block.getRelative(BlockFace.DOWN);
        }
        boolean frozenWater = block.getType() == Material.ICE;
        return block.isSolid() && !frozenWater && !Tag.LOGS.isTagged(block.getType()) ? block : null;
    }

    /** For homes from before this was recorded. */
    protected static boolean hasHome(List<Chunk> chunks) {
        return chunks.stream().anyMatch(SiteFinder::hasHomeIn);
    }

    /** Whether a village, dungeon and so on is in the way. */
    protected static boolean hasStructure(List<Chunk> chunks, BoundingBox box) {
        BoundingBox wide = box.clone().expand(STRUCTURE_MARGIN, 0, STRUCTURE_MARGIN);
        for (Chunk chunk : chunks) {
            for (GeneratedStructure structure : chunk.getWorld().getStructures(chunk.getX(), chunk.getZ())) {
                if (structure.getBoundingBox().overlaps(wide)) return true;
            }
        }
        return false;
    }

    /** Whether someone is so close that they'd see it appear, or end up in it. */
    protected static boolean hasPlayer(Block center, int radius) {
        for (Player player : center.getWorld().getPlayers()) {
            Location location = player.getLocation();
            if (Math.max(Math.abs(location.getX() - center.getX()), Math.abs(location.getZ() - center.getZ())) < radius + PLAYER_MARGIN) return true;
        }
        return false;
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
}
