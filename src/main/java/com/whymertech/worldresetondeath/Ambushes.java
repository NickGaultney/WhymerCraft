package com.whymertech.worldresetondeath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Drowned;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Spider;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;

import com.whymertech.worldresetondeath.roles.UndeadRole;

/**
 * Sends a monster or two after each player every so often. Normal spawning hardly ever reaches players who are
 * out at sea or in a mine shaft, because there's nowhere near them for mobs to spawn. On land and in the water
 * they only come from dark places, so light keeps players safe.
 */
public class Ambushes {

    public enum Result {
        SENT,
        /** They could only come from places that are lit, or something is already after the player. */
        PREVENTED,
        /** For example because the player has walled themselves in. */
        NOWHERE
    }

    private static final int MIN_SECONDS = 180;
    private static final int MAX_SECONDS = 360;
    private static final int RETRY_SECONDS = 30;
    private static final int WARNING_SECONDS = 3;
    private static final int RELENTLESS_SECONDS = 30; // For Augment.RELENTLESS

    private static final int FIRST_NIGHTS = 1; // Nobody is ambushed on the first day
    private static final int NIGHTS_UNTIL_TWO = 5;
    private static final int NIGHTS_OF_ONE_AFTER_CALM = 3;

    /** Far enough to see them coming. */
    private static final int MIN_DISTANCE = 8;
    /** The Hunter may come closer in a short tunnel, but never right next to the player. */
    private static final int HUNTER_MIN_DISTANCE = 4;

    private static final int PHANTOM_MIN_DISTANCE = 12;
    private static final int PHANTOM_MAX_DISTANCE = 16;
    private static final int PHANTOM_TRIES = 10;
    private static final double PHANTOM_GAVE_UP = 64;
    private static final int TICKS_BETWEEN_DIVES = 100;

    private static final List<Class<? extends Mob>> KINDS = List.of(Zombie.class, Skeleton.class, Spider.class);
    private static final List<Class<? extends Mob>> NARROW_KINDS = List.of(Zombie.class, Skeleton.class);

    private final GameManager gameManager;
    private final Augments augments;
    private final Map<UUID, Integer> secondsLeft = new HashMap<>();
    private final Map<UUID, Phantom> phantoms = new HashMap<>();
    private int gameNumber = -1;
    private int relentlessSeconds = 0;

    public Ambushes(GameManager gameManager, Augments augments) {
        this.gameManager = gameManager;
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
            phantoms.clear();
        }
        int size = size();

