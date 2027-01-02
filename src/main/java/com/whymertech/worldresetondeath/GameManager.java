package com.whymertech.worldresetondeath;

import com.whymertech.worldresetondeath.training.Training;
import org.bukkit.OfflinePlayer;
import org.bukkit.*;
import org.bukkit.advancement.Advancement;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import com.whymertech.worldresetondeath.roles.AdventurerRole;
import com.whymertech.worldresetondeath.roles.ArcherRole;
import com.whymertech.worldresetondeath.roles.BlackSmithRole;
import com.whymertech.worldresetondeath.roles.DrownedRole;
import com.whymertech.worldresetondeath.roles.EnchanterRole;
import com.whymertech.worldresetondeath.roles.FarmerRole;
import com.whymertech.worldresetondeath.roles.FisherManRole;
import com.whymertech.worldresetondeath.roles.GenericRole;
import com.whymertech.worldresetondeath.roles.MinerRole;
import com.whymertech.worldresetondeath.roles.Role;
import com.whymertech.worldresetondeath.roles.RogueRole;
import com.whymertech.worldresetondeath.roles.TheHatRole;
import com.whymertech.worldresetondeath.roles.UndeadRole;
import com.whymertech.worldresetondeath.roles.BarbarianRole;
import com.whymertech.worldresetondeath.roles.MadScientistRole;
import com.whymertech.worldresetondeath.roles.BloodMedicRole;
import com.whymertech.worldresetondeath.roles.ScoutRole;
import com.whymertech.worldresetondeath.roles.TrailBlazerRole;
import com.whymertech.worldresetondeath.roles.TrapperRole;
import com.whymertech.worldresetondeath.roles.GluttonRole;
import com.whymertech.worldresetondeath.roles.BuilderRole;
import com.whymertech.worldresetondeath.trials.TrialDifficulty;
import com.whymertech.worldresetondeath.worlds.KeptResources;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Predicate;

public class GameManager {

    public static final String WORLD_NAME = "world";
    public static final String NETHER_WORLD_NAME = WORLD_NAME + "_nether";
    public static final String END_WORLD_NAME = WORLD_NAME + "_the_end";
    public static final String LOBBY_WORLD_NAME = "lobby";
    /** Every role a player can pick, as typed after /role. */
    public static final List<String> ROLE_NAMES = List.of("Drowned", "TheHat", "Adventurer", "Farmer", "Miner", "Rogue", "Archer", "Fisherman", "Blacksmith", "Enchanter", "Undead",
        "Barbarian", "MadScientist", "BloodMedic", "Scout", "TrailBlazer", "Trapper", "Glutton", "Builder");
    private static final long TICKS_PER_DAY = 24000;
    /** The time of day when the sun is gone. */
    private static final long SUNSET = 13000;
    public static final long RECREATE_DELAY = 100L; // 5 second delay

    /** One line of the game history. Fields that were never recorded are null. */
    public record GameRecord(int number, String seed, String worldType, String objective, String started, String result, List<String> players) {}

    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private Consumer<Map<Material, Integer>> otherResources = total -> {};
    private Predicate<Player> duelCheck = player -> false;
    private final Plugin plugin;
    private final SeedManager seedManager;
    private final ObjectiveManager objectiveManager;

    // game_log.yml is read once at startup. After that this copy is the source of truth,
    // and it's written back to disk whenever something in it changes.
    private final File gameLogFile;
    private final YamlConfiguration gameLog;

    // Roles are looked up on every player movement, so they're kept in memory.
    private final Map<UUID, Role> roleCache = new HashMap<>();

    private final Set<UUID> deadPlayers = new HashSet<>();
    private int gameNumber;
    private boolean resetting = false;
    private Runnable beforeClosing = () -> {};
    private boolean resetFailed = false;
    public double mobMultiplier = 1.0;
    /** How much stronger mobs get when a player dies. */
    public static final double MULTIPLIER_PER_DEATH = 0.25;
    private static final int DEATHS_PER_STAGE = 2;

    private boolean staged = false;
    private final List<Material> clearedObjectives = new ArrayList<>();
    private final List<Curse> curses = new ArrayList<>();
    public Material objectiveMaterial;
    private final Set<UUID> arenaFighters = new HashSet<>();
    private Training training;
    private HomeBase homeBase;
    private final WorldKeeper worlds;

    public GameManager(Plugin plugin) {
        this.plugin = plugin;
        this.seedManager = new SeedManager(plugin);
        this.objectiveManager = new ObjectiveManager(plugin, this);
        this.gameLogFile = new File(plugin.getDataFolder(), "game_log.yml");
        this.gameLog = readGameLog();

        this.worlds = new WorldKeeper(plugin, List.of(WORLD_NAME, NETHER_WORLD_NAME, END_WORLD_NAME), GameManager::worldPath);

        loadCurrentGame();
        loadWorld();
        recordMissingSeed();
    }

    // ---------------------------------------------------------------- Saved state

    /**
     * Reads the log of every game played. If the file is damaged it's set aside rather than
     * treated as empty, because the next save would then wipe out the history.
     */
    private YamlConfiguration readGameLog() {
        YamlConfiguration log = new YamlConfiguration();
        if (!gameLogFile.exists()) return log;

        try {
            log.load(gameLogFile);
            return log;
        } catch (InvalidConfigurationException e) {
            Path backup = gameLogFile.toPath().resolveSibling("game_log_damaged_" + System.currentTimeMillis() + ".yml");
            try {
                Files.move(gameLogFile.toPath(), backup);
            } catch (IOException moveFailed) {
                throw new IllegalStateException("game_log.yml is damaged and couldn't be set aside", moveFailed);
            }
            plugin.getLogger().severe("game_log.yml is damaged, so a new one was started. The old one is now " + backup.getFileName());
            return new YamlConfiguration();
        } catch (IOException e) {
            throw new IllegalStateException("Couldn't read game_log.yml", e);
        }
    }

    /** Runs started before seeds were logged can still get theirs from the loaded world. */
    private void recordMissingSeed() {
        World world = Bukkit.getWorld(WORLD_NAME);
        if (gameNumber > 0 && world != null && !gameLog.contains(gamePath("seed"))) {
            gameLog.set(gamePath("seed"), Long.toString(world.getSeed()));
            saveGameLog();
        }
    }

