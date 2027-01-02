package com.whymertech.worldresetondeath.bosses;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.logging.Level;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/**
 * The main island of The End. It falls into the void one ring after another, and comes back later. Everything that falls
 * is saved before it does, so that a crash can't leave a world without its island.
 */
final class Island {

    private static final String FILE = "whymercraft-island.dat";
    private static final int EDGE = 130;
    /** How far from the middle the ground still is, after each ring that has fallen. The first one is mostly bits and pieces. */
    private static final int[] RINGS = {86, 72, 60, 50, 40, 30, 20};
    private static final int SCAN_TICKS = 90;
    private static final int COLUMNS_PER_TICK = 150;
    private static final int COLUMNS_BACK_PER_TICK = 400;
    private static final int PIECE_DEPTH = 4;
    private static final double PIECE_RADIUS = 2.6;
    private static final int TOWER_DISTANCE = 42;

    /** Blocks of the same kind on top of each other. */
    private record Run(int x, int z, int bottom, int top, String block, boolean placed) {}

    private record Column(int x, int z) {}

    private final Plugin plugin;
    private final Path file;
    private final WorldKeeper worlds;
    private final List<Run> gone = new ArrayList<>();
    /** What's scanned, but still there. */
    private final List<Run> falling = new ArrayList<>();
    private List<Column> toScan = List.of();
    private int perTick;
    /** Whether what's about to fall is in the file yet. It's too much to write in the middle of a fight. */
    private CompletableFuture<Boolean> saving;
    private boolean isLoaded;
    private int next;
    private final Map<String, BlockData> datas = new HashMap<>();

    Island(Plugin plugin, WorldKeeper worlds) {
        this.plugin = plugin;
        this.file = worlds.folder().resolve(FILE);
        this.worlds = worlds;
        load();
    }

    boolean isBroken() {
        return !gone.isEmpty();
    }

    boolean isDone() {
        return next >= RINGS.length;
    }

    // ---------------------------------------------------------------- Falling

    /** The next ring starts to shake. */
    void crack() {
        int outer = next == 0 ? EDGE : RINGS[next - 1];
        int inner = RINGS[next++];
        List<Column> columns = new ArrayList<>();
        for (int x = -outer; x <= outer; x++) {
            for (int z = -outer; z <= outer; z++) {
                double distance = Math.hypot(x, z);
                if (distance <= outer && distance > inner) columns.add(new Column(x, z));
            }
        }
        Collections.shuffle(columns);
        toScan = columns;
        perTick = columns.size() / SCAN_TICKS + 1;
    }

    /** Keeps the whole island loaded from now on, because its edge can be too far away from everyone. */
    void load(World end) {
        if (isLoaded) return;
        isLoaded = true;
        forEachChunk((x, z) -> end.getChunkAtAsync(x, z).thenAccept(chunk -> {
            if (isLoaded) end.addPluginChunkTicket(x, z, plugin);
        }));
    }

    /** Call this before the server stops or the fight is put away. */
    void stop(World end) {
        if (saving != null) saving.join();
        if (!isLoaded) return;
        isLoaded = false;
        forEachChunk((x, z) -> end.removePluginChunkTicket(x, z, plugin));
    }

    private static void forEachChunk(BiConsumer<Integer, Integer> action) {
        for (int x = -EDGE >> 4; x <= EDGE >> 4; x++) {
            for (int z = -EDGE >> 4; z <= EDGE >> 4; z++) action.accept(x, z);
        }
    }

