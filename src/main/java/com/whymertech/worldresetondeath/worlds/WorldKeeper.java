package com.whymertech.worldresetondeath.worlds;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;

import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.SeedManager.SeedChoice;

/**
 * Keeps the worlds from one run to the next. Each seed has its own. What players built stays, but all items are gone,
 * and what they mined has grown back.
 */
public final class WorldKeeper {

    private static final String BLOCKS_FILE = "whymercraft-blocks.dat";
    private static final int SAVE_SECONDS = 60;

    private final Plugin plugin;
    private final List<String> names;
    private final WorldStore store;
    /** One at a time, so that files are always written in the right order. */
    private final ExecutorService writer = Executors.newSingleThreadExecutor(task -> new Thread(task, "WhymerCraft worlds"));

    private final Map<String, WorldRecord> records = new HashMap<>();
    private WorldInfo info;
    private int run;
    private boolean isOpen = false;
    private Predicate<Block> isInArena = block -> false;

    /** @param names the overworld, the nether and The End */
    public WorldKeeper(Plugin plugin, List<String> names, Function<String, Path> activeFolder) {
        this.plugin = plugin;
        this.names = names;
        this.store = new WorldStore(plugin.getDataFolder().toPath().resolve("worlds"), names, activeFolder);
        Bukkit.getPluginManager().registerEvents(new ChangeListener(this), plugin);
        Bukkit.getPluginManager().registerEvents(new FreshStart(this), plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::save, SAVE_SECONDS * 20, SAVE_SECONDS * 20);
        Bukkit.getScheduler().runTaskTimer(plugin, new DragonReturn(this)::everySecond, 20, 20);
        pack(made -> {}); // Whatever the server didn't get to the last time
    }

    /** Arenas put the land back by themselves. */
    public void setArenaCheck(Predicate<Block> isInArena) {
        this.isInArena = isInArena;
    }

    // ---------------------------------------------------------------- Opening and closing

    /** Finds out which world is in place, before anything is loaded. */
    public void look() {
        info = store.activeInfo();
    }

    /**
     * Puts the files of a world in place, and prepares it if this is another run than the last time. Nothing may be
     * loaded yet. The server loads the worlds after this, and then {@link #opened} finishes it.
     *
     * @return whether the world existed already
     */
    public boolean prepare(SeedChoice choice, int run) {
        this.run = run;
        records.clear();
        info = null;
        try {
            WorldInfo before = store.activeInfo();
            boolean isOld = before == null && Files.isDirectory(store.active(names.getFirst()));
            if (!isOld) store.switchTo(choice, before == null || before.run() != run);

            info = store.activeInfo();
            for (String name : names) records.put(name, loadRecord(name));
        } catch (IOException e) {
            throw new IllegalStateException("Couldn't put the files of the world in place", e);
        }
        if (info != null && info.run() != run) {
            long start = System.currentTimeMillis();
            records.values().forEach(WorldRecord::startRun);
            save();
            flush();
            info.setRun(run);
            saveInfo();
            int blocks = records.values().stream().flatMap(record -> record.growing.values().stream()).mapToInt(Map::size).sum();
            plugin.getLogger().info("World " + WorldInfo.idOf(choice) + " is ready for another run. " + blocks + " blocks grow back. Took " + (System.currentTimeMillis() - start) + " ms");
        }
        pack(made -> {});
        return Files.isDirectory(store.active(names.getFirst()));
    }

    private WorldRecord loadRecord(String name) {
        Path file = store.active(name).resolve(BLOCKS_FILE);
        try {
            return WorldRecord.load(file);
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Couldn't read " + file + ", so nothing that was mined before grows back there", e);
            try {
                Files.move(file, file.resolveSibling(BLOCKS_FILE + ".damaged-" + System.currentTimeMillis()));
            } catch (IOException ignored) {
                // It's replaced the next time it's saved
            }
            return new WorldRecord();
        }
    }

    /** Called when the worlds are loaded. */
    public void opened(SeedChoice choice, boolean existed) {
        if (info == null) {
            info = WorldInfo.create(choice, run);
            if (existed) info.setOld(loadOldBuiltChunks());
            saveInfo();
        }
        store.mark(choice, run);
        isOpen = true;
        for (String name : names) {
            World world = Bukkit.getWorld(name);
            if (world == null) continue;
            for (Chunk chunk : world.getLoadedChunks()) FreshStart.clean(this, chunk, false);
        }
    }