    private void loadCurrentGame() {
        gameNumber = gameLog.getInt("current_game.number", 0);
        mobMultiplier = gameLog.getDouble(gamePath("mobMultiplier"), 1.0);

        for (String uuid : gameLog.getStringList(gamePath("deadPlayers"))) {
            deadPlayers.add(UUID.fromString(uuid));
        }

        staged = gameLog.getBoolean(gamePath("staged"), false);
        for (String objective : gameLog.getStringList(gamePath("cleared"))) {
            clearedObjectives.add(Material.matchMaterial(objective));
        }
        loadObjective();
        for (String curse : gameLog.getStringList(gamePath("curses"))) {
            curses.add(Curse.valueOf(curse));
        }
        if (!gameLog.contains("stages")) {
            setStagesEnabled(true); // Also covers a run from before this was added, if nobody has joined it
        }
        if (!gameLog.contains("hardBosses")) setHardBosses(true);
    }

    private void loadObjective() {
        String stored = gameLog.getString("current_game.objective");
        objectiveMaterial = stored == null ? null : objectiveManager.getMaterialFromString(stored);
        boolean isRetired = stored != null && objectiveMaterial == null;
        if (objectiveMaterial == null) {
            objectiveMaterial = isRetired ? replaceObjective(stored) : objectiveManager.selectRandomObjective();
            gameLog.set("current_game.objective", objectiveMaterial.getKey().toString());
            if (isRetired) gameLog.set(gamePath("objective"), objectiveMaterial.getKey().toString());
            saveGameLog();
        }
        objectiveManager.loadChest(gameLog.getString("current_game.chest"));
        if (isRetired) objectiveManager.replaceObjectiveBook();
    }

    /** For a run that started when there was an objective that doesn't exist anymore. */
    private Material replaceObjective(String retired) {
        if (retired.equals(Material.ELYTRA.getKey().toString()) && !clearedObjectives.contains(Material.DRAGON_EGG)) return Material.DRAGON_EGG;
        Material next = staged ? Stages.nextObjective(clearedObjectives) : null;
        return next != null ? next : objectiveManager.selectRandomObjective();
    }

    private String gamePath(String path) {
        return "games.game_" + gameNumber + "." + path;
    }

    private String playerPath(UUID uuid, String path) {
        return gamePath("players." + uuid + "." + path);
    }

    private void saveGameLog() {
        try {
            // Written to a second file first, so a crash halfway through can't damage the real one
            File unfinished = new File(plugin.getDataFolder(), "game_log.yml.tmp");
            gameLog.save(unfinished);
            Files.move(unfinished.toPath(), gameLogFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save game log file: " + e.getMessage());
        }
    }

    public void saveChest(String contents) {
        gameLog.set("current_game.chest", contents);
        saveGameLog();
    }

    private void logResult(String result) {
        if (gameNumber == 0) return;
        gameLog.set(gamePath("ended"), LocalDateTime.now().format(LOG_TIME));
        gameLog.set(gamePath("result"), describeResult(result));
    }

    private String describeResult(String result) {
        int cleared = clearedObjectives.size();
        if (cleared == 0) return result;
        if (cleared >= Stages.STAGES_TO_WIN) return "Won with " + cleared + " objectives cleared";
        return result + " after clearing " + cleared + (cleared == 1 ? " objective" : " objectives");
    }

    /** Every game played so far, newest first. */
    public List<GameRecord> getGameHistory() {
        List<GameRecord> history = new ArrayList<>();
        for (int number = gameNumber; number > 0; number--) {
            String path = "games.game_" + number + ".";
            if (!gameLog.contains("games.game_" + number)) continue;

            List<String> players = new ArrayList<>();
            var playerSection = gameLog.getConfigurationSection(path + "players");
            if (playerSection != null) {
                for (String key : playerSection.getKeys(false)) {
                    // Logs from before the 26.4.1 update used the name as the key
                    players.add(playerSection.getString(key + ".name", key));
                }
            }
            history.add(new GameRecord(number, gameLog.getString(path + "seed"), gameLog.getString(path + "worldType"),
                gameLog.getString(path + "objective"), gameLog.getString(path + "started"), gameLog.getString(path + "result"), players));
        }
        return history;
    }

    /** A run that someone took part in. The result is null while it's still going, and old runs may not have a role. */
    public record PlayedRun(String role, String result) {
        public boolean isWon() {
            return result != null && result.startsWith("Won");
        }

        /** Whether the run ended because this player died. */
        public boolean isEndedBy(Player player) {
            return result != null && result.startsWith("Lost when " + player.getName() + " died");
        }
    }

    public List<PlayedRun> getRunsOf(Player player) {
        List<PlayedRun> runs = new ArrayList<>();
        for (int number = 1; number <= gameNumber; number++) {
            String run = "games.game_" + number + ".";
            // Logs from before the 26.4.1 update used the name as the key
            for (String key : List.of(player.getUniqueId().toString(), player.getName())) {
                if (!gameLog.getBoolean(run + "players." + key + ".joined")) continue;
                runs.add(new PlayedRun(gameLog.getString(run + "players." + key + ".role"), gameLog.getString(run + "result")));
                break;
            }
        }
        return runs;
    }

    private void startNewGame(SeedManager.SeedChoice seed) {
        gameNumber++;
        mobMultiplier = 1.0;
        staged = areStagesEnabled();
        clearedObjectives.clear();
        curses.clear();
        objectiveMaterial = staged ? Stages.nextObjective(clearedObjectives) : objectiveManager.selectRandomObjective();
        deadPlayers.clear();
        roleCache.clear();
        arenaFighters.clear();
        homeBase = null;

        String objective = objectiveMaterial.getKey().toString();
        gameLog.set("current_game.number", gameNumber);
        gameLog.set("current_game.objective", objective);
        gameLog.set(gamePath("number"), gameNumber);
        gameLog.set(gamePath("id"), ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE));
        gameLog.set(gamePath("seed"), Long.toString(seed.seed()));
        gameLog.set(gamePath("worldType"), seed.worldType().name());
        gameLog.set(gamePath("started"), LocalDateTime.now().format(LOG_TIME));
        gameLog.set(gamePath("mobMultiplier"), mobMultiplier);
        gameLog.set(gamePath("objective"), objective);
        gameLog.set(gamePath("revive"), isReviveEnabledForNewRuns());
        gameLog.set(gamePath("staged"), staged);
        for (Handicap handicap : Handicap.values()) {
            gameLog.set(gamePath("handicaps." + handicap.key()), getHandicapNightsForNewRuns(handicap));
        }
        gameLog.set(gamePath("handicaps.base"), getHomeBasePotionsForNewRuns());
        gameLog.set(gamePath("relicLimit"), getRelicLimitForNewRuns());
        gameLog.set(gamePath("hardBosses"), areBossesHardForNewRuns());

        objectiveManager.resetGlobalInventory(); // Also saves the game log
    }

