package com.whymertech.worldresetondeath.bosses;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.challenges.Ground;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/**
 * A round arena above the roof of the Nether. It's only ever built where there's nothing at all, so that taking it down
 * again can't damage anything.
 */
final class WitherArena implements Ground {

    static final int RADIUS = 25;
    private static final int OUTER = RADIUS + 1;
    private static final int FLOOR = 160;
    private static final int HEIGHT = 18;
    private static final int WALL = 5;
    private static final int THICKNESS = 2;
    private static final int PILLARS = 8;
    private static final int PILLAR_DISTANCE = 14;
    private static final int PILLAR_HEIGHT = 7;
    /** The rooms for duels are this far under the floor. */
    private static final int ROOM_DEPTH = 20;
    private static final int ROOM_RADIUS = 6;
    private static final int ROOM_HEIGHT = 5;
    private static final int ROOM_DISTANCE = 12;
    private static final int BLOCKS_PER_TICK = 2500;
    private static final int SPOTS = 200;
    private static final int SPACING = 64;
    private static final Material[] FLOORS = {Material.BLACKSTONE, Material.BLACKSTONE, Material.POLISHED_BLACKSTONE_BRICKS, Material.CRACKED_POLISHED_BLACKSTONE_BRICKS, Material.BASALT};

    private record Piece(int x, int y, int z, Material material) {}

    /** A small dark one, out of everyone's sight. */
    record Room(Block floor) {

        Location middle() {
            return floor.getLocation().add(0.5, 1, 0.5);
        }

        /** Looks toward the middle. */
        Location spotAt(double x, double z) {
            Location spot = middle().add(x, 0, z);
            if (x != 0 || z != 0) spot.setDirection(new Vector(-x, 0, -z));
            return spot;
        }

        boolean contains(Location location) {
            return location.getWorld().equals(floor.getWorld()) && box().contains(location.toVector());
        }

        BoundingBox box() {
            return BoundingBox.of(floor).expand(ROOM_RADIUS, 0, ROOM_RADIUS).expand(0, 1, 0, ROOM_HEIGHT);
        }
    }

    /** The middle of the floor. */
    private final Block center;
    private final Location exit;
    private final List<Piece> plan;
    private final List<Room> rooms;
    private final Supplier<List<Player>> players;
    private int built;

    /** @param players everyone who is fighting in there */
    WitherArena(Block center, Location exit, Supplier<List<Player>> players) {
        this.center = center;
        this.exit = exit;
        this.players = players;
        this.rooms = List.of(new Room(center.getRelative(-ROOM_DISTANCE, -ROOM_DEPTH, 0)), new Room(center.getRelative(ROOM_DISTANCE, -ROOM_DEPTH, 0)));
        this.plan = plan(new Random(31L * center.getX() + center.getZ()));
    }

    // ---------------------------------------------------------------- Finding a place

    /** Looks for an empty one without holding up the server. Starts near the middle of the Nether, which is often there already. */
    static CompletableFuture<Block> find(World nether, WorldKeeper worlds) {
        CompletableFuture<Block> found = new CompletableFuture<>();
        look(nether, worlds, 0, found);
        return found;
    }

