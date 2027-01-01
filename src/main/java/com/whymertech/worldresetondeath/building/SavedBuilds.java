package com.whymertech.worldresetondeath.building;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.Plugin;

/** Everyone's blueprints. They're kept outside the world, because that's deleted after every run. */
public class SavedBuilds {

    public static final int SLOTS = 9;

    private final Plugin plugin;
    private final File folder;
    private final Map<UUID, SavedBuild[]> loaded = new HashMap<>();

    public SavedBuilds(Plugin plugin) {
        this.plugin = plugin;
        this.folder = new File(plugin.getDataFolder(), "blueprints");
    }

    private File file(UUID player) {
        return new File(folder, player + ".yml");
    }

    /** One for each slot, null if it's empty. */
    public SavedBuild[] of(Player player) {
        return loaded.computeIfAbsent(player.getUniqueId(), this::load);
    }

    private SavedBuild[] load(UUID player) {
        SavedBuild[] builds = new SavedBuild[SLOTS];
        File file = file(player);
        if (!file.exists()) return builds;
        YamlConfiguration saved = new YamlConfiguration();
        try {
            saved.load(file);
            for (int slot = 0; slot < SLOTS; slot++) {
                if (saved.isConfigurationSection("slot" + slot)) builds[slot] = SavedBuild.readFrom(saved.getConfigurationSection("slot" + slot));
            }
        } catch (IOException | InvalidConfigurationException | RuntimeException e) {
            // Set aside, because the next one they save would wipe out the rest
            File damaged = new File(folder, player + "_damaged_" + System.currentTimeMillis() + ".yml");
            file.renameTo(damaged);
            plugin.getLogger().severe("Couldn't read the blueprints in " + file.getName() + ", so they were moved to " + damaged.getName() + ": " + e.getMessage());
        }
        return builds;
    }

    /** Puts a blueprint in a slot, or empties it if the blueprint is null. Returns whether that worked. */
    public boolean set(Player player, int slot, SavedBuild build) {
        SavedBuild[] builds = of(player);
        SavedBuild before = builds[slot];
        builds[slot] = build;

        YamlConfiguration saved = new YamlConfiguration();
        saved.set("player", player.getName());
        for (int i = 0; i < SLOTS; i++) {
            if (builds[i] != null) builds[i].writeTo(saved.createSection("slot" + i));
        }
        try {
            folder.mkdirs();
            File unfinished = new File(folder, player.getUniqueId() + ".yml.tmp");
            saved.save(unfinished);
            Files.move(unfinished.toPath(), file(player.getUniqueId()).toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save blueprints: " + e.getMessage());
            builds[slot] = before;
            return false;
        }
    }

    void forget(Player player) {
        loaded.remove(player.getUniqueId());
    }
}
