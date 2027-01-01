package com.whymertech.worldresetondeath.worlds;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import com.whymertech.worldresetondeath.SeedManager.SeedChoice;

/**
 * The folders of every world that has been played in. The server can only find the ones of the current run, because they
 * always have the same names. The others wait in the plugin's folder.
 */
public final class WorldStore {

    /** A world that isn't in use. */
    public record Saved(String id, WorldInfo info, Path folder) {}

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private final List<String> names;
    private final Function<String, Path> activeFolder;
    private final Path saved;
    private final Path outgoing;
    private final Path restored;
    private final Path backups;

    /** @param names the overworld first, and then the others that belong to it */
    WorldStore(Path folder, List<String> names, Function<String, Path> activeFolder) {
        this.names = names;
        this.activeFolder = activeFolder;
        this.saved = folder.resolve("saved");
        this.outgoing = folder.resolve("outgoing");
        this.restored = folder.resolve("restored");
        this.backups = folder.resolve("backups");
    }

    Path active(String name) {
        return activeFolder.apply(name);
    }

    WorldInfo activeInfo() {
        return WorldInfo.load(active(names.getFirst()));
    }

    /** Marks folders that don't say yet which world they are. */
    void mark(SeedChoice choice, int run) {
        for (String name : names) {
            if (Files.isDirectory(active(name)) && WorldInfo.load(active(name)) == null) WorldInfo.create(choice, run).save(active(name));
        }
    }

    // ---------------------------------------------------------------- Switching

    /**
     * Puts this world where the server looks for it, and the one that was there away. Nothing may be loaded. If the
     * server crashes halfway, doing it again finishes the job, because every folder knows which world it belongs to.
     *
     * @param mayReplace false in the middle of a run, when a world that someone asked to reset or restore stays as it is
     */
    void switchTo(SeedChoice choice, boolean mayReplace) throws IOException {
        String wanted = WorldInfo.idOf(choice);
        boolean replace = mayReplace && (isFreshRequested(wanted) || Files.isDirectory(restored.resolve(wanted)));
        for (String name : names) {
            Path folder = active(name);
            if (!Files.isDirectory(folder)) continue;
            WorldInfo info = WorldInfo.load(folder);
            String id = info == null ? "unknown" : WorldInfo.idOf(info.choice());
            if (id.equals(wanted) && !replace) continue;
            Path target = saved.resolve(id).resolve(name);
            if (Files.exists(target)) target = outgoing.resolve(newBackupName(id)).resolve(name); // Shouldn't happen, but never overwrite one
            move(folder, target);
        }
        if (mayReplace && isFreshRequested(wanted)) {
            retire(wanted);
            Files.delete(freshRequest(wanted));
        }
        putBackRestored();

        for (String name : names) {
            Path source = saved.resolve(wanted).resolve(name);
            if (!Files.isDirectory(active(name)) && Files.isDirectory(source)) move(source, active(name));
        }
        if (Files.isDirectory(saved.resolve(wanted)) && isEmpty(saved.resolve(wanted))) Files.delete(saved.resolve(wanted));
    }

    /** Starts a world all over the next time it's played. What was there becomes a backup. */
    void requestFresh(String id) throws IOException {
        Files.createDirectories(saved.getParent());
        Files.writeString(freshRequest(id), "");
    }

    private boolean isFreshRequested(String id) {
        return Files.exists(freshRequest(id));
    }

    private Path freshRequest(String id) {
        return saved.resolveSibling("fresh_" + id);
    }

    private String newBackupName(String id) {
        String name = id + "_" + LocalDateTime.now().format(TIME);
        String unique = name;
        for (int i = 2; Files.exists(outgoing.resolve(unique)) || Files.exists(backups.resolve(unique + ".zip")); i++) unique = name + "-" + i;
        return unique;
    }

    /** Sets a world that isn't in use aside. {@link #pack} turns it into a backup. */
    void retire(String id) throws IOException {
        if (Files.isDirectory(saved.resolve(id))) move(saved.resolve(id), outgoing.resolve(newBackupName(id)));
    }

    /** Replaces worlds with the ones that were unpacked from a backup, unless they're in use. */
    void putBackRestored() throws IOException {
        WorldInfo inUse = activeInfo();
        try (Stream<Path> waiting = list(restored)) {
            for (Path folder : waiting.toList()) {
                String id = folder.getFileName().toString();
                if (inUse != null && WorldInfo.idOf(inUse.choice()).equals(id)) continue;
                retire(id);
                Files.deleteIfExists(freshRequest(id));
                move(folder, saved.resolve(id));
            }
        }
    }

