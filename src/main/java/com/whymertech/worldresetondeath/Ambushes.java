package com.whymertech.worldresetondeath;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.roles.UndeadRole;

/**
 * Sends a few mobs after each player every so often. Normal spawning hardly ever reaches players who are
 * out at sea or in a mine shaft, because there's nowhere near them for mobs to spawn.
 */
public class Ambushes {

    private static final int MIN_SECONDS = 180;
    private static final int MAX_SECONDS = 360;
    private static final int RETRY_SECONDS = 30;
    private static final int RELENTLESS_SECONDS = 30; // For Augment.RELENTLESS

    private static final int SMALLEST = 2;
    private static final int LEVELS_PER_EXTRA_MOB = 2;

    private static final int RADIUS = 16;
    private static final int HEIGHT = 6;
    /** Far enough to see them coming. In a short tunnel they can be closer, but never right next to the player. */
    private static final int PREFERRED_DISTANCE = 8;
    private static final int MIN_DISTANCE = 4;

    /** No skeletons, because in a tunnel they shoot the other mobs in the back and start a fight. */
    private static final List<EntityType> CAVE_MOBS = List.of(EntityType.ZOMBIE, EntityType.CAVE_SPIDER, EntityType.CREEPER);
    private static final List<EntityType> NIGHT_MOBS = List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER, EntityType.CREEPER);
    private static final List<EntityType> DAY_MOBS = List.of(EntityType.HUSK, EntityType.SPIDER, EntityType.CREEPER); // They don't burn

    private static final List<EntityType> SWIMMER_MOBS = List.of(EntityType.DROWNED, EntityType.DROWNED, EntityType.GUARDIAN);
    private static final List<EntityType> BOAT_MOBS = List.of(EntityType.GUARDIAN);

    private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN);

    private final GameManager gameManager;
    private final DifficultyScaler scaler;
    private final Augments augments;
    private final Map<UUID, Integer> secondsLeft = new HashMap<>();
    private int gameNumber = -1;
    private int relentlessSeconds = 0;

    public Ambushes(GameManager gameManager, DifficultyScaler scaler, Augments augments) {
        this.gameManager = gameManager;
        this.scaler = scaler;
        this.augments = augments;
    }

    public void start(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
    }

    public void everySecond() {
        if (!gameManager.isWorldReady()) return;
        relentlessSeconds = augments.has(Augment.RELENTLESS) ? relentlessSeconds + 1 : 0;
        boolean relentless = relentlessSeconds > 0 && relentlessSeconds % RELENTLESS_SECONDS == 0;
        if (gameNumber != gameManager.getGameNumber()) {
            gameNumber = gameManager.getGameNumber();
            secondsLeft.clear();
        }

        // Only the overworld. The Nether and The End are dangerous enough already
        for (Player player : Bukkit.getWorld(GameManager.WORLD_NAME).getPlayers()) {
            if (player.getGameMode() != GameMode.SURVIVAL || player.isDead()) continue;
            if (gameManager.isFighting(player)) continue;
            if (gameManager.getRole(player) instanceof UndeadRole) continue; // Mobs leave them alone

            if (relentless) sendMobs(player, 1);
            if (!gameManager.isScalingEnabled() || gameManager.isActive(Handicap.CALM)) continue;

            int left = secondsLeft.computeIfAbsent(player.getUniqueId(), uuid -> nextDelay()) - 1;
            if (left <= 0) {
                left = ambush(player) ? nextDelay() : RETRY_SECONDS;
            }
            secondsLeft.put(player.getUniqueId(), left);
        }
    }

    private static int nextDelay() {
        return ThreadLocalRandom.current().nextInt(MIN_SECONDS, MAX_SECONDS + 1);
    }

    /** Returns false if there's nowhere to spawn the mobs. */
    public boolean ambush(Player player) {
        if (!sendMobs(player, SMALLEST + scaler.getLevel() / LEVELS_PER_EXTRA_MOB)) return false;
        player.playSound(player.getLocation(), Sound.AMBIENT_CAVE, 1.0f, 1.0f);
        return true;
    }

    /** A place on land from which a mob can reach this player, or null if there isn't one. */
    static Location findSpotNear(Player player) {
        List<Block> spots = findSpots(player.getLocation().getBlock(), Ambushes::isOpen, block -> block.getRelative(BlockFace.DOWN).isSolid());
        return spots.isEmpty() ? null : pick(spots).getLocation().add(0.5, 0, 0.5);
    }

    /**
     * Spawns mobs that can get to this player and sends them after them.
     *
     * @return false if there's nowhere to spawn them, for example because the player has walled themselves in
     */
    private boolean sendMobs(Player player, int size) {
        World world = player.getWorld();
        Block feet = player.getLocation().getBlock();

        boolean boating = player.getVehicle() != null && player.getVehicle().isInWater();
        boolean swimming = !boating && (player.isInWater() || isWater(feet));
        List<Block> spots = boating || swimming ? List.of() : findSpots(feet, Ambushes::isOpen, block -> block.getRelative(BlockFace.DOWN).isSolid());
        List<EntityType> types;

        if (!spots.isEmpty()) {
            List<EntityType> onlyKinds = augments.onlyKinds();
            types = !onlyKinds.isEmpty() ? onlyKinds : feet.getLightFromSky() == 0 ? CAVE_MOBS : world.isDayTime() ? DAY_MOBS : NIGHT_MOBS;
        } else {
            // Swimming, in a boat, or on something small that's surrounded by water
            Block water = findWater(feet);
            if (water == null) return false;
            spots = findSpots(water, Ambushes::isWater, block -> isWater(block.getRelative(BlockFace.UP)));

            // Drowned only swim up to players who are in the water. Guardians also reach boats, but they hit harder
            types = swimming ? SWIMMER_MOBS : BOAT_MOBS;
            if (!swimming) size = (size + 1) / 2;
        }
        if (spots.isEmpty()) return false;

        for (int i = 0; i < size; i++) {
            Location location = pick(spots).getLocation().add(0.5, 0, 0.5);
            if (world.spawnEntity(location, pick(types)) instanceof Mob mob) {
                mob.setTarget(player);
            }
        }
        return true;
    }

    private static <T> T pick(List<T> list) {
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }

    private static boolean isOpen(Block block) {
        return block.isPassable() && !block.isLiquid();
    }

    private static boolean isWater(Block block) {
        return block.getType() == Material.WATER;
    }

    private static Block findWater(Block feet) {
        for (int y = 1; y >= -4; y--) {
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    Block block = feet.getRelative(x, y, z);
                    if (isWater(block)) return block;
                }
            }
        }
        return null;
    }

    /**
     * Spreads out from the start through blocks a mob can move through, so that there's always a way from
     * these spots to the player.
     */
    private static List<Block> findSpots(Block start, Predicate<Block> canPass, Predicate<Block> canSpawn) {
        World world = start.getWorld();
        Set<Block> seen = new HashSet<>(Collections.singleton(start));
        Queue<Block> queue = new ArrayDeque<>(seen);
        List<Block> near = new ArrayList<>();
        List<Block> far = new ArrayList<>();

        while (!queue.isEmpty()) {
            Block block = queue.remove();
            int x = block.getX() - start.getX();
            int z = block.getZ() - start.getZ();

            double distance = Math.hypot(x, z);
            if (distance >= MIN_DISTANCE && canPass.test(block.getRelative(BlockFace.UP)) && canSpawn.test(block)) {
                (distance >= PREFERRED_DISTANCE ? far : near).add(block);
            }

            for (BlockFace side : SIDES) {
                Block next = block.getRelative(side);
                if (Math.hypot(next.getX() - start.getX(), next.getZ() - start.getZ()) > RADIUS
                    || Math.abs(next.getY() - start.getY()) > HEIGHT) continue;
                if (!world.isChunkLoaded(next.getX() >> 4, next.getZ() >> 4)) continue;
                if (seen.add(next) && canPass.test(next)) {
                    queue.add(next);
                }
            }
        }
        return far.isEmpty() ? near : far;
    }
}