    /** Where players had built in the run that was going on when worlds started to be kept. */
    private List<Long> loadOldBuiltChunks() {
        YamlConfiguration old = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "built_chunks.yml"));
        List<Long> chunks = new ArrayList<>();
        var section = old.getConfigurationSection("chunks");
        if (section == null || old.getInt("game") != run) return chunks;
        for (String key : section.getKeys(false)) {
            if (section.getInt(key) >= 16) chunks.add(Long.parseLong(key));
        }
        return chunks;
    }

    /** Called right before the worlds are unloaded. After this, their files aren't touched anymore. */
    public void close() {
        if (!isOpen) return;
        for (String name : names) {
            World world = Bukkit.getWorld(name);
            if (world == null) continue;
            for (Chunk chunk : world.getLoadedChunks()) forgetMissing(chunk);
        }
        save();
        flush();
        isOpen = false;
        records.clear();
    }

    public void shutDown() {
        close();
        writer.shutdown(); // A backup that isn't finished starts again the next time
    }

    private void save() {
        for (String name : names) {
            WorldRecord record = records.get(name);
            byte[] bytes = record == null || !Files.isDirectory(store.active(name)) ? null : record.toBytesIfChanged();
            if (bytes == null) continue;
            Path file = store.active(name).resolve(BLOCKS_FILE);
            writer.execute(() -> {
                try {
                    WorldRecord.write(file, bytes);
                } catch (IOException e) {
                    plugin.getLogger().log(Level.SEVERE, "Couldn't save " + file, e);
                }
            });
        }
    }

    private void flush() {
        CompletableFuture.runAsync(() -> {}, writer).join();
    }

    public void saveInfo() {
        info.save(store.active(names.getFirst()));
    }

    // ---------------------------------------------------------------- For the rest of this package

    WorldRecord record(World world) {
        return isOpen || !records.isEmpty() ? records.get(world.getName()) : null;
    }

    /** A number that no other run has. */
    public int run() {
        return run;
    }

    public WorldInfo info() {
        return info;
    }

    boolean isInArena(Block block) {
        return isInArena.test(block);
    }

    World end() {
        return Bukkit.getWorld(names.getLast());
    }

    /** Some blocks go without anyone noticing, like a rail that loses the block under it. */
    void forgetMissing(Chunk chunk) {
        WorldRecord record = record(chunk.getWorld());
        Map<Long, Kind> placed = record == null ? null : record.placed.get(chunk.getChunkKey());
        if (placed == null) return;
        for (long cell : List.copyOf(placed.keySet())) {
            if (chunk.getWorld().getBlockAt(Cells.x(cell), Cells.y(cell), Cells.z(cell)).isEmpty()) record.unplace(cell);
        }
    }

    // ---------------------------------------------------------------- For the rest of the game

    /** Whether players have built something in this part of the overworld. */
    public boolean isBuiltUp(int chunkX, int chunkZ) {
        if (info == null || records.isEmpty()) return false;
        long chunk = Chunk.getChunkKey(chunkX, chunkZ);
        return records.get(names.getFirst()).isBuiltUp(chunk) || info.builtBefore().contains(chunk);
    }

    /** Whether players have placed or mined anything in here. */
    public boolean isTouched(World world, org.bukkit.util.BoundingBox box) {
        WorldRecord record = record(world);
        return record != null && record.isTouched(box);
    }

    /** Where this package keeps its files about the overworld. They go along with it. */
    public Path folder() {
        return store.active(names.getFirst());
    }

    /** Remembers a block that the game itself put there for players. */
    public void markBuilt(Block block) {
        WorldRecord record = record(block.getWorld());
        if (record != null) record.place(Cells.of(block), Kind.of(block));
    }

    /** Whether a player, or the game for them, has put this block there. */
    public boolean isPlaced(Block block) {
        WorldRecord record = record(block.getWorld());
        return record != null && record.kindAt(Cells.of(block)) != null;
    }

    /** Every block that isn't natural within this many blocks. Only where the world is loaded. */
    public List<Block> placedNear(Location middle, double radius) {
        WorldRecord record = record(middle.getWorld());
        List<Block> blocks = new ArrayList<>();
        if (record == null) return blocks;
        for (int x = (int) Math.floor(middle.getX() - radius) >> 4; x <= (int) Math.floor(middle.getX() + radius) >> 4; x++) {
            for (int z = (int) Math.floor(middle.getZ() - radius) >> 4; z <= (int) Math.floor(middle.getZ() + radius) >> 4; z++) {
                if (!middle.getWorld().isChunkLoaded(x, z)) continue;
                record.placed.getOrDefault(Chunk.getChunkKey(x, z), Map.of()).forEach((cell, kind) -> {
                    if (kind == Kind.GROWN || Math.pow(Cells.x(cell) + 0.5 - middle.getX(), 2) + Math.pow(Cells.y(cell) + 0.5 - middle.getY(), 2)
                        + Math.pow(Cells.z(cell) + 0.5 - middle.getZ(), 2) > radius * radius) return;
                    Block block = middle.getWorld().getBlockAt(Cells.x(cell), Cells.y(cell), Cells.z(cell));
                    if (!block.isEmpty()) blocks.add(block);
                });
            }
        }
        return blocks;
    }

    /** Whether the dragon is back for this run, with all of its crystals. */
    public boolean isDragonBack() {
        return info != null && info.dragonRun() == run;
    }

    /** Remembers a block that is about to be gone without being broken by a player, and grows back if it's natural. */
    public void markRemoved(Block block) {
        ChangeListener.remove(this, block);
    }

    /**
     * Keeps a tunnel or room that was dug out, however far it goes. Only the ores in its walls, floor and ceiling come back.
     *
     * @return how many more blocks stay open now, or 0 if nothing was dug out here
     */
    public int keepOpen(Block start, int most) {
        WorldRecord record = record(start.getWorld());
        if (record == null) return 0;
        java.util.Deque<Long> queue = new java.util.ArrayDeque<>();
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 2; y++) {
                for (int z = -1; z <= 1; z++) queue.add(Cells.move(Cells.of(start), x, y, z));
            }
        }
        java.util.Set<Long> seen = new java.util.HashSet<>();
        int count = 0;
        while (!queue.isEmpty() && count < most) {
            long cell = queue.poll();
            if (!record.dug.containsKey(cell) || !seen.add(cell)) continue;
            if (record.kept.add(cell)) count++;
            for (int side = 0; side < 6; side++) queue.add(Cells.side(cell, side));
        }
        if (count > 0) record.change();
        return count;
    }

    // ---------------------------------------------------------------- Other worlds and backups

    public WorldStore store() {
        return store;
    }

    public List<WorldStore.Saved> savedWorlds() {
        return store.savedWorlds();
    }

    public String idOf(SeedChoice choice) {
        return WorldInfo.idOf(choice);
    }

    public List<String> backups() {
        return store.backups().stream().map(WorldStore::nameOf).toList();
    }

    public long backupSize(String name) {
        return findBackup(name).toFile().length();
    }

    private Path findBackup(String name) {
        return store.backups().stream().filter(backup -> WorldStore.nameOf(backup).equals(name)).findFirst().orElse(null);
    }

    /** Starts a world over. The one that's being played in has to wait for the next run. What's there becomes a backup. */
    public void startOver(String id, java.util.function.Consumer<List<String>> whenPacked) throws IOException {
        if (info != null && WorldInfo.idOf(info.choice()).equals(id)) {
            store.requestFresh(id);
            return;
        }
        store.retire(id);
        pack(whenPacked);
    }

    public void backUp(String id, java.util.function.Consumer<List<String>> whenPacked) throws IOException {
        if (isOpen && WorldInfo.idOf(info.choice()).equals(id)) {
            names.stream().map(Bukkit::getWorld).filter(java.util.Objects::nonNull).forEach(world -> world.save(true));
            save();
            flush();
        }
        store.copyForBackup(id);
        pack(whenPacked);
    }

    /** Calls back with null once it's done, or with what went wrong. */
    public void restore(String backup, java.util.function.Consumer<String> whenDone) {
        Path file = findBackup(backup);
        writer.execute(() -> {
            String problem = null;
            try {
                store.unpack(file);
            } catch (IOException | RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "Couldn't unpack " + file, e);
                problem = e.getMessage();
            }
            String result = problem;
            onMainThread(() -> {
                if (result == null) {
                    try {
                        store.putBackRestored();
                        pack(made -> {});
                    } catch (IOException e) {
                        plugin.getLogger().log(Level.SEVERE, "Couldn't put a backup in place", e);
                        whenDone.accept(e.getMessage());
                        return;
                    }
                }
                whenDone.accept(result);
            });
        });
    }

    public void deleteBackup(String name) throws IOException {
        Files.delete(findBackup(name));
    }

    private void pack(java.util.function.Consumer<List<String>> whenDone) {
        writer.execute(() -> {
            try {
                List<String> made = store.pack();
                made.forEach(name -> plugin.getLogger().info("Made a backup: " + name));
                if (!made.isEmpty()) onMainThread(() -> whenDone.accept(made));
            } catch (IOException | RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "Couldn't make a backup. The files are still in the plugin's worlds/outgoing folder", e);
                onMainThread(() -> whenDone.accept(List.of()));
            }
        });
    }

    private void onMainThread(Runnable action) {
        if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, action);
    }
}