    List<Saved> savedWorlds() {
        List<Saved> worlds = new ArrayList<>();
        try (Stream<Path> folders = list(saved)) {
            for (Path folder : folders.toList()) {
                WorldInfo info = WorldInfo.load(folder.resolve(names.getFirst()));
                if (info != null) worlds.add(new Saved(folder.getFileName().toString(), info, folder));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Couldn't look in " + saved, e);
        }
        return worlds;
    }

    // ---------------------------------------------------------------- Backups

    /** Copies a world, so that it can be packed while the original is in use. The loaded ones have to be saved first. */
    void copyForBackup(String id) throws IOException {
        Path unfinished = saved.resolveSibling("copying");
        deleteFolder(unfinished);
        for (String name : names) {
            WorldInfo info = WorldInfo.load(active(name));
            Path source = info != null && WorldInfo.idOf(info.choice()).equals(id) ? active(name) : saved.resolve(id).resolve(name);
            if (Files.isDirectory(source)) copy(source, unfinished.resolve(name));
        }
        move(unfinished, outgoing.resolve(newBackupName(id)));
    }

    /** Turns everything that was set aside into backups. Takes a while, so it shouldn't run on the main thread. */
    synchronized List<String> pack() throws IOException {
        List<String> made = new ArrayList<>();
        try (Stream<Path> waiting = list(outgoing)) {
            for (Path folder : waiting.toList()) {
                Files.createDirectories(backups);
                Path unfinished = backups.resolve(folder.getFileName() + ".zip.tmp");
                zip(folder, unfinished);
                Files.move(unfinished, backups.resolve(folder.getFileName() + ".zip"), StandardCopyOption.REPLACE_EXISTING);
                deleteFolder(folder);
                made.add(folder.getFileName().toString());
            }
        }
        return made;
    }

    /** Newest first. */
    List<Path> backups() {
        try (Stream<Path> files = list(backups)) {
            return files.filter(file -> file.getFileName().toString().endsWith(".zip"))
                .sorted(Comparator.comparing(WorldStore::timeOf).reversed()).toList();
        } catch (IOException e) {
            throw new IllegalStateException("Couldn't look in " + backups, e);
        }
    }

    /** Backups are called after their world and the time. */
    static String worldOf(Path backup) {
        String name = nameOf(backup);
        return name.contains("_") ? name.substring(0, name.indexOf('_')) : name;
    }

    private static String timeOf(Path backup) {
        String name = nameOf(backup);
        return name.substring(name.indexOf('_') + 1);
    }

    static String nameOf(Path backup) {
        String name = backup.getFileName().toString();
        return name.substring(0, name.length() - ".zip".length());
    }

    /** Unpacks a backup next to the worlds. It can run on any thread. {@link #putBackRestored} or the next run puts it in place. */
    synchronized void unpack(Path backup) throws IOException {
        Path unfinished = restored.resolveSibling("unpacking");
        deleteFolder(unfinished);
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(backup))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                Path file = unfinished.resolve(entry.getName()).normalize();
                if (!file.startsWith(unfinished)) throw new IOException("It contains a file that belongs somewhere else");
                if (entry.isDirectory()) continue;
                Files.createDirectories(file.getParent());
                Files.copy(in, file);
            }
        }
        if (WorldInfo.load(unfinished.resolve(names.getFirst())) == null) throw new IOException("There's no world in it");
        Path target = restored.resolve(worldOf(backup));
        deleteFolder(target);
        move(unfinished, target);
    }

    // ---------------------------------------------------------------- Files

    private static Stream<Path> list(Path folder) throws IOException {
        return Files.isDirectory(folder) ? Files.list(folder) : Stream.empty();
    }

    private static boolean isEmpty(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.findAny().isEmpty();
        }
    }

    private static void zip(Path folder, Path target) throws IOException {
        try (OutputStream file = Files.newOutputStream(target); ZipOutputStream out = new ZipOutputStream(file); Stream<Path> files = Files.walk(folder)) {
            for (Path source : files.filter(Files::isRegularFile).toList()) {
                out.putNextEntry(new ZipEntry(folder.relativize(source).toString().replace('\\', '/')));
                Files.copy(source, out);
                out.closeEntry();
            }
        }
    }

    private static void copy(Path folder, Path target) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path source : files.toList()) {
                Path copy = target.resolve(folder.relativize(source).toString());
                if (Files.isDirectory(source)) {
                    Files.createDirectories(copy);
                    continue;
                }
                try (InputStream in = Files.newInputStream(source)) {
                    Files.copy(in, copy);
                }
            }
        }
    }

    /** The plugin's folder may be on another disk, where a folder can't simply be moved to. */
    private static void move(Path folder, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        try {
            Files.move(folder, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            if (Files.exists(target)) throw e;
            Path unfinished = target.resolveSibling(target.getFileName() + ".moving");
            deleteFolder(unfinished);
            copy(folder, unfinished);
            Files.move(unfinished, target);
            deleteFolder(folder);
        }
    }

    static void deleteFolder(Path folder) throws IOException {
        if (!Files.exists(folder)) return;
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path visited, IOException e) throws IOException {
                if (e != null) throw e;
                Files.delete(visited);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
