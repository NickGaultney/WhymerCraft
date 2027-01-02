package com.whymertech.worldresetondeath.worlds;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import org.bukkit.Chunk;
import org.bukkit.util.BoundingBox;

/** What players have changed in one world. It's saved in the folder of that world, so that it goes wherever that goes. */
final class WorldRecord {

    /** A natural block that's gone. The extra is for what the block itself doesn't say, like the mob in a spawner. */
    record Dug(String block, String extra, boolean bySky, boolean byCave) {}

    /** A natural chest that has been opened or broken. */
    record Loot(String block, String table) {}

    /** Something else that comes back once, at an exact place: a chest minecart, a monster or an item frame. */
    record Thing(String what, String detail, double x, double y, double z) {}

    private static final int VERSION = 1;
    private static final int ENOUGH_TO_MATTER = 16;

    final Map<Long, Dug> dug = new HashMap<>();
    /** Where players asked to keep what they dug out. These are still in the other list, or nobody would know which ores were there. */
    final Set<Long> kept = new HashSet<>();
    /** By chunk. */
    final Map<Long, Map<Long, Kind>> placed = new HashMap<>();
    final Map<Long, Map<Long, Loot>> loot = new HashMap<>();
    final Map<Long, List<Thing>> things = new HashMap<>();

    /**
     * What should come back in this run, by chunk. They stay listed until the next run, even when it's done: if the
     * server crashes before the chunk is saved, it has to be done again.
     */
    final Map<Long, Map<Long, Dug>> growing = new HashMap<>();
    final Set<Long> done = new HashSet<>();
    private boolean changed = false;

    void change() {
        changed = true;
    }

    // ---------------------------------------------------------------- Changes

    Kind kindAt(long cell) {
        Map<Long, Kind> chunk = placed.get(Cells.chunk(cell));
        return chunk == null ? null : chunk.get(cell);
    }

    void place(long cell, Kind kind) {
        placed.computeIfAbsent(Cells.chunk(cell), key -> new HashMap<>()).put(cell, kind);
        changed = true;
    }

    /** Returns whether there was something that wasn't natural. */
    boolean unplace(long cell) {
        Map<Long, Kind> chunk = placed.get(Cells.chunk(cell));
        if (chunk == null || chunk.remove(cell) == null) return false;
        if (chunk.isEmpty()) placed.remove(Cells.chunk(cell));
        changed = true;
        return true;
    }

    void dig(long cell, Dug block) {
        if (dug.putIfAbsent(cell, block) == null) changed = true;
    }

    void addLoot(long cell, Loot found) {
        loot.computeIfAbsent(Cells.chunk(cell), key -> new HashMap<>()).put(cell, found);
        changed = true;
    }

    /** Only once for the same thing at the same place. */
    void addThing(Thing thing) {
        long chunk = Chunk.getChunkKey((int) Math.floor(thing.x()) >> 4, (int) Math.floor(thing.z()) >> 4);
        List<Thing> there = things.computeIfAbsent(chunk, key -> new ArrayList<>());
        if (there.contains(thing)) return;
        there.add(thing);
        changed = true;
    }

    /** Whether something in here was placed or mined. */
    boolean isTouched(BoundingBox box) {
        for (int x = (int) box.getMinX() >> 4; x <= (int) box.getMaxX() >> 4; x++) {
            for (int z = (int) box.getMinZ() >> 4; z <= (int) box.getMaxZ() >> 4; z++) {
                if (placed.getOrDefault(Chunk.getChunkKey(x, z), Map.of()).keySet().stream().anyMatch(cell -> isIn(box, cell))) return true;
            }
        }
        return dug.keySet().stream().anyMatch(cell -> isIn(box, cell));
    }

    private static boolean isIn(BoundingBox box, long cell) {
        return box.contains(Cells.x(cell) + 0.5, Cells.y(cell) + 0.5, Cells.z(cell) + 0.5);
    }

