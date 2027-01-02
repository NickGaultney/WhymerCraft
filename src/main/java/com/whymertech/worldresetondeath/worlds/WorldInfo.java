package com.whymertech.worldresetondeath.worlds;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.bukkit.WorldType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import com.whymertech.worldresetondeath.SeedManager;
import com.whymertech.worldresetondeath.SeedManager.SeedChoice;

/** A small file in each world's folder that says which world it is, and what the game has put there. */
public final class WorldInfo {

    private static final String FILE = "whymercraft.yml";

    private final YamlConfiguration yaml;

    private WorldInfo(YamlConfiguration yaml) {
        this.yaml = yaml;
    }

    /** @param run the first run in this world that everything is recorded for */
    static WorldInfo create(SeedChoice choice, int run) {
        WorldInfo info = new WorldInfo(new YamlConfiguration());
        info.yaml.set("seed", Long.toString(choice.seed()));
        info.yaml.set("type", choice.worldType().name());
        info.yaml.set("since", run);
        info.yaml.set("run", run);
        info.yaml.set("dragon", run);
        return info;
    }

    /** Returns null if there isn't one, which means that the world is from before worlds were kept. */
    static WorldInfo load(Path worldFolder) {
        Path file = worldFolder.resolve(FILE);
        if (!Files.isRegularFile(file)) return null;
        WorldInfo info = new WorldInfo(YamlConfiguration.loadConfiguration(file.toFile()));
        return SeedManager.parseSeed(info.yaml.getString("seed", "")) == null ? null : info;
    }

    void save(Path worldFolder) {
        try {
            yaml.save(worldFolder.resolve(FILE).toFile());
        } catch (IOException e) {
            throw new IllegalStateException("Couldn't save " + FILE + " in " + worldFolder, e);
        }
    }

    public SeedChoice choice() {
        return new SeedChoice(SeedManager.parseSeed(yaml.getString("seed")), SeedManager.worldTypeFromName(yaml.getString("type", "")));
    }

    /** What a world's folder and its backups are called. */
    static String idOf(SeedChoice choice) {
        return choice.seed() + (choice.worldType() == WorldType.NORMAL ? "" : "-" + choice.worldType().name().toLowerCase(Locale.ROOT));
    }

    // ---------------------------------------------------------------- Runs

    /** The first run that everything is recorded for. Chunks that were never marked are from then. */
    int since() {
        return yaml.getInt("since");
    }

    /** The run that the world was last prepared for. */
    public int run() {
        return yaml.getInt("run");
    }

    void setRun(int run) {
        yaml.set("run", run);
    }

    /** The run that the dragon was last brought back for. */
    int dragonRun() {
        return yaml.getInt("dragon");
    }

    void setDragonRun(int run) {
        yaml.set("dragon", run);
    }

    /** A world that was played in before anything was recorded. Nobody knows which blocks in it are natural. */
    boolean isOld() {
        return yaml.getBoolean("old");
    }

    void setOld(List<Long> builtChunks) {
        yaml.set("old", true);
        yaml.set("built", builtChunks);
    }

    /** Where players had built before that, as chunks. */
    List<Long> builtBefore() {
        return yaml.getLongList("built");
    }

    // ---------------------------------------------------------------- What the game has put there

    /** The position of something, or an empty list. */
    public List<Integer> getPosition(String name) {
        return yaml.getIntegerList("places." + name);
    }

    public void setPosition(String name, List<Integer> position) {
        yaml.set("places." + name, position);
    }

    /** How many relics were won in this world. */
    public int countRelics() {
        ConfigurationSection relics = yaml.getConfigurationSection("relics");
        return relics == null ? 0 : relics.getKeys(false).size();
    }

    public YamlConfiguration yaml() {
        return yaml;
    }
}
