package com.whymertech.worldresetondeath.bosses;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;

/** How far the boss fights of a run have come, and what has to be repaired after it. It's saved along with the world. */
final class BossRecord {

    private static final String FILE = "whymercraft-bosses.yml";

    private final File file;
    private final YamlConfiguration yaml;

    BossRecord(Path folder) {
        this.file = folder.resolve(FILE).toFile();
        this.yaml = YamlConfiguration.loadConfiguration(file);
    }

    YamlConfiguration yaml() {
        return yaml;
    }

    int run() {
        return yaml.getInt("run");
    }

    void startRun(int run) {
        yaml.getKeys(false).forEach(key -> yaml.set(key, null));
        yaml.set("run", run);
        save();
    }

    void set(String path, Object value) {
        yaml.set(path, value);
        save();
    }

    void save() {
        try {
            yaml.save(file);
        } catch (IOException e) {
            Bukkit.getLogger().log(Level.SEVERE, "Couldn't save " + file, e);
        }
    }
}
