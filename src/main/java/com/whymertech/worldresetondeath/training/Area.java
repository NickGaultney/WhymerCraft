package com.whymertech.worldresetondeath.training;

import com.whymertech.worldresetondeath.DifficultyScaler;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Zombie;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BlockVector;

/** One part of a training room, with its own blocks, monsters and rules. */
abstract class Area {

    /** How high the ground is. */
    static final int HEIGHT = 64;
    /** How long building can take in each tick. A tick has 50 ms, and the run needs most of it. */
    private static final long NANOS_PER_TICK = 6_000_000;
    private static final int BLOCKS_BETWEEN_CHECKS = 50;
    static final int MOST_MONSTERS = 20;
    private static final int TICKS_UNTIL_ITEMS_VANISH = 60 * 20;

    final TrainingRoom room;
    final Scene scene;
    final Random random = new Random();
    private final List<Entity> furniture = new ArrayList<>();
    private final List<Runnable> waiting = new ArrayList<>();
    private BukkitTask building;
    private boolean ready;
    /** The tick when the last player left, or when it was built for someone who never came. */
    int emptySince;

    Area(TrainingRoom room, Scene scene) {
        this.room = room;
        this.scene = scene;
    }

    // ---------------------------------------------------------------- What's different in each

    abstract Blueprint blueprint();

    /** Where players arrive, and where they're put back when they get out or would have died. */
    abstract Spot start();

    /** What nobody can change. The place is counted from the corner of the area. */
    boolean isFixed(int x, int y, int z) {
        return true;
    }

    /** Puts the things in it that aren't blocks. */
    void furnish() {}

    /** Only while someone is in it. */
    void everySecond() {}

    /** Someone arrived, or the area was built again around them. */
    void onArrive(Practice practice) {}

    /** Someone goes somewhere else, or back to where they came from. */
    void onLeave(Practice practice) {}

    /** For things that aren't entities and would otherwise go on. */
    void onRemove() {}

    /** Someone right-clicked a block. Returns whether that did something special. */
    boolean onClick(Practice practice, Block block) {
        return false;
    }

    /** Something made a zombie weak, which is what brings players back. */
    void onWeakened(Zombie zombie) {}

    boolean isAlwaysNight() {
        return false;
    }

    /** Whether everyone has a control panel here, and can change their role. */
    boolean hasPanel() {
        return true;
    }

    /** Where monsters from the control panel appear. */
    BlockVector monsterSpot() {
        return start().place();
    }

    /** Whether this belongs here although it's a monster. */
    boolean isFurniture(Entity entity) {
        return furniture.contains(entity);
    }

    // ---------------------------------------------------------------- Places

    final World world() {
        return room.world;
    }

    private int x() {
        return room.left();
    }

    final Block at(BlockVector place) {
        return at(place.getBlockX(), place.getBlockY(), place.getBlockZ());
    }

    final Block at(int x, int y, int z) {
        return room.world.getBlockAt(x() + x, HEIGHT + y, scene.offset() + z);
    }

    final BlockVector placeOf(Location location) {
        return new BlockVector(location.getBlockX() - x(), location.getBlockY() - HEIGHT, location.getBlockZ() - scene.offset());
    }

    /** The middle of the block. */
    final Location standOn(BlockVector place, float yaw) {
        return at(place).getLocation().add(0.5, 0, 0.5).setRotation(yaw, 0);
    }

    final Location startLocation() {
        return standOn(start().place(), start().yaw());
    }

    /** Whether someone there is still inside. */
    boolean contains(Location location) {
        BlockVector min = blueprint().min();
        BlockVector max = blueprint().max();
        double x = location.getX() - x();
        double y = location.getY() - HEIGHT;
        double z = location.getZ() - scene.offset();
        return location.getWorld().equals(room.world) && x >= min.getX() + 1 && x < max.getX() && z >= min.getZ() + 1 && z < max.getZ() && y > min.getY() && y < max.getY();
    }

    final boolean isFixed(Block block) {
        return isFixed(block.getX() - x(), block.getY() - HEIGHT, block.getZ() - scene.offset());
    }

    /** The most northwestern and southeastern places that belong to it. Its chunks stay loaded. */
    BlockVector from() {
        return blueprint().min();
    }

    BlockVector to() {
        return blueprint().max();
    }

    private List<int[]> chunks() {
        List<int[]> chunks = new ArrayList<>();
        for (int x = x() + from().getBlockX() >> 4; x <= x() + to().getBlockX() >> 4; x++) {
            for (int z = scene.offset() + from().getBlockZ() >> 4; z <= scene.offset() + to().getBlockZ() >> 4; z++) chunks.add(new int[] {x, z});
        }
        return chunks;
    }

    // ---------------------------------------------------------------- Building it

    final boolean isReady() {
        return ready;
    }

    /** Runs right away if it's ready, and otherwise once it is. Builds it if that hasn't started yet. */
    final void whenReady(Runnable action) {
        if (ready) {
            action.run();
            return;
        }
        waiting.add(action);
        if (building == null) build();
    }