    private static void look(World nether, WorldKeeper worlds, int spot, CompletableFuture<Block> found) {
        if (spot >= SPOTS) {
            found.complete(null);
            return;
        }
        // Along a square spiral
        int ring = (int) Math.ceil((Math.sqrt(spot + 1) - 1) / 2);
        int along = spot - (2 * ring - 1) * (2 * ring - 1);
        int side = ring == 0 ? 0 : along / (2 * ring);
        int step = ring == 0 ? 0 : along % (2 * ring) - ring;
        int x = SPACING * (side == 0 ? step : side == 1 ? ring : side == 2 ? -step : -ring);
        int z = SPACING * (side == 0 ? -ring : side == 1 ? step : side == 2 ? ring : -step);
        Block center = nether.getBlockAt(x, FLOOR, z);
        List<CompletableFuture<Chunk>> chunks = new ArrayList<>();
        for (int cx = x - OUTER >> 4; cx <= x + OUTER >> 4; cx++) {
            for (int cz = z - OUTER >> 4; cz <= z + OUTER >> 4; cz++) chunks.add(nether.getChunkAtAsync(cx, cz));
        }
        CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new)).thenRun(() -> {
            if (isFree(center, worlds)) found.complete(center);
            else look(nether, worlds, spot + 1, found);
        });
    }

    private static boolean isFree(Block center, WorldKeeper worlds) {
        World world = center.getWorld();
        BoundingBox box = new BoundingBox(center.getX() - OUTER, FLOOR - ROOM_DEPTH, center.getZ() - OUTER, center.getX() + OUTER + 1, FLOOR + HEIGHT + 2, center.getZ() + OUTER + 1);
        if (worlds.isTouched(world, box)) return false;
        for (int x = -OUTER; x <= OUTER; x++) {
            for (int z = -OUTER; z <= OUTER; z++) {
                if (world.getHighestBlockYAt(center.getX() + x, center.getZ() + z) >= FLOOR - ROOM_DEPTH - 2) return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- Building it

    private static List<Piece> plan(Random random) {
        List<Piece> pieces = new ArrayList<>();
        for (int x = -OUTER; x <= OUTER; x++) {
            for (int z = -OUTER; z <= OUTER; z++) {
                double distance = Math.hypot(x, z);
                if (distance > OUTER + 0.5) continue;
                boolean wall = distance > RADIUS + 0.5;
                for (int y = -THICKNESS + 1; y < 0; y++) pieces.add(new Piece(x, y, z, Material.BLACKSTONE));
                Material floor = random.nextInt(9) == 0 && distance > 4 ? Material.SOUL_SAND : random.nextInt(70) == 0 ? Material.SHROOMLIGHT : FLOORS[random.nextInt(FLOORS.length)];
                pieces.add(new Piece(x, 0, z, floor));
                if (wall) {
                    for (int y = 1; y <= HEIGHT; y++) pieces.add(new Piece(x, y, z, y > WALL ? Material.BARRIER : y == WALL && (x + z) % 4 == 0 ? Material.SHROOMLIGHT : Material.POLISHED_BLACKSTONE_BRICKS));
                }
                pieces.add(new Piece(x, HEIGHT + 1, z, Material.BARRIER));
            }
        }
        for (int i = 0; i < PILLARS; i++) {
            double angle = 2 * Math.PI * i / PILLARS;
            int x = (int) Math.round(PILLAR_DISTANCE * Math.cos(angle));
            int z = (int) Math.round(PILLAR_DISTANCE * Math.sin(angle));
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int y = 1; y <= PILLAR_HEIGHT; y++) {
                        pieces.add(new Piece(x + dx, y, z + dz, y == PILLAR_HEIGHT && dx == 0 && dz == 0 ? Material.SHROOMLIGHT : Material.POLISHED_BLACKSTONE_BRICKS));
                    }
                }
            }
        }
        for (int side = -1; side <= 1; side += 2) planRoom(side * ROOM_DISTANCE, random, pieces);
        return pieces;
    }

    private static void planRoom(int middle, Random random, List<Piece> pieces) {
        for (int x = -ROOM_RADIUS - 1; x <= ROOM_RADIUS + 1; x++) {
            for (int z = -ROOM_RADIUS - 1; z <= ROOM_RADIUS + 1; z++) {
                boolean isWall = Math.max(Math.abs(x), Math.abs(z)) > ROOM_RADIUS;
                // They give some light, and something to hide behind
                boolean isPillar = Math.abs(x) == 3 && Math.abs(z) == 3;
                for (int y = 0; y <= ROOM_HEIGHT + 1; y++) {
                    Material material = isPillar ? Material.CRYING_OBSIDIAN : y == 0 && random.nextInt(4) == 0 ? Material.SCULK : Material.BLACK_CONCRETE;
                    if (isWall || isPillar || y == 0 || y > ROOM_HEIGHT) pieces.add(new Piece(middle + x, y - ROOM_DEPTH, z, material));
                }
            }
        }
    }

    /** Call this every tick until it returns that it's done. */
    boolean buildSome() {
        return build(BLOCKS_PER_TICK);
    }

    void buildAll() {
        build(Integer.MAX_VALUE);
    }

    private boolean build(int most) {
        for (int i = 0; i < most && built < plan.size(); i++, built++) {
            Piece piece = plan.get(built);
            BlockData data = piece.material().createBlockData();
            center.getRelative(piece.x(), piece.y(), piece.z()).setBlockData(data, false);
        }
        return built >= plan.size();
    }

    /** Leaves nothing at all. Whoever is still in there is put outside first, along with what they dropped. */
    void remove() {
        for (Entity entity : center.getWorld().getNearbyEntities(box())) {
            if (!contains(entity.getLocation())) continue; // The box is square
            if (entity instanceof Player || entity instanceof org.bukkit.entity.Item || entity instanceof org.bukkit.entity.Tameable) {
                entity.setFallDistance(0);
                entity.teleport(exit);
            } else {
                entity.remove();
            }
        }
        forEachBlock(block -> {
            if (!block.isEmpty()) block.setType(Material.AIR, false);
        });
    }

    private BoundingBox box() {
        return BoundingBox.of(center).expand(OUTER, 0, OUTER).expand(0, -1, 0, ROOM_DEPTH).expand(0, 1, 0, HEIGHT + 2);
    }

    void keepLoaded(Plugin plugin, boolean loaded) {
        for (int x = center.getX() - OUTER >> 4; x <= center.getX() + OUTER >> 4; x++) {
            for (int z = center.getZ() - OUTER >> 4; z <= center.getZ() + OUTER >> 4; z++) {
                if (loaded) center.getWorld().addPluginChunkTicket(x, z, plugin);
                else center.getWorld().removePluginChunkTicket(x, z, plugin);
            }
        }
    }

    // ---------------------------------------------------------------- Places in it

    @Override
    public Block center() {
        return center;
    }

    Location middle() {
        return center.getLocation().add(0.5, 1, 0.5);
    }

    List<Room> rooms() {
        return rooms;
    }

    List<Player> players() {
        return players.get();
    }

    /** A spot on the floor at this distance from the middle, without a pillar. Looks toward the middle. */
    Location spotAt(double angle, double distance) {
        Location spot = middle().add(distance * Math.cos(angle), 0, distance * Math.sin(angle));
        spot.setDirection(middle().toVector().subtract(spot.toVector()));
        return spot;
    }

    @Override
    public boolean contains(Location location) {
        return isInHall(location) || rooms.stream().anyMatch(room -> room.contains(location) || isPartOf(room, location));
    }

    /** With its walls. */
    private static boolean isPartOf(Room room, Location location) {
        return location.getWorld().equals(room.floor().getWorld()) && room.box().expand(1).contains(location.toVector());
    }

    boolean isInDuelRoom(Location location) {
        return rooms.stream().anyMatch(room -> isPartOf(room, location));
    }

    /** Anywhere but in the rooms for duels. */
    boolean isInHall(Location location) {
        if (!location.getWorld().equals(center.getWorld())) return false;
        double y = location.getY() - center.getY();
        return y >= -THICKNESS && y <= HEIGHT + 2 && Math.hypot(location.getX() - center.getX() - 0.5, location.getZ() - center.getZ() - 0.5) <= OUTER + 1;
    }

    @Override
    public boolean isInRoom(Location location) {
        double y = location.getY() - center.getY();
        return isInHall(location) && y >= 1 && y <= HEIGHT && Math.hypot(location.getX() - center.getX() - 0.5, location.getZ() - center.getZ() - 0.5) <= RADIUS;
    }

    @Override
    public boolean isOwnBlock(Block block) {
        return true;
    }

    @Override
    public boolean allowsBuilding() {
        return false;
    }

    @Override
    public Location exit() {
        return exit.clone();
    }

    @Override
    public List<Location> spawnSpots() {
        List<Location> spots = new ArrayList<>();
        for (int i = 0; i < 2 * PILLARS; i++) spots.add(spotAt(Math.PI * (i + 0.5) / PILLARS, i % 2 == 0 ? 8 : 20));
        return spots;
    }

    @Override
    public void forEachBlock(Consumer<Block> action) {
        for (int y = HEIGHT + 2; y > -THICKNESS; y--) {
            for (int x = -OUTER; x <= OUTER; x++) {
                for (int z = -OUTER; z <= OUTER; z++) {
                    if (Math.hypot(x, z) <= OUTER + 0.5) action.accept(center.getRelative(x, y, z));
                }
            }
        }
        for (Room room : rooms) {
            for (int y = ROOM_HEIGHT + 1; y >= 0; y--) {
                for (int x = -ROOM_RADIUS - 1; x <= ROOM_RADIUS + 1; x++) {
                    for (int z = -ROOM_RADIUS - 1; z <= ROOM_RADIUS + 1; z++) action.accept(room.floor().getRelative(x, y, z));
                }
            }
        }
    }
}
