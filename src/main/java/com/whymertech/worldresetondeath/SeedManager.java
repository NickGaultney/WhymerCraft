package com.whymertech.worldresetondeath;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
     * Returns the seed for a new run: the one chosen with /nextseed if there is one,
     * otherwise whatever the current mode gives.
     */
    public SeedChoice takeNextSeed() {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(seedFile);
        Long selected = parseSeed(config.getString("next.seed", ""));

        if (selected != null) {
            SeedChoice choice = new SeedChoice(selected, worldTypeFromName(config.getString("next.type", "")));
            config.set("next", null); // It's only for one run
            save(config);
            return choice;
        }
        if (isAlwaysRandom()) {
            return new SeedChoice(ThreadLocalRandom.current().nextLong(), WorldType.NORMAL);
        }
        return pickSeed();
    }

    /** Uses this seed for the next run only. */
    public void selectNextSeed(SeedChoice choice) {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(seedFile);
        config.set("next.seed", Long.toString(choice.seed()));
        config.set("next.type", choice.worldType().name());
        save(config);
    }

    /** Switches between a fully random seed every run and picking from the pool. Drops any selected seed. */
    public void setAlwaysRandom(boolean alwaysRandom) {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(seedFile);
        config.set("next", null);
        config.set("mode", alwaysRandom ? "random" : "pool");
        save(config);
    }

    private boolean isAlwaysRandom() {
        return "random".equalsIgnoreCase(YamlConfiguration.loadConfiguration(seedFile).getString("mode", "pool"));
    }

    /** Describes where the next run's seed will come from. */
    public String describeNextSeed() {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(seedFile);
        Long selected = parseSeed(config.getString("next.seed", ""));
        if (selected != null) {
            return "The next run will use seed " + selected + " (" + worldTypeFromName(config.getString("next.type", "")).name().toLowerCase(Locale.ROOT) + ").";
        }

        ConfigurationSection pool = config.getConfigurationSection("seeds");
        int poolSize = pool == null ? 0 : pool.getKeys(false).size();
        if (isAlwaysRandom() || poolSize == 0) {
            return "The next run will use a random seed.";
        }
        return "The next run will use a seed from the pool, which has " + poolSize + ".";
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

        save(seeds);
    }

    private void save(YamlConfiguration config) {
        try {
            config.save(seedFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save the seed file: " + e.getMessage());
        }
    }
}