    // ---------------------------------------------------------------- Players

    /** Whether dead players can be revived in the current run. */
    public boolean isReviveEnabled() {
        return gameLog.getBoolean(gamePath("revive"), true);
    }

    /**
     * Turns reviving on or off for every new run, and for the current one if nobody has joined it yet.
     *
     * @return whether it applies to the current run
     */
    public boolean setReviveEnabled(boolean enabled) {
        gameLog.set("revive", enabled);
        boolean appliesNow = gameNumber > 0 && countJoinedPlayers() == 0;
        if (appliesNow) {
            gameLog.set(gamePath("revive"), enabled);
        }
        saveGameLog();
        return appliesNow;
    }

    /** Whether new runs allow reviving. */
    public boolean isReviveEnabledForNewRuns() {
        return gameLog.getBoolean("revive", true);
    }

    // ---------------------------------------------------------------- Handicaps

    /** For how many nights of the current run this handicap helps, or 0 if it's off. */
    public int getHandicapNights(Handicap handicap) {
        return readNights(gamePath("handicaps." + handicap.key()));
    }

    public int getHandicapNightsForNewRuns(Handicap handicap) {
        return readNights("handicaps." + handicap.key());
    }

    /** They used to be only on or off. */
    private int readNights(String path) {
        return gameLog.isBoolean(path) ? (gameLog.getBoolean(path) ? Handicap.DEFAULT_NIGHTS : 0) : gameLog.getInt(path, 0);
    }

    /** What this handicap does in the current run. */
    public String describe(Handicap handicap) {
        return handicap.title() + ": " + handicap.description(getHandicapNights(handicap));
    }

    /**
     * Changes a handicap for every new run, and for the current one if nobody has joined it yet.
     *
     * @param nights how long it helps, or 0 to turn it off
     *
     * @return whether it applies to the current run
     */
    public boolean setHandicap(Handicap handicap, int nights) {
        gameLog.set("handicaps." + handicap.key(), nights);
        boolean appliesNow = gameNumber > 0 && countJoinedPlayers() == 0;
        if (appliesNow) {
            gameLog.set(gamePath("handicaps." + handicap.key()), nights);
        }
        saveGameLog();
        return appliesNow;
    }

    // ---------------------------------------------------------------- Home base

    /** How many weakness potions the home base of the current run starts with, or {@link HomeBase#OFF} if there's no home base. */
    public int getHomeBasePotions() {
        return gameLog.getInt(gamePath("handicaps.base"), HomeBase.OFF);
    }

    public int getHomeBasePotionsForNewRuns() {
        return gameLog.getInt("handicaps.base", HomeBase.OFF);
    }

    /**
     * Changes whether every new run has a home base, and the current one if nobody has been in it yet.
     *
     * @return whether it applies to the current run
     */
    public boolean setHomeBase(int potions) {
        gameLog.set("handicaps.base", potions);
        boolean appliesNow = gameNumber > 0 && !hasBeenEntered(); // It's built when the first player goes in
        if (appliesNow) {
            gameLog.set(gamePath("handicaps.base"), potions);
        }
        saveGameLog();
        return appliesNow;
    }

    /** The home base of the current run, or null if there isn't one. */
    public HomeBase getHomeBase() {
        return homeBase;
    }

    /** A world that had one in an earlier run still has it. */
    private void buildHomeBase() {
        if (getHomeBasePotions() == HomeBase.OFF) return;
        homeBase = getHouse();
        if (homeBase != null) {
            homeBase.repairReviver();
        } else {
            homeBase = HomeBase.build(Bukkit.getWorld(WORLD_NAME), worlds);
            worlds.info().setPosition("base", toPosition(homeBase.center()));
            worlds.saveInfo();
        }
        gameLog.set(gamePath("base"), toPosition(homeBase.center()));
        objectiveManager.addToChest(HomeBase.createPotions(getHomeBasePotions()));
    }

    private void loadHomeBase() {
        homeBase = homeBaseAt(gameLog.getIntegerList(gamePath("base")));
        if (homeBase != null && getHouse() == null) { // From before worlds were kept
            worlds.info().setPosition("base", toPosition(homeBase.center()));
            worlds.saveInfo();
        }
    }

    /** The home base that's in this world, even if it's turned off in this run, or null if there never was one. */
    private HomeBase getHouse() {
        return worlds.info() == null ? null : homeBaseAt(worlds.info().getPosition("base"));
    }

    private static HomeBase homeBaseAt(List<Integer> center) {
        World world = Bukkit.getWorld(WORLD_NAME);
        return center.size() != 3 || world == null ? null : new HomeBase(world.getBlockAt(center.get(0), center.get(1), center.get(2)));
    }

    private static List<Integer> toPosition(Block block) {
        return List.of(block.getX(), block.getY(), block.getZ());
    }

    // ---------------------------------------------------------------- Saved resources

    /** How much of what players find in a run is added to what every next run starts with, in percent. */
    public int getSavedResources() {
        return gameLog.getInt("handicaps.resources", 0);
    }

    /** It's used when a run ends, so it also counts for the one that's going on. */
    public void setSavedResources(int percent) {
        gameLog.set("handicaps.resources", percent);
        saveGameLog();
    }

    /** Whether only so much of the rare things can be saved, such as blaze rods. */
    public boolean areSavedResourcesLimited() {
        return gameLog.getBoolean("handicaps.resources_limited", true);
    }

    /** What's saved already stays, even if it's more than the limit. */
    public void setSavedResourcesLimited(boolean limited) {
        gameLog.set("handicaps.resources_limited", limited);
        saveGameLog();
    }

    /** For things that are kept somewhere else than with a player or in the world. */
    public void addOtherResources(Consumer<Map<Material, Integer>> more) {
        otherResources = otherResources.andThen(more);
    }

    /** What the current run started with, or will start with if nobody went in yet. It never gets less, unless the handicap is off. */
    private Map<Material, Integer> readSavedResources() {
        return readResources("saved_resources");
    }

    private Map<Material, Integer> readResources(String path) {
        Map<Material, Integer> resources = new EnumMap<>(Material.class);
        var saved = gameLog.getConfigurationSection(path);
        if (saved != null) saved.getKeys(false).forEach(type -> resources.put(Material.valueOf(type), saved.getInt(type)));
        return resources;
    }