    /** Call this every tick while it's falling apart. */
    void tick(World end) {
        if (!toScan.isEmpty()) {
            List<Column> now = toScan.subList(Math.max(0, toScan.size() - perTick), toScan.size());
            for (Column column : now) scan(end, column);
            Column some = now.getFirst();
            now.clear();
            shake(end, some);
            if (toScan.isEmpty()) {
                List<Run> all = new ArrayList<>(gone);
                all.addAll(falling);
                saving = CompletableFuture.supplyAsync(() -> save(all));
                end.getPlayers().forEach(player -> player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1, 0.5f));
            }
            return;
        }
        if (saving != null) {
            if (!saving.isDone()) return;
            if (saving.join()) gone.addAll(falling);
            else falling.clear(); // It couldn't be repaired if something went wrong later
            saving = null;
        }
        for (int i = 0; i < COLUMNS_PER_TICK && !falling.isEmpty(); i++) {
            Run run = falling.removeLast();
            for (int y = run.top(); y >= run.bottom(); y--) end.getBlockAt(run.x(), y, run.z()).setType(Material.AIR, false);
            if (i % 50 == 0) {
                end.spawnParticle(Particle.BLOCK, run.x() + 0.5, run.top() + 1, run.z() + 0.5, 20, 0.5, 0.5, 0.5, 0, Material.END_STONE.createBlockData(), true);
            }
        }
    }

    private void shake(World end, Column column) {
        Block top = end.getHighestBlockAt(column.x(), column.z());
        if (top.isEmpty()) return;
        end.spawnParticle(Particle.BLOCK, top.getLocation().add(0.5, 1.1, 0.5), 40, 1.5, 0.2, 1.5, 0, top.getBlockData(), true);
        if (ThreadLocalRandom.current().nextInt(4) == 0) end.playSound(top.getLocation(), Sound.BLOCK_DEEPSLATE_BREAK, 2, 0.5f);
    }

    private void scan(World end, Column column) {
        int highest = end.getHighestBlockYAt(column.x(), column.z(), HeightMap.WORLD_SURFACE);
        int keepFrom = isPiece(column) ? surface(end, column, highest) - PIECE_DEPTH : Integer.MAX_VALUE;
        Run open = null;
        for (int y = end.getMinHeight(); y <= highest; y++) {
            Block block = end.getBlockAt(column.x(), y, column.z());
            if (block.isEmpty() || y > keepFrom || stays(block)) {
                if (open != null) falling.add(open);
                open = null;
                continue;
            }
            String data = block.getType() == Material.END_STONE ? "minecraft:end_stone" : block.getBlockData().getAsString();
            boolean placed = worlds.isPlaced(block);
            if (open != null && open.block().equals(data) && open.placed() == placed) {
                open = new Run(open.x(), open.z(), open.bottom(), y, data, placed);
            } else {
                if (open != null) falling.add(open);
                open = new Run(column.x(), column.z(), y, y, data, placed);
            }
        }
        if (open != null) falling.add(open);
    }

    private static int surface(World end, Column column, int highest) {
        int y = highest;
        while (y > end.getMinHeight() && end.getBlockAt(column.x(), y, column.z()).getType() != Material.END_STONE) y--;
        return y;
    }

    /** The towers, the ways out, and everything that has something in it. */
    private static boolean stays(Block block) {
        Material type = block.getType();
        return switch (type) {
            case OBSIDIAN, CRYING_OBSIDIAN, BEDROCK, IRON_BARS, END_PORTAL, END_GATEWAY, DRAGON_EGG -> true;
            case END_STONE -> false;
            default -> Tag.BEDS.isTagged(type) || block.getState(false) instanceof TileState;
        };
    }

    /** Small pieces that keep floating, in two circles: between the towers, and between them and the middle. */
    private static boolean isPiece(Column column) {
        for (int i = 0; i < 10; i++) {
            double angle = 2 * Math.PI * (i + 0.5) / 10;
            if (isNear(column, angle, TOWER_DISTANCE)) return true;
            if (i % 2 == 0 && isNear(column, angle, TOWER_DISTANCE - 11)) return true;
        }
        return false;
    }

    private static boolean isNear(Column column, double angle, double distance) {
        return Math.hypot(column.x() - distance * Math.cos(angle), column.z() - distance * Math.sin(angle)) <= PIECE_RADIUS;
    }

    // ---------------------------------------------------------------- Coming back

    /** Brings back a part of it. Returns whether that was all. */
    boolean restoreSome(World end) {
        return restore(end, COLUMNS_BACK_PER_TICK);
    }

    void restoreAll(World end) {
        restore(end, Integer.MAX_VALUE);
    }

    private boolean restore(World end, int most) {
        if (saving != null) saving.join();
        saving = null;
        toScan = List.of();
        falling.clear();
        if (gone.isEmpty()) return true;
        for (int i = 0; i < most && !gone.isEmpty(); i++) {
            Run run = gone.removeLast();
            BlockData data = datas.computeIfAbsent(run.block(), Bukkit::createBlockData);
            for (int y = run.bottom(); y <= run.top(); y++) {
                Block block = end.getBlockAt(run.x(), y, run.z());
                if (!block.isEmpty() && !block.isLiquid()) continue; // Still there, or someone has built there since
                block.setBlockData(data, false);
                if (run.placed()) worlds.markBuilt(block);
            }
        }
        if (!gone.isEmpty()) return false;
        next = 0;
        stop(end);
        try {
            Files.deleteIfExists(file); // Not earlier, in case the server stops halfway
        } catch (IOException e) {
            Bukkit.getLogger().log(Level.WARNING, "Couldn't delete " + file, e);
        }
        for (Player player : end.getPlayers()) {
            Location room = GameManager.findRoom(player.getLocation());
            if (room.getY() > player.getLocation().getY()) player.teleport(room);
        }
        return true;
    }

    // ---------------------------------------------------------------- Saving

    private boolean save(List<Run> runs) {
        Map<String, Integer> numbers = new HashMap<>();
        List<String> texts = new ArrayList<>();
        for (Run run : runs) {
            numbers.computeIfAbsent(run.block(), text -> {
                texts.add(text);
                return texts.size() - 1;
            });
        }
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file))))) {
            out.writeInt(texts.size());
            for (String text : texts) out.writeUTF(text);
            out.writeInt(runs.size());
            for (Run run : runs) {
                out.writeShort(run.x());
                out.writeShort(run.z());
                out.writeShort(run.bottom());
                out.writeShort(run.top());
                out.writeInt(numbers.get(run.block()));
                out.writeBoolean(run.placed());
            }
            return true;
        } catch (IOException e) {
            Bukkit.getLogger().log(Level.SEVERE, "Couldn't save " + file, e);
            return false;
        }
    }

    private void load() {
        if (!Files.exists(file)) return;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            String[] texts = new String[in.readInt()];
            for (int i = 0; i < texts.length; i++) texts[i] = in.readUTF();
            for (int i = in.readInt(); i > 0; i--) {
                gone.add(new Run(in.readShort(), in.readShort(), in.readShort(), in.readShort(), texts[in.readInt()], in.readBoolean()));
            }
        } catch (IOException e) {
            Bukkit.getLogger().log(Level.SEVERE, "Couldn't read " + file, e);
        }
    }
}
