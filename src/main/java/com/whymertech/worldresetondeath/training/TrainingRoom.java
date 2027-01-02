package com.whymertech.worldresetondeath.training;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** One player's room, which they can invite others to. */
final class TrainingRoom {

    /** So far apart that nobody sees another room. */
    static final int APART = 512;
    private static final int TICKS_UNTIL_REMOVED = 60 * 20;
    private static final int HIDDEN_Z = -6;

    final Training training;
    final Plugin plugin;
    final World world;
    final int number;
    final UUID owner;
    final Set<UUID> players = new HashSet<>();
    final Set<UUID> invited = new HashSet<>();
    /** Whoever goes in when it's built, and where they start. */
    final Map<UUID, Spot> arriving = new HashMap<>();
    /** How many are about to be moved here. */
    int entering;
    private final Map<Scene, Area> areas = new EnumMap<>(Scene.class);

    /** What the control panel has set. */
    boolean night = false;
    boolean rain = false;
    int nights = 0;
    int monsterCount = 1;
    int relicStrength = 0;

    /** The tick when the last player left, or when it was built for someone who never came. */
    int emptySince;

    TrainingRoom(Training training, World world, int number, UUID owner) {
        this.training = training;
        this.plugin = training.plugin();
        this.world = world;
        this.number = number;
        this.owner = owner;
        emptySince = Bukkit.getCurrentTick();
    }

    int left() {
        return number * APART;
    }

    /** It may not be built yet. */
    Area area(Scene scene) {
        return areas.computeIfAbsent(scene, missing -> missing.create(this));
    }

    List<Area> areas() {
        return List.copyOf(areas.values());
    }

    boolean isFixed(Block block) {
        Scene scene = Scene.near(block.getZ());
        return scene == null || !areas.containsKey(scene) || areas.get(scene).isFixed(block);
    }

    /** Next to everything else, so that it doesn't matter which parts of the room are there. */
    Chunk hiddenChunk() {
        return world.getChunkAt(left() >> 4, HIDDEN_Z);
    }

    /** The brewing stands of scientists. */
    void clearHidden() {
        Chunk chunk = hiddenChunk();
        for (int i = 0; i < 256; i++) {
            Block block = chunk.getBlock(i % 16, world.getMinHeight(), i / 16);
            if (!block.getType().isAir()) block.setType(Material.AIR, false);
        }
    }

    void remove() {
        areas.values().forEach(Area::remove);
        areas.clear();
        clearHidden();
        world.removePluginChunkTicket(left() >> 4, HIDDEN_Z, plugin); // From the scientists
    }

    /** Whether someone is on their way, so it isn't free even if it's empty. */
    boolean isExpected() {
        return !arriving.isEmpty() || entering > 0;
    }

    Stream<Practice> practices() {
        return players.stream().map(Bukkit::getPlayer).filter(player -> player != null).map(training::practiceOf).filter(practice -> practice != null);
    }

    List<Player> playersInside() {
        return practices().map(practice -> practice.player).toList();
    }

    void everySecond() {
        for (Area area : areas()) {
            if (!area.isReady()) continue;
            if (!area.playersInside().isEmpty()) {
                area.emptySince = Bukkit.getCurrentTick();
                area.tidy();
                area.everySecond();
            } else if (Bukkit.getCurrentTick() - area.emptySince > TICKS_UNTIL_REMOVED && !isExpected()) {
                area.remove();
                areas.remove(area.scene);
            }
        }
    }
}
