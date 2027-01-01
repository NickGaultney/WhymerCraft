package com.whymertech.worldresetondeath;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.WorldType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public class SeedManager {

    /** A seed and the kind of world to generate from it. */
    public record SeedChoice(long seed, WorldType worldType) {}

    private final File seedFile;
    private final Plugin plugin;

    public SeedManager(Plugin plugin) {
        this.plugin = plugin;
        this.seedFile = new File(plugin.getDataFolder(), "seedFile.yml");
    }

    /**
     * Picks a random seed from the pool. Entries that aren't valid seeds are skipped,
     * and an empty pool gives a completely random seed, so this always returns something usable.
     */
    public SeedChoice pickSeed() {
        ConfigurationSection pool = YamlConfiguration.loadConfiguration(seedFile).getConfigurationSection("seeds");
        List<SeedChoice> choices = new ArrayList<>();

        if (pool != null) {
            for (String key : pool.getKeys(false)) {
                Long seed = parseSeed(key);
                if (seed == null) {
                    plugin.getLogger().warning("Skipping invalid seed in seedFile.yml: " + key);
                    continue;
                }
                choices.add(new SeedChoice(seed, worldTypeFromName(pool.getString(key + ".name", ""))));
            }
        }

        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (choices.isEmpty()) {
            return new SeedChoice(random.nextLong(), WorldType.NORMAL);
        }
        return choices.get(random.nextInt(choices.size()));
    }

    /** Returns the seed as a number, or null if it isn't one. */
    public static Long parseSeed(String seed) {
        try {
            return Long.parseLong(seed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Names can start with a world type, e.g. "amplified:Big Mountains". Anything else is a normal world. */
    public static WorldType worldTypeFromName(String name) {
        String prefix = name.split(":")[0];
        for (WorldType type : WorldType.values()) {
            if (prefix.equalsIgnoreCase(type.name())) {
                return type;
            }
        }
        return WorldType.NORMAL;
    }

    public void addSeed(String name, long seed) {
        YamlConfiguration seeds = YamlConfiguration.loadConfiguration(seedFile);
        seeds.set("seeds." + seed + ".name", name);

        try {
            seeds.save(seedFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to add seed to seed file: " + e.getMessage());
        }
    }
}