    /** A few torches or a pillar of dirt isn't a base. */
    boolean isBuiltUp(long chunk) {
        int count = 0;
        for (Kind kind : placed.getOrDefault(chunk, Map.of()).values()) {
            if (kind == Kind.HOME) return true;
            if (kind != Kind.GROWN && ++count >= ENOUGH_TO_MATTER) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- A new run

    /** Decides what comes back. Whatever was still waiting in places nobody has been since is looked at again. */
    void startRun() {
        growing.forEach((chunk, blocks) -> {
            if (!done.contains(chunk)) blocks.forEach(dug::putIfAbsent);
        });
        growing.clear();
        done.clear();

        Map<Long, Regrowth.Hole> holes = new HashMap<>();
        dug.forEach((cell, block) -> holes.put(cell, new Regrowth.Hole(Resources.isOre(block.block()), block.bySky(), block.byCave())));
        Map<Long, Kind> allPlaced = new HashMap<>();
        placed.values().forEach(allPlaced::putAll);

        for (long cell : Regrowth.plan(holes, allPlaced, kept)) {
            growing.computeIfAbsent(Cells.chunk(cell), key -> new HashMap<>()).put(cell, dug.remove(cell));
        }
        changed = true;
    }

    // ---------------------------------------------------------------- Saving

    static WorldRecord load(Path file) throws IOException {
        WorldRecord record = new WorldRecord();
        if (!Files.exists(file)) return record;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            int version = in.readInt();
            if (version != VERSION) throw new IOException("unknown version " + version);
            String[] texts = new String[in.readInt()];
            for (int i = 0; i < texts.length; i++) texts[i] = in.readUTF();

            readDug(in, texts, record.dug);
            for (int i = in.readInt(); i > 0; i--) {
                long cell = in.readLong();
                record.place(cell, Kind.values()[in.readByte()]);
            }
            for (int i = in.readInt(); i > 0; i--) record.addLoot(in.readLong(), new Loot(texts[in.readInt()], texts[in.readInt()]));
            for (int i = in.readInt(); i > 0; i--) {
                record.addThing(new Thing(texts[in.readInt()], texts[in.readInt()], in.readDouble(), in.readDouble(), in.readDouble()));
            }
            Map<Long, Dug> growing = new HashMap<>();
            readDug(in, texts, growing);
            growing.forEach((cell, block) -> record.growing.computeIfAbsent(Cells.chunk(cell), key -> new HashMap<>()).put(cell, block));
            for (int i = in.readInt(); i > 0; i--) record.done.add(in.readLong());
            readKept(in, record);
        }
        record.changed = false;
        return record;
    }

    /** Files from before this was added end here. It has the same version, so that an older plugin can still read the rest. */
    private static void readKept(DataInputStream in, WorldRecord record) throws IOException {
        int count;
        try {
            count = in.readInt();
        } catch (EOFException e) {
            return;
        }
        for (int i = count; i > 0; i--) record.kept.add(in.readLong());
    }

    private static void readDug(DataInputStream in, String[] texts, Map<Long, Dug> blocks) throws IOException {
        for (int i = in.readInt(); i > 0; i--) {
            long cell = in.readLong();
            String block = texts[in.readInt()];
            String extra = texts[in.readInt()];
            int flags = in.readByte();
            blocks.put(cell, new Dug(block, extra.isEmpty() ? null : extra, (flags & 1) != 0, (flags & 2) != 0));
        }
    }

    /** Returns null if nothing has changed since the last time. */
    byte[] toBytesIfChanged() {
        if (!changed) return null;
        changed = false;

        Map<String, Integer> texts = new LinkedHashMap<>();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try {
            DataOutputStream out = new DataOutputStream(body);
            writeDug(out, texts, dug);
            out.writeInt(placed.values().stream().mapToInt(Map::size).sum());
            for (Map<Long, Kind> chunk : placed.values()) {
                for (var block : chunk.entrySet()) {
                    out.writeLong(block.getKey());
                    out.writeByte(block.getValue().ordinal());
                }
            }
            out.writeInt(loot.values().stream().mapToInt(Map::size).sum());
            for (Map<Long, Loot> chunk : loot.values()) {
                for (var found : chunk.entrySet()) {
                    out.writeLong(found.getKey());
                    out.writeInt(index(texts, found.getValue().block()));
                    out.writeInt(index(texts, found.getValue().table()));
                }
            }
            out.writeInt(things.values().stream().mapToInt(List::size).sum());
            for (List<Thing> chunk : things.values()) {
                for (Thing thing : chunk) {
                    out.writeInt(index(texts, thing.what()));
                    out.writeInt(index(texts, thing.detail()));
                    out.writeDouble(thing.x());
                    out.writeDouble(thing.y());
                    out.writeDouble(thing.z());
                }
            }
            Map<Long, Dug> allGrowing = new HashMap<>();
            growing.values().forEach(allGrowing::putAll);
            writeDug(out, texts, allGrowing);
            out.writeInt(done.size());
            for (long chunk : done) out.writeLong(chunk);
            out.writeInt(kept.size());
            for (long cell : kept) out.writeLong(cell);

            DataOutputStream start = new DataOutputStream(all);
            start.writeInt(VERSION);
            start.writeInt(texts.size());
            for (String text : texts.keySet()) start.writeUTF(text);
            body.writeTo(all);
        } catch (IOException e) {
            throw new IllegalStateException(e); // Writing to memory doesn't fail
        }
        return all.toByteArray();
    }

    private static void writeDug(DataOutputStream out, Map<String, Integer> texts, Map<Long, Dug> blocks) throws IOException {
        out.writeInt(blocks.size());
        for (var entry : blocks.entrySet()) {
            Dug block = entry.getValue();
            out.writeLong(entry.getKey());
            out.writeInt(index(texts, block.block()));
            out.writeInt(index(texts, block.extra() == null ? "" : block.extra()));
            out.writeByte((block.bySky() ? 1 : 0) | (block.byCave() ? 2 : 0));
        }
    }

    private static int index(Map<String, Integer> texts, String text) {
        return texts.computeIfAbsent(text, key -> texts.size());
    }

    /** Written to a second file first, so that a crash halfway through can't damage the real one. */
    static void write(Path file, byte[] bytes) throws IOException {
        Path unfinished = file.resolveSibling(file.getFileName() + ".tmp");
        try (GZIPOutputStream out = new GZIPOutputStream(Files.newOutputStream(unfinished))) {
            out.write(bytes);
        }
        Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