    /** Builds it a part at a time, so that nobody in the run notices. */
    final void build() {
        ready = false;
        if (building != null) building.cancel();
        onRemove();
        removeEntities();
        Blueprint blueprint = blueprint();
        List<CompletableFuture<?>> loading = new ArrayList<>();
        for (int[] chunk : chunks()) {
            loading.add(room.world.getChunkAtAsync(chunk[0], chunk[1]).thenAccept(loaded -> loaded.addPluginChunkTicket(room.plugin)));
        }
        CompletableFuture<Void> loaded = CompletableFuture.allOf(loading.toArray(CompletableFuture[]::new));
        building = Bukkit.getScheduler().runTaskTimer(room.plugin, new Runnable() {
            private int next = 0;

            @Override
            public void run() {
                if (!loaded.isDone()) return;
                long end = System.nanoTime() + NANOS_PER_TICK;
                for (; next < blueprint.count() && (next % BLOCKS_BETWEEN_CHECKS != 0 || System.nanoTime() < end); next++) {
                    Block block = at(blueprint.place(next));
                    BlockData data = blueprint.block(next);
                    if (data == null ? !block.getType().isAir() : !block.getBlockData().equals(data)) {
                        if (data == null) block.setType(Material.AIR, false);
                        else block.setBlockData(data, false);
                    }
                }
                if (next < blueprint.count()) return;
                building.cancel();
                building = null;
                removeEntities(); // Things may have fallen out of chests
                furnish();
                emptySince = Bukkit.getCurrentTick();
                ready = true;
                List<Runnable> actions = List.copyOf(waiting);
                waiting.clear();
                actions.forEach(Runnable::run);
            }
        }, 1, 1);
    }

    /** The blocks stay until it's built again. */
    final void remove() {
        if (building != null) building.cancel();
        building = null;
        ready = false;
        waiting.clear();
        onRemove();
        removeEntities();
        for (int[] chunk : chunks()) room.world.removePluginChunkTicket(chunk[0], chunk[1], room.plugin);
    }

    // ---------------------------------------------------------------- What's in it

    final List<Practice> practicesInside() {
        return room.practices().filter(practice -> practice.area == this).toList();
    }

    final List<Player> playersInside() {
        return practicesInside().stream().map(practice -> practice.player).toList();
    }

    final void tellAll(Component text) {
        playersInside().forEach(player -> player.sendMessage(text));
    }

    final <T extends Entity> T add(T entity) {
        entity.setPersistent(false);
        furniture.add(entity);
        return entity;
    }

    final TextDisplay label(Location location, String text, NamedTextColor color) {
        return add(room.world.spawn(location, TextDisplay.class, display -> {
            display.setPersistent(false);
            display.setBillboard(Display.Billboard.CENTER);
            display.text(Component.text(text, color));
        }));
    }

    final TextDisplay label(BlockVector place, double x, double y, String text, NamedTextColor color) {
        return label(standOn(place, 0).add(x, y, 0), text, color);
    }

    /** Everything that's in its chunks or flew out of them. */
    final List<Entity> entities() {
        int west = x() + from().getBlockX() - 64;
        int east = x() + to().getBlockX() + 64;
        int north = scene.offset() + from().getBlockZ() - 64;
        int south = scene.offset() + to().getBlockZ() + 64;
        return room.world.getEntities().stream().filter(entity -> {
            Location location = entity.getLocation();
            return location.getX() >= west && location.getX() < east && location.getZ() >= north && location.getZ() < south;
        }).toList();
    }

    /** Everything but the players. */
    private void removeEntities() {
        furniture.clear();
        for (Entity entity : entities()) {
            if (!(entity instanceof Player)) entity.remove();
        }
    }

    final List<Mob> monsters() {
        return entities().stream().filter(entity -> entity instanceof Mob && !isFurniture(entity)).map(Mob.class::cast).toList();
    }

    void removeMonsters() {
        monsters().forEach(Entity::remove);
    }

    /** Calls as many as the control panel is set to. Returns whether there was room for all of them. */
    boolean spawn(EntityType type) {
        for (int i = 0; i < room.monsterCount; i++) {
            if (monsters().size() >= MOST_MONSTERS) return false;
            spawn(type, monsterSpot(), 3);
        }
        return true;
    }

    /** @param spread how far from that place it can be */
    final Mob spawn(EntityType type, BlockVector place, double spread) {
        Location spot = standOn(place, 0).add(random.nextDouble(-spread, spread), 0, random.nextDouble(-spread, spread));
        while (!spot.getBlock().isPassable() && contains(spot)) spot.add(0, 1, 0); // Someone may have built something there
        Mob monster = (Mob) room.world.spawnEntity(spot, type);
        monster.setRemoveWhenFarAway(false);
        makeStrong(monster);
        return monster;
    }

    private void makeStrong(Mob monster) {
        DifficultyScaler.setSpeed(monster, DifficultyScaler.normalLevel(room.nights));
    }

    final void updateMonsters() {
        monsters().forEach(this::makeStrong);
    }

    void tidy() {
        // Endermen teleport away, and other things fall out when someone breaks the rules
        for (Entity entity : entities()) {
            if (entity instanceof Mob && !contains(entity.getLocation())) entity.remove();
            else if (entity instanceof Item && !isFurniture(entity) && entity.getTicksLived() > TICKS_UNTIL_ITEMS_VANISH) entity.remove();
        }
    }
}