        // Only the overworld. The Nether and The End are dangerous enough already
        for (Player player : Bukkit.getWorld(GameManager.WORLD_NAME).getPlayers()) {
            if (player.getGameMode() != GameMode.SURVIVAL || player.isDead()) continue;
            if (gameManager.isFighting(player)) continue;
            if (gameManager.getRole(player) instanceof UndeadRole) continue; // Mobs leave them alone

            diveAgain(player);
            if (relentless) send(player, 1);
            if (size == 0) continue;

            int left = secondsLeft.computeIfAbsent(player.getUniqueId(), uuid -> nextDelay()) - 1;
            if (left == WARNING_SECONDS) {
                Result result = plan(player).result();
                if (result == Result.SENT) player.playSound(player.getLocation(), Sound.AMBIENT_CAVE, 1.0f, 1.0f);
                else left = delayAfter(result);
            } else if (left <= 0) {
                left = delayAfter(send(player, size)); // They may have moved or placed a torch since the warning
            }
            secondsLeft.put(player.getUniqueId(), left);
        }
    }

    private static int delayAfter(Result result) {
        return result == Result.NOWHERE ? RETRY_SECONDS : nextDelay();
    }

    private static int nextDelay() {
        return ThreadLocalRandom.current().nextInt(MIN_SECONDS, MAX_SECONDS + 1);
    }

    /** How many monsters come at once today, or 0 if none do. */
    public int size() {
        int nights = gameManager.nightsPassed();
        if (!gameManager.isScalingEnabled() || gameManager.isActive(Handicap.CALM) || nights < FIRST_NIGHTS) return 0;
        return nights >= Math.max(NIGHTS_UNTIL_TWO, gameManager.getHandicapNights(Handicap.CALM) + NIGHTS_OF_ONE_AFTER_CALM) ? 2 : 1;
    }

    /** A place on land from which the Hunter can reach this player, or null if there isn't one. It isn't stopped by light. */
    static Location findSpotNear(Player player) {
        Block feet = player.getLocation().getBlock();
        List<Block> spots = farther(DarkSpots.onLand(feet), feet, HUNTER_MIN_DISTANCE);
        List<Block> far = farther(spots, feet, MIN_DISTANCE);
        return spots.isEmpty() ? null : DarkSpots.bottom(pick(far.isEmpty() ? spots : far));
    }

    private static List<Block> farther(List<Block> spots, Block start, int distance) {
        return spots.stream().filter(spot -> DarkSpots.distance(spot, start) >= distance).toList();
    }

    /** Where the monsters can come from, which is either in the air, in the water or on land. */
    private record Plan(Result result, Location sky, List<Block> spots, boolean swimming) {
        static Plan failed(Result result) {
            return new Plan(result, null, List.of(), false);
        }
    }

    public static boolean isBoating(Player player) {
        return player.getVehicle() != null && player.getVehicle().isInWater();
    }

    private Plan plan(Player player) {
        if (isBoating(player)) {
            // There's no way to light up the sea, so phantoms don't care about light
            if (isHunted(player)) return Plan.failed(Result.PREVENTED);
            Location sky = findSky(player);
            return sky == null ? Plan.failed(Result.NOWHERE) : new Plan(Result.SENT, sky, List.of(), false);
        }

        Block feet = player.getLocation().getBlock();
        boolean swimming = player.isInWater();
        List<Block> spots = swimming ? farther(DarkSpots.inWater(feet), feet, MIN_DISTANCE) : List.of();
        if (spots.isEmpty()) { // Standing in a puddle doesn't help
            swimming = false;
            spots = farther(DarkSpots.onLand(feet), feet, MIN_DISTANCE);
        }
        if (spots.isEmpty()) return Plan.failed(Result.NOWHERE);

        List<Block> dark = new ArrayList<>(spots);
        dark.removeIf(spot -> !DarkSpots.isDark(spot));
        return dark.isEmpty() ? Plan.failed(Result.PREVENTED) : new Plan(Result.SENT, null, dark, swimming);
    }

    /** Spawns monsters that can get to this player and sends them after them. */
    public Result send(Player player, int size) {
        Plan plan = plan(player);
        if (plan.result() != Result.SENT) return plan.result();

        if (plan.sky() != null) {
            phantoms.put(player.getUniqueId(), sendPhantom(player, plan.sky()));
        } else if (plan.swimming()) {
            spawn(player, pick(plan.spots()), Drowned.class);
        } else {
            // All of the same kind, because skeletons shoot the others in the back and start a fight
            Class<? extends Mob> kind = pick(hasRoom(player.getLocation().getBlock()) ? KINDS : NARROW_KINDS);
            List<Block> spots = kind == Spider.class ? plan.spots().stream().filter(Ambushes::hasRoom).toList() : plan.spots();
            if (spots.isEmpty()) {
                kind = pick(NARROW_KINDS);
                spots = plan.spots();
            }
            for (int i = 0; i < size; i++) spawn(player, pick(spots), kind);
        }
        return Result.SENT;
    }

    /** Plain ones, because the game only gives them armor, tridents, riders and so on if they're randomized. */
    private static void spawn(Player player, Block spot, Class<? extends Mob> kind) {
        Mob mob = player.getWorld().spawn(DarkSpots.bottom(spot), kind, false, spawned -> {
            if (spawned instanceof Skeleton) spawned.getEquipment().setItemInMainHand(new ItemStack(Material.BOW));
        });
        mob.setTarget(player);
    }

    /** Spiders don't fit through tunnels that are only 1 block wide. */
    private static boolean hasRoom(Block block) {
        boolean wideX = block.getRelative(BlockFace.EAST).isPassable() || block.getRelative(BlockFace.WEST).isPassable();
        boolean wideZ = block.getRelative(BlockFace.NORTH).isPassable() || block.getRelative(BlockFace.SOUTH).isPassable();
        return wideX && wideZ;
    }

    // ---------------------------------------------------------------- Phantoms

    private boolean isHunted(Player player) {
        Phantom phantom = phantoms.get(player.getUniqueId());
        return phantom != null && phantom.isValid() && phantom.getWorld().equals(player.getWorld())
            && phantom.getLocation().distance(player.getLocation()) < PHANTOM_GAVE_UP;
    }

    /** They forget their target after every attack, and on Paper they only look for players who haven't slept for days. */
    private void diveAgain(Player player) {
        if (!isHunted(player) || !isBoating(player)) return;
        Phantom phantom = phantoms.get(player.getUniqueId());
        if (phantom.getTarget() == null && phantom.getTicksLived() % TICKS_BETWEEN_DIVES < 20) phantom.setTarget(player);
    }

    private static Location findSky(Player player) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        World world = player.getWorld();
        if (player.getEyeLocation().getBlock().getLightFromSky() < 15) return null; // Their feet are partly under water

        for (int i = 0; i < PHANTOM_TRIES; i++) {
            double angle = random.nextDouble(2 * Math.PI);
            double distance = random.nextDouble(PHANTOM_MIN_DISTANCE, PHANTOM_MAX_DISTANCE);
            Location location = player.getLocation().add(Math.cos(angle) * distance, random.nextDouble(PHANTOM_MIN_DISTANCE, PHANTOM_MAX_DISTANCE), Math.sin(angle) * distance);
            if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) continue;
            if (world.getHighestBlockYAt(location) < location.getY() - 1 && player.hasLineOfSight(location)) return location;
        }
        return null;
    }

    private static Phantom sendPhantom(Player player, Location location) {
        Phantom phantom = player.getWorld().spawn(location, Phantom.class, false, spawned -> {
            spawned.setShouldBurnInDay(false);
            spawned.setAnchorLocation(player.getLocation().add(0, PHANTOM_MIN_DISTANCE, 0)); // Where it circles
        });
        phantom.setTarget(player);
        return phantom;
    }

    private static <T> T pick(List<T> list) {
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }
}