    /** Adds a part of what everyone found in this run to what the next run starts with. */
    private void saveResources() {
        if (!hasBeenEntered()) return;
        if (getSavedResources() == 0) {
            gameLog.set("saved_resources", null);
            gameLog.set("saved_remainders", null);
            return;
        }

        Map<Material, Integer> total = new EnumMap<>(Material.class);
        KeptResources.count(objectiveManager.getGlobalInventory(), total);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (playerHasJoined(player)) KeptResources.count(player, total);
        }
        var players = gameLog.getConfigurationSection(gamePath("players"));
        if (players != null) {
            for (String uuid : players.getKeys(false)) {
                var carried = Bukkit.getPlayer(UUID.fromString(uuid)) == null ? players.getConfigurationSection(uuid + ".carried") : null;
                if (carried != null) carried.getKeys(false).forEach(type -> total.merge(Material.valueOf(type), carried.getInt(type), Integer::sum));
            }
        }
        KeptResources.countWorlds(worlds, gameWorlds(), total);
        otherResources.accept(total);
        Map<Material, Integer> remainders = readResources("saved_remainders"); // What's too little for a whole item, so that it isn't lost
        KeptResources.add(readSavedResources(), total, getSavedResources(), remainders, areSavedResourcesLimited())
            .forEach((type, amount) -> gameLog.set("saved_resources." + type.name(), amount));
        remainders.forEach((type, amount) -> gameLog.set("saved_remainders." + type.name(), amount == 0 ? null : amount));
    }

    /** Remembers what someone who leaves carries, because nobody can look in their inventory until they're back. */
    public void rememberCarried(Player player) {
        if (!playerHasJoined(player) || getSavedResources() == 0) return;
        Map<Material, Integer> carried = new EnumMap<>(Material.class);
        KeptResources.count(player, carried);
        gameLog.set(playerPath(player.getUniqueId(), "carried"), null);
        carried.forEach((type, amount) -> gameLog.set(playerPath(player.getUniqueId(), "carried." + type.name()), amount));
        saveGameLog();
    }

    private void handOutSavedResources() {
        Map<Material, Integer> resources = readSavedResources();
        if (resources.isEmpty()) return;

        Location spawn = getGameSpawnLocation();
        List<Block> chests = KeptResources.putDown(worlds, resources, homeBase == null ? null : homeBase.chest(), spawn);
        Block chest = chests.isEmpty() ? spawn.getBlock() : chests.getFirst();
        Component message = Component.text("Saved from earlier runs: " + KeptResources.describe(resources) + ". It's in " + (chests.size() > 1 ? chests.size() + " chests" : "a chest")
            + " near spawn, at " + chest.getX() + " " + chest.getY() + " " + chest.getZ() + ".", NamedTextColor.AQUA);
        Bukkit.broadcast(message);
    }

    // ---------------------------------------------------------------- Stages

    /** Whether new runs have more than one objective. */
    public boolean areStagesEnabled() {
        return gameLog.getBoolean("stages", true);
    }

    /**
     * Turns stages on or off for every new run, and for the current one if nobody has joined it yet.
     *
     * @return whether it applies to the current run
     */
    public boolean setStagesEnabled(boolean enabled) {
        gameLog.set("stages", enabled);
        boolean appliesNow = gameNumber > 0 && countJoinedPlayers() == 0;
        if (appliesNow && staged != enabled) {
            staged = enabled;
            gameLog.set(gamePath("staged"), enabled);
            if (enabled) setObjective(Stages.nextObjective(clearedObjectives));
        }
        saveGameLog();
        return appliesNow;
    }

    /** Whether the current run has more than one objective. */
    public boolean isStaged() {
        return staged;
    }

    public List<Material> getClearedObjectives() {
        return Collections.unmodifiableList(clearedObjectives);
    }

    public List<Curse> getCurses() {
        return Collections.unmodifiableList(curses);
    }

    /** Checks off the current objective. Mobs get as much stronger as they would from two deaths. */
    public void clearObjective() {
        clearedObjectives.add(objectiveMaterial);
        mobMultiplier += DEATHS_PER_STAGE * MULTIPLIER_PER_DEATH;
        gameLog.set(gamePath("mobMultiplier"), mobMultiplier);
        gameLog.set(gamePath("cleared"), clearedObjectives.stream().map(material -> material.getKey().toString()).toList());
        saveGameLog();
    }

    public void addCurse(Curse curse) {
        curses.add(curse);
        gameLog.set(gamePath("curses"), curses.stream().map(Curse::name).toList());
        saveGameLog();
    }

    /** The first night on which the Hunter may come. */
    public int getNextHunt() {
        return gameLog.getInt(gamePath("nextHunt"), 0);
    }

    public void setNextHunt(int night) {
        gameLog.set(gamePath("nextHunt"), night);
        saveGameLog();
    }

    // ---------------------------------------------------------------- Unlocking roles

    /** Whether players have to unlock most roles before they can pick them. */
    public boolean areUnlocksEnabled() {
        return gameLog.getBoolean("unlocks", true);
    }

    public void setUnlocksEnabled(boolean enabled) {
        gameLog.set("unlocks", enabled);
        saveGameLog();
    }

    /** Whether this player is in an arena fight, where augments, ambushes and so on leave them alone. */
    public boolean isFighting(Player player) {
        return arenaFighters.contains(player.getUniqueId());
    }

    public void setFighting(Player player, boolean fighting) {
        if (fighting) arenaFighters.add(player.getUniqueId());
        else stopFighting(player.getUniqueId());
    }

    public void stopFighting(UUID uuid) {
        arenaFighters.remove(uuid);
    }

    // ---------------------------------------------------------------- Settings

    /** Whether mobs get more dangerous as a run goes on, and ambush players. */
    public boolean isScalingEnabled() {
        return gameLog.getBoolean("scaling", true);
    }

    public void setScalingEnabled(boolean enabled) {
        gameLog.set("scaling", enabled);
        saveGameLog();
    }

    /** How many relics each player can bring into the current run, or 0 if there's no limit. */
    public int getRelicLimit() {
        return gameLog.getInt(gamePath("relicLimit"), 0);
    }

    public int getRelicLimitForNewRuns() {
        return gameLog.getInt("relicLimit", 0);
    }

    /** @return whether it applies to the current run, which is only if nobody has joined it yet */
    public boolean setRelicLimit(int limit) {
        gameLog.set("relicLimit", limit);
        boolean appliesNow = gameNumber > 0 && !hasBeenEntered();
        if (appliesNow) gameLog.set(gamePath("relicLimit"), limit);
        saveGameLog();
        return appliesNow;
    }

    /** Whether Miners start deep underground, and not where everyone else does. */
    public boolean doMinersStartUnderground() {
        return gameLog.getBoolean("minersStartUnderground", true);
    }

    public void setMinersStartUnderground(boolean underground) {
        gameLog.set("minersStartUnderground", underground);
        saveGameLog();
    }

    /** How many augments are active each day, or 0 if they're turned off. */
    public int getAugmentsPerDay() {
        return gameLog.getBoolean("augments", true) ? gameLog.getInt("augmentsPerDay", 1) : 0;
    }

    /** Whether this day of the run has one more than usual. */
    public boolean hasExtraAugment(int day) {
        return gameLog.getIntegerList(gamePath("extraAugmentDays")).contains(day);
    }

    public void addExtraAugment(int day) {
        List<Integer> days = new ArrayList<>(gameLog.getIntegerList(gamePath("extraAugmentDays")));
        days.add(day);
        gameLog.set(gamePath("extraAugmentDays"), days);
        saveGameLog();
    }

    /** Whether this run has the harder fights against the dragon and the Wither. Runs from before they were added don't. */
    public boolean hasHardBosses() {
        return gameLog.getBoolean(gamePath("hardBosses"));
    }

    public boolean areBossesHardForNewRuns() {
        return gameLog.getBoolean("hardBosses", true);
    }

    /** @return whether it applies to the current run, which is only if nobody has joined it yet */
    public boolean setHardBosses(boolean hard) {
        gameLog.set("hardBosses", hard);
        boolean appliesNow = gameNumber > 0 && !hasBeenEntered();
        if (appliesNow) gameLog.set(gamePath("hardBosses"), hard);
        saveGameLog();
        return appliesNow;
    }

    public TrialDifficulty getTrialDifficulty() {
        String name = gameLog.getString("trialDifficulty");
        return Arrays.stream(TrialDifficulty.values()).filter(difficulty -> difficulty.name().equals(name)).findFirst().orElse(TrialDifficulty.NORMAL);
    }

    public void setTrialDifficulty(TrialDifficulty difficulty) {
        gameLog.set("trialDifficulty", difficulty.name());
        saveGameLog();
    }

    /** Turns augments on or off, without forgetting how many there are each day. */
    public void setAugmentsEnabled(boolean enabled) {
        gameLog.set("augments", enabled);
        saveGameLog();
    }

    public void setAugmentsPerDay(int count) {
        gameLog.set("augmentsPerDay", count);
        setAugmentsEnabled(true);
    }

    /** How many players have entered the current run, including any who are offline now. */
    public int countJoinedPlayers() {
        var players = gameLog.getConfigurationSection(gamePath("players"));
        if (players == null) return 0;
        return (int) players.getKeys(false).stream().filter(uuid -> players.getBoolean(uuid + ".joined")).count();
    }

    public boolean playerHasJoined(Player player) {
        return gameLog.getBoolean(playerPath(player.getUniqueId(), "joined"), false);
    }

    public void setDuelCheck(Predicate<Player> duelCheck) {
        this.duelCheck = duelCheck;
    }

    /** Whether this player is in a duel, where nobody can help them. */
    public boolean isDueling(Player player) {
        return duelCheck.test(player);
    }

    public void setTraining(Training training) {
        this.training = training;
    }

    /** Where players practice, which has nothing to do with the run. */
    public Training getTraining() {
        return training;
    }

    public boolean isTraining(Player player) {
        return training != null && training.isIn(player);
    }

    /**
     * Whether roles and relics work for this player right now. That's also the case while they practice, so anything that
     * counts for the run has to ask {@link #isPlaying} instead.
     */
    public boolean canUseAbilities(Player player) {
        return isTraining(player) ? player.getGameMode() == GameMode.SURVIVAL && !player.isDead() : isPlaying(player);
    }

    /** Whether it's night where this player is. Each training room has its own time. */
    public boolean isNight(Player player) {
        return isTraining(player) ? training.isNight(player) : Bukkit.getWorld(WORLD_NAME).getTime() >= SUNSET;
    }

    public boolean isInRain(Player player) {
        return isTraining(player) ? training.isInRain(player) : player.isInRain();
    }

    /** Whether this player is alive and in the run right now. */
    public boolean isPlaying(Player player) {
        return player.getGameMode() == GameMode.SURVIVAL && !player.isDead() && isGameWorld(player.getWorld()) && playerHasJoined(player);
    }

    /** Everyone else who is alive and in the run, or who practices together with this player. */
    public List<Player> getTeammates(Player player) {
        if (isTraining(player)) return training.othersInRoom(player);
        if (isDueling(player)) return List.of();
        return Bukkit.getOnlinePlayers().stream()
            .filter(other -> !other.equals(player) && isPlaying(other) && getRole(other) != null && !isDueling(other))
            .map(Player.class::cast).toList();
    }

    /** Everyone that a role can help. Whoever practices also has someone who stands there in place of another player. */
    public List<LivingEntity> getPatients(Player player) {
        List<LivingEntity> patients = new ArrayList<>(getTeammates(player));
        LivingEntity standIn = isTraining(player) ? training.getStandIn(player) : null;
        if (standIn != null) patients.add(standIn);
        return patients;
    }

    public Material favoriteFoodOf(LivingEntity teammate) {
        return teammate instanceof Player player ? getRole(player).favoriteFood() : Training.STAND_IN_FOOD;
    }

    /** Whether anyone has ever been in the current run, even if they've left it again. */
    public boolean hasBeenEntered() {
        return gameLog.getBoolean(gamePath("entered"), countJoinedPlayers() > 0);
    }

    public void addPlayer(Player player) {
        if (!hasBeenEntered()) {
            // The clock has been running since the world was created, while everyone was in the lobby
            Bukkit.getWorld(WORLD_NAME).setFullTime(0);
            buildHomeBase();
            handOutSavedResources();
        }
        gameLog.set(gamePath("entered"), true);
        gameLog.set(playerPath(player.getUniqueId(), "name"), player.getName());
        gameLog.set(playerPath(player.getUniqueId(), "joined"), true);
        saveGameLog();

        player.setGameMode(GameMode.SURVIVAL); // Set player game mode to survival
        player.getInventory().clear(); // Clear player inventory
        player.setLevel(30);
        player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(20.0);
        player.setHealth(20); // Refill health
        player.setFoodLevel(20); // Refill hunger
        player.setSaturation(20); // Refill saturation

        player.setInvulnerable(false);

        removeAllPotionEffects(player);

        Role playerRole = getRole(player);
        playerRole.preparePlayer();

        boolean startsWithOthers = playerRole instanceof MinerRole && !doMinersStartUnderground();
        Location roleSpawnLocation = startsWithOthers ? null : playerRole.getRoleSpawnLocation();
        player.teleport(roleSpawnLocation != null ? roleSpawnLocation : getGameSpawnLocation());
    }

    public void resetPlayer(Player player) {
        if (player == null) return;
        if (isTraining(player)) training.giveBack(player);

        Role playerRole = getRole(player);
        if (playerRole != null) {
            playerRole.resetPlayer();
        }

        player.setGameMode(GameMode.ADVENTURE);
        player.getInventory().clear();
        player.getEnderChest().clear();
        player.setLevel(0);
        player.setExp(0);
        player.setTotalExperience(0);
        player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(20.0);
        player.setHealth(20);
        player.setFoodLevel(20);
        player.setSaturation(20);
        player.setFireTicks(0);

        player.setInvulnerable(true);
        removeAllPotionEffects(player);
        GenericRole.removeAbilities(player); // Their role is already forgotten if the run just ended

        Iterator<Advancement> advancements = Bukkit.getServer().advancementIterator();
        while (advancements.hasNext()) {
            AdvancementProgress progress = player.getAdvancementProgress(advancements.next());
            for (String s : progress.getAwardedCriteria())
                progress.revokeCriteria(s);
        }

        player.setStatistic(Statistic.TIME_SINCE_REST, 0);
        player.setRespawnLocation(null); // Forget beds from the previous world

        player.teleport(getLobbySpawnLocation());
        player.getInventory().addItem(LobbyManager.createLobbyItem(), LobbyManager.createStatsItem());
    }

    /** Drops cached objects that hold on to a player who has logged off. */
    public void forgetPlayer(Player player) {
        roleCache.remove(player.getUniqueId());
    }

    // ---------------------------------------------------------------- Death and revival

    /** Records the first death of the run. Mobs get stronger for the rest of it. */
    public void addDeadPlayer(Player player) {
        deadPlayers.add(player.getUniqueId());
        countAsDeath();
        saveDeadPlayers();
    }

    /** Mobs get stronger for the rest of the run, as if someone had died. */
    public void countAsDeath() {
        mobMultiplier += MULTIPLIER_PER_DEATH;
        gameLog.set(gamePath("mobMultiplier"), mobMultiplier);
        saveGameLog();
    }

    /**
     * Brings a dead player back at the given location.
     * If they're offline, {@link #restoreSpectator} finishes the job when they log in.
     */
    public void revivePlayer(UUID uuid, Location location) {
        deadPlayers.remove(uuid);
        saveDeadPlayers();

        Player player = Bukkit.getPlayer(uuid);
        if (player != null) {
            if (isTraining(player)) training.leave(player);
            PlayerStats.countRevival(player);
            returnToSurvival(player, location);
        }
    }

    /** The names of everyone who's dead in this run. */
    public List<String> getDeadPlayerNames() {
        return deadPlayers.stream().map(uuid -> gameLog.getString(playerPath(uuid, "name"), uuid.toString())).toList();
    }

    /** The dead player with this name, even if they're offline, or null if nobody with that name is dead. */
    public UUID getDeadPlayer(String name) {
        return deadPlayers.stream().filter(uuid -> name.equalsIgnoreCase(gameLog.getString(playerPath(uuid, "name")))).findFirst().orElse(null);
    }

    /** Remembers which zombie belongs to the latest death, because one from before may still be around. */
    public void setZombie(UUID player, UUID zombie) {
        gameLog.set(playerPath(player, "zombie"), zombie.toString());
        saveGameLog();
    }

    /** Whether curing or killing this zombie still matters to this player. */
    public boolean isTheirZombie(UUID player, UUID zombie) {
        String current = gameLog.getString(playerPath(player, "zombie"));
        return isDead(player) && (current == null || current.equals(zombie.toString()));
    }

    /** The players who have a handicap of their own, in every run. */
    public Map<UUID, PlayerHandicap> getPlayerHandicaps() {
        Map<UUID, PlayerHandicap> players = new LinkedHashMap<>();
        var section = gameLog.getConfigurationSection("handicaps.players");
        if (section != null) section.getKeys(false).forEach(uuid -> players.put(UUID.fromString(uuid), getPlayerHandicap(UUID.fromString(uuid), section.getString(uuid + ".name"))));
        return players;
    }

    private PlayerHandicap getPlayerHandicap(UUID uuid, String name) {
        String path = "handicaps.players." + uuid;
        return new PlayerHandicap(name, gameLog.getBoolean(path + ".respawns", false), gameLog.getInt(path + ".damageReduction", 0));
    }

    public PlayerHandicap getPlayerHandicap(OfflinePlayer player) {
        return getPlayerHandicap(player.getUniqueId(), player.getName());
    }

    /** It applies right away, and until it's changed again. */
    public void setPlayerHandicap(UUID uuid, PlayerHandicap handicap) {
        String path = "handicaps.players." + uuid;
        gameLog.set(path, null);
        if (!handicap.isNone()) {
            gameLog.set(path + ".name", handicap.name());
            gameLog.set(path + ".respawns", handicap.respawns());
            gameLog.set(path + ".damageReduction", handicap.damageReduction());
        }
        saveGameLog();
    }

    public boolean alwaysRespawns(Player player) {
        return getPlayerHandicap(player).respawns();
    }

    /** Whether this player would respawn if they died now, instead of leaving a zombie behind. */
    public boolean wouldRespawn(Player player) {
        return alwaysRespawns(player) || isActive(Handicap.RESPAWN);
    }

    /** Brings someone back at their bed or the run's spawn right after they died, without counting it as a death. */
    public void respawn(Player player) {
        Location bed = player.getRespawnLocation();
        returnToSurvival(player, bed != null && isGameWorld(bed.getWorld()) ? bed : getGameSpawnLocation());
    }

    public void reviveEveryone() {
        for (UUID uuid : List.copyOf(deadPlayers)) {
            revivePlayer(uuid, getGameSpawnLocation());
        }
    }

    /**
     * Someone who is part of the run and alive should never log in as a spectator. They can if they were
     * revived while offline, or if the server stopped while a Miner was using x-ray.
     */
    public void restoreSpectator(Player player) {
        if (player.getGameMode() != GameMode.SPECTATOR || isDead(player) || !isWorldReady()) return;
        returnToSurvival(player, getGameSpawnLocation());
    }

    private void returnToSurvival(Player player, Location location) {
        player.teleport(location);
        player.setGameMode(GameMode.SURVIVAL);
        removeAllPotionEffects(player);
        player.setFireTicks(0);
        player.setFallDistance(0);
        player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
        player.setFoodLevel(20);

        Role playerRole = getRole(player);
        if (playerRole != null) {
            playerRole.addEffects();
        }
    }

    private void saveDeadPlayers() {
        List<String> uuids = deadPlayers.stream().map(UUID::toString).toList();
        gameLog.set(gamePath("deadPlayers"), uuids);
        saveGameLog();
    }

    public boolean isDead(Player player) {
        return isDead(player.getUniqueId());
    }

    public boolean isDead(UUID uuid) {
        return deadPlayers.contains(uuid);
    }

    public boolean zombieExists() {
        return !deadPlayers.isEmpty();
    }

    // ---------------------------------------------------------------- Worlds

    public static boolean isGameWorld(World world) {
        String name = world.getName();
        return name.equals(WORLD_NAME) || name.equals(NETHER_WORLD_NAME) || name.equals(END_WORLD_NAME);
    }

    public static List<World> gameWorlds() {
        return Bukkit.getWorlds().stream().filter(GameManager::isGameWorld).toList();
    }

    /** Whether this handicap is helping right now. They all stop after the first few nights. */
    public boolean isActive(Handicap handicap) {
        World world = Bukkit.getWorld(WORLD_NAME);
        return world != null && world.getFullTime() < getHandicapNights(handicap) * TICKS_PER_DAY;
    }

    /** How much stronger mobs are right now. Deaths and cleared objectives still count during a calm start, but only show afterwards. */
    public double activeMobMultiplier() {
        return isActive(Handicap.CALM) ? 1.0 : mobMultiplier;
    }

    /** How many nights the current run has lasted so far. */
    public int nightsPassed() {
        return (int) (Bukkit.getWorld(WORLD_NAME).getFullTime() / TICKS_PER_DAY);
    }

    /** True when there's a run to join: the world is loaded and isn't about to be replaced. */
    public boolean isWorldReady() {
        return !resetting && !resetFailed && Bukkit.getWorld(WORLD_NAME) != null;
    }

    public boolean isResetting() {
        return resetting;
    }

    public Location getGameSpawnLocation() {
        HomeBase house = homeBase != null ? homeBase : getHouse();
        return findRoom(house != null ? house.spawn() : Bukkit.getWorld(WORLD_NAME).getSpawnLocation());
    }

    /** Players may have built something where the start is, so this goes up until there's room. */
    public static Location findRoom(Location location) {
        Block feet = location.getBlock();
        while (feet.getY() < feet.getWorld().getMaxHeight() && (feet.getType().isOccluding() || feet.getRelative(BlockFace.UP).getType().isOccluding())) {
            feet = feet.getRelative(BlockFace.UP);
        }
        if (!feet.equals(location.getBlock())) location.setY(feet.getY());
        return location;
    }

    /** What has to happen at the end of a run while its worlds are still there. */
    public void setBeforeClosing(Runnable beforeClosing) {
        this.beforeClosing = beforeClosing;
    }

    /** Takes care of everything that stays from one run to the next. */
    public WorldKeeper getWorlds() {
        return worlds;
    }

    /** The world of the current run, or null if the log doesn't say. */
    public SeedManager.SeedChoice getCurrentWorld() {
        Long seed = SeedManager.parseSeed(gameLog.getString(gamePath("seed"), ""));
        return seed == null ? null : new SeedManager.SeedChoice(seed, SeedManager.worldTypeFromName(gameLog.getString(gamePath("worldType"), "")));
    }

    /** Tells runs apart, even if the log was lost and they're counted from 1 again. */
    public int getRunId() {
        return gameLog.getInt(gamePath("id"), worlds.info() != null ? worlds.info().run() : gameNumber);
    }

    public static Location getLobbySpawnLocation() {
        // The middle of the block, because its corner can be inside a wall
        return Bukkit.getWorld(LOBBY_WORLD_NAME).getSpawnLocation().add(0.5, 0, 0.5);
    }

    private void loadWorld() {
        worlds.look();
        SeedManager.SeedChoice choice = getCurrentWorld();
        if (choice == null && worlds.info() != null) choice = worlds.info().choice();
        boolean isOnDisk = worldExistsOnDisk(WORLD_NAME);
        // The server may have stopped while it was switching worlds. Then there are others, and this finishes it
        if (!isOnDisk && (choice == null || gameNumber == 0 || worlds.savedWorlds().isEmpty())) {
            plugin.getLogger().info("Couldn't find a world to load. An operator can create one with /kys");
            return;
        }

        plugin.getLogger().info("Loading your hardcore world");
        boolean existed = worlds.prepare(choice, getRunId()) || isOnDisk;
        createWorlds(choice, existed);
        loadHomeBase();
    }

    /** Since Minecraft 26.1 every world is stored inside the main world's folder, under dimensions/. */
    private static Path worldPath(String worldName) {
        NamespacedKey key = new WorldCreator(worldName).key();
        return Bukkit.getServer().getLevelDirectory().resolve("dimensions").resolve(key.getNamespace()).resolve(key.getKey());
    }

    private static boolean worldExistsOnDisk(String worldName) {
        // The second location is where versions before 26.1 kept it. The server converts it when it's loaded.
        return Files.isDirectory(worldPath(worldName))
            || Files.isRegularFile(Bukkit.getWorldContainer().toPath().resolve(worldName).resolve("level.dat"));
    }

    /**
     * Ends the current run, sends everyone to the lobby and prepares the worlds for the next one. They stay the way
     * players left them, without any items. If the next run has another seed, they're put away until it's their turn.
     *
     * @param result how the run ended, for the game log
     */
    public void resetGame(String result) {
        if (resetting) return;
        resetting = true;
        resetFailed = false;

        plugin.getLogger().info("Preparing to reset world...");
        if (training != null) training.giveEverythingBack(); // Some of what they have may be saved for the next run

        // Anything that could go wrong here has to do so before the old worlds are unloaded
        try {
            saveResources();
        } catch (RuntimeException e) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Couldn't save resources for the next run", e);
        }
        SeedManager.SeedChoice nextSeed = seedManager.takeNextSeed(getCurrentWorld());
        logResult(result);
        startNewGame(nextSeed);

        // This is usually called from an event, and players can't be moved safely until it's over
        Bukkit.getScheduler().runTask(plugin, () -> Bukkit.getOnlinePlayers().forEach(this::resetPlayer));

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                beforeClosing.run();
                worlds.close();
                unloadWorld(WORLD_NAME);
                unloadWorld(NETHER_WORLD_NAME);
                unloadWorld(END_WORLD_NAME);
                createWorlds(nextSeed, worlds.prepare(nextSeed, getRunId()));
                Bukkit.broadcastMessage("Worlds Loaded.");
            } catch (RuntimeException e) {
                resetFailed = true;
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Failed to create the new worlds", e);
                Bukkit.broadcastMessage("Something went wrong creating the worlds. An operator can try again with /kys");
            } finally {
                resetting = false;
            }
        }, RECREATE_DELAY);
    }

    private void unloadWorld(String worldName) {
        World world = Bukkit.getWorld(worldName);
        if (world == null) return;

        for (Player player : world.getPlayers()) {
            player.teleport(getLobbySpawnLocation());
        }
        if (!Bukkit.unloadWorld(world, true)) {
            // Moving the files of a loaded world would corrupt it
            throw new IllegalStateException("Could not unload " + worldName);
        }
    }

    /** @param existed whether someone has played in them before */
    private void createWorlds(SeedManager.SeedChoice choice, boolean existed) {
        Bukkit.broadcastMessage(existed ? "Loading the overworld..." : "Creating the overworld...");
        World overworld = createWorld(WORLD_NAME, World.Environment.NORMAL, choice);

        Bukkit.broadcastMessage(existed ? "Loading the nether..." : "Creating the nether...");
        createWorld(NETHER_WORLD_NAME, World.Environment.NETHER, choice);

        Bukkit.broadcastMessage(existed ? "Loading The End..." : "Creating The End...");
        createWorld(END_WORLD_NAME, World.Environment.THE_END, choice);

        if (choice == null) choice = new SeedManager.SeedChoice(overworld.getSeed(), org.bukkit.WorldType.NORMAL);
        worlds.opened(choice, existed);
        if (!hasBeenEntered()) {
            overworld.setFullTime(0);
            overworld.setStorm(false);
            HomeBase house = getHouse();
            objectiveManager.createSpecialEnderChest(house == null ? overworld.getSpawnLocation() : house.enderChest().getLocation());
        }

        plugin.getLogger().info("Worlds " + (existed ? "loaded" : "created") + " with seed " + choice.seed() + " (" + choice.worldType() + ")");
    }

    private World createWorld(String name, World.Environment environment, SeedManager.SeedChoice choice) {
        WorldCreator creator = new WorldCreator(name).environment(environment);
        if (choice != null) creator.seed(choice.seed()).type(choice.worldType());
        World world = Bukkit.createWorld(creator);

        world.setDifficulty(Difficulty.HARD);
        world.setGameRule(GameRules.IMMEDIATE_RESPAWN, true);
        world.setGameRule(GameRules.KEEP_INVENTORY, true);
        letOnePlayerSleep(world);
        return world;
    }

    /** One player in bed is enough to skip the night. */
    private static void letOnePlayerSleep(World world) {
        world.setGameRule(GameRules.PLAYERS_SLEEPING_PERCENTAGE, 1);
    }

    // ---------------------------------------------------------------- Roles

    public void setRole(Player player, Role role) {
        gameLog.set(playerPath(player.getUniqueId(), "name"), player.getName());
        gameLog.set(playerPath(player.getUniqueId(), "role"), role.name());
        saveGameLog();
        roleCache.put(player.getUniqueId(), role);
    }

    /** Takes the player out of the current run, so they can pick a role and join again. */
    public void removeRole(Player player) {
        gameLog.set(gamePath("players." + player.getUniqueId()), null);
        deadPlayers.remove(player.getUniqueId());
        saveDeadPlayers();
        roleCache.remove(player.getUniqueId());
    }

    public Role getRole(Player player) {
        if (isTraining(player)) return training.getRole(player);
        Role role = roleCache.get(player.getUniqueId());
        if (role == null) {
            role = getRoleFromName(player, gameLog.getString(playerPath(player.getUniqueId(), "role"), ""));
            if (role != null) {
                roleCache.put(player.getUniqueId(), role);
            }
        }
        return role;
    }

    /** Whether someone else has this role in this run, even if they're offline or dead. */
    public boolean isTaken(Player player, String roleName) {
        ConfigurationSection players = gameLog.getConfigurationSection(gamePath("players"));
        if (players == null) return false;
        return players.getKeys(false).stream()
            .filter(uuid -> !uuid.equals(player.getUniqueId().toString()))
            .anyMatch(uuid -> players.getString(uuid + ".role", "").replace(" ", "").equalsIgnoreCase(roleName.replace(" ", "")));
    }

    /** Returns null if there is no role with that name. */
    public Role getRoleFromName(Player player, String roleName) {
        return switch (roleName.toLowerCase().replace(" ", "")) {
            case "adventurer" -> new AdventurerRole(player);
            case "miner" -> new MinerRole(player);
            case "farmer" -> new FarmerRole(player);
            case "rogue" -> new RogueRole(player);
            case "archer" -> new ArcherRole(player);
            case "fisherman" -> new FisherManRole(player);
            case "drowned" -> new DrownedRole(player);
            case "blacksmith" -> new BlackSmithRole(player);
            case "enchanter" -> new EnchanterRole(player);
            case "thehat" -> new TheHatRole(player);
            case "undead" -> new UndeadRole(player);
            case "barbarian" -> new BarbarianRole(player);
            case "madscientist" -> new MadScientistRole(player);
            case "bloodmedic" -> new BloodMedicRole(player);
            case "scout" -> new ScoutRole(player);
            case "trailblazer" -> new TrailBlazerRole(player);
            case "trapper" -> new TrapperRole(player);
            case "glutton" -> new GluttonRole(player);
            case "builder" -> new BuilderRole(player);
            default -> null;
        };
    }

    public void removeAllPotionEffects(Player player) {
        if (player != null) {
            for (PotionEffect effect : player.getActivePotionEffects()) {
                player.removePotionEffect(effect.getType());
            }
        }
    }

    // ---------------------------------------------------------------- Getters

    public SeedManager getSeedManager() {
        return seedManager;
    }

    public ObjectiveManager getObjectiveManager() {
        return objectiveManager;
    }

    /** Changes what the current run needs, and tells everyone who's in it. */
    public void setObjective(Material objective) {
        objectiveMaterial = objective;
        gameLog.set("current_game.objective", objective.getKey().toString());
        gameLog.set(gamePath("objective"), objective.getKey().toString());
        objectiveManager.replaceObjectiveBook(); // Also saves the game log
        Bukkit.getOnlinePlayers().forEach(objectiveManager::showObjective);
    }

    public Material getObjectiveMaterial() {
        return objectiveMaterial;
    }

    public int getGameNumber() { return gameNumber; }
}
