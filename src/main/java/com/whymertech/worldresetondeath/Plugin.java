package com.whymertech.worldresetondeath;

import com.whymertech.worldresetondeath.training.Training;
import com.whymertech.worldresetondeath.commands.MinerSpawnCommand;
import com.whymertech.worldresetondeath.duelists.Duels;
import com.whymertech.worldresetondeath.listeners.HandicapListener;
import com.whymertech.worldresetondeath.roles.EnchanterRole;
import com.whymertech.worldresetondeath.roles.DrownedRole;
import com.whymertech.worldresetondeath.roles.TrapperAllies;
import com.whymertech.worldresetondeath.listeners.MeleeDamageListener;
import com.whymertech.worldresetondeath.listeners.*;
import com.whymertech.worldresetondeath.recipes.BlackSmithRecipes;
import com.whymertech.worldresetondeath.roles.AdventurerRole;
import com.whymertech.worldresetondeath.roles.*;
import org.bukkit.plugin.java.JavaPlugin;

import com.whymertech.worldresetondeath.bosses.Bosses;
import com.whymertech.worldresetondeath.building.BuildingWand;
import com.whymertech.worldresetondeath.building.HomeTurf;
import com.whymertech.worldresetondeath.building.SavedBuilds;
import com.whymertech.worldresetondeath.challenges.Arenas;
import com.whymertech.worldresetondeath.challenges.FeatListener;
import com.whymertech.worldresetondeath.challenges.Protection;
import com.whymertech.worldresetondeath.challenges.Unlocks;
import com.whymertech.worldresetondeath.commands.AugmentsCommand;
import com.whymertech.worldresetondeath.commands.BlueprintCommand;
import com.whymertech.worldresetondeath.commands.ChallengeCommand;
import com.whymertech.worldresetondeath.commands.UnlocksCommand;
import com.whymertech.worldresetondeath.commands.FishingCommand;
import com.whymertech.worldresetondeath.commands.GamesCommand;
import com.whymertech.worldresetondeath.commands.HandicapCommand;
import com.whymertech.worldresetondeath.commands.JoinCommand;
import com.whymertech.worldresetondeath.commands.KysCommand;
import com.whymertech.worldresetondeath.commands.LobbyCommand;
import com.whymertech.worldresetondeath.commands.StagesCommand;
import com.whymertech.worldresetondeath.commands.NextSeedCommand;
import com.whymertech.worldresetondeath.commands.WorldsCommand;
import com.whymertech.worldresetondeath.commands.KeepCommand;
import com.whymertech.worldresetondeath.commands.ObjectiveCommand;
import com.whymertech.worldresetondeath.commands.ResetPlayerCommand;
import com.whymertech.worldresetondeath.commands.ReviveCommand;
import com.whymertech.worldresetondeath.commands.RoleCommand;
import com.whymertech.worldresetondeath.commands.RoleInfoCommand;
import com.whymertech.worldresetondeath.commands.ScalingCommand;
import com.whymertech.worldresetondeath.commands.SpawnCommand;
import com.whymertech.worldresetondeath.commands.AddSeedCommand;
import com.whymertech.worldresetondeath.commands.BossesCommand;
import com.whymertech.worldresetondeath.commands.GiveLobbyItemCommand;
import com.whymertech.worldresetondeath.tabCompleters.ResetPlayerTabCompleter;
import com.whymertech.worldresetondeath.tabCompleters.RoleTabCompleter;
import com.whymertech.worldresetondeath.guides.Guides;
import com.whymertech.worldresetondeath.trials.Trials;

import org.bukkit.entity.Player;
import org.bukkit.event.Listener;


import java.io.File;
import java.io.IOException;

import org.bukkit.configuration.file.YamlConfiguration;


/*
 * worldresetondeath java plugin
 */
public class Plugin extends JavaPlugin implements Listener
{
    //public static final String WORLD_NAME = "world";
    //public static final String TEMP_WORLD_NAME = "lobby";
    //public static final long RECREATE_DELAY = 100L; // 1 second delay
    //public static final long SEED = -950547527103331411L;
    private File deathLogFile;
    public static final String PLUGIN_NAMESPACE = "worldresetondeath";

    private GameManager gameManager;
    private SeedManager seedManager;
    private ObjectiveManager objectiveManager;
    private Unlocks unlocks;
    private Arenas arenas;
    private Trials trials;
    private Duels duels;
    private Bosses bosses;
    private Guides guides;
    private Training training;
    private BuildingWand wand;
    Utils utils = new Utils(this);


    @Override
    public void onEnable() {
        if (getServer().getWorlds().get(0).getName().equals(GameManager.WORLD_NAME)) {
            // The main world can't be unloaded, so it can't be one that's switched between runs
            getLogger().severe("Set level-name=" + GameManager.LOBBY_WORLD_NAME + " in server.properties. This plugin needs the main world to be the lobby.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        initDeathLogFile();
        installDefaultFile("skyblock.nbt"); // The Hat's starting island
        installDefaultFile("seedFile.yml"); // The starting seed pool

        gameManager = new GameManager(this);
        seedManager = gameManager.getSeedManager();
        objectiveManager = gameManager.getObjectiveManager();

        SavedBuilds savedBuilds = new SavedBuilds(this);
        wand = new BuildingWand(this, gameManager, savedBuilds);
        unlocks = new Unlocks(this, gameManager);
        unlocks.start();
        Protection protection = new Protection(gameManager);
        getServer().getPluginManager().registerEvents(protection, this);
        gameManager.getWorlds().setArenaCheck(protection::contains);
        arenas = new Arenas(this, gameManager, unlocks, gameManager.getWorlds(), wand, protection);
        arenas.start();
        new FeatListener(unlocks, arenas).start(this);
        trials = new Trials(this, gameManager, protection);
        trials.start();
        duels = new Duels(this, gameManager, protection);
        duels.start();
        wand.start(); // After the arenas, because those decide first about clicks on their altar
        unlocks.onReady(arenas::onFeatDone);

        getServer().getPluginManager().registerEvents(this, this); // Registering the main class as the listener
        getServer().getPluginManager().registerEvents(new PortalListener(this), this);
        bosses = new Bosses(this, gameManager, protection);
        bosses.start();
        DeathListener deathListener = new DeathListener(this, gameManager);
        deathListener.start();
        getServer().getPluginManager().registerEvents(deathListener, this);
        NewRunOffer newRunOffer = new NewRunOffer(gameManager, deathListener);
        newRunOffer.start(this);
        getCommand("newrun").setExecutor(newRunOffer);
        getServer().getPluginManager().registerEvents(new PlayerListener(gameManager), this);
        getServer().getPluginManager().registerEvents(new DoubleJumpListener(this, gameManager, trials.windBoots()::isInCharge), this);
        getServer().getPluginManager().registerEvents(new AnvilListener(gameManager), this);
        getServer().getPluginManager().registerEvents(new EnchantmentListener(gameManager), this);
        getServer().getPluginManager().registerEvents(new MobDamageListener(gameManager), this);
        getServer().getPluginManager().registerEvents(new HandicapListener(gameManager), this);
        getServer().getPluginManager().registerEvents(new MeleeDamageListener(gameManager), this);
        getServer().getPluginManager().registerEvents(new CraftingListener(this), this);
        getServer().getPluginManager().registerEvents(new FoodListener(gameManager), this);

        getServer().getPluginManager().registerEvents(objectiveManager, this);
        getServer().getPluginManager().registerEvents(new UndeadRole(gameManager), this);      
        FisherManRole fisherman = new FisherManRole(gameManager);
        getServer().getPluginManager().registerEvents(fisherman, this);
        fisherman.startWaterChecks(this);
        fisherman.startLavaFishing(this);
        getServer().getPluginManager().registerEvents(new AdventurerRole(gameManager), this);
        FarmerRole farmer = new FarmerRole(gameManager);
        farmer.startGreenThumb(this);
        getServer().getPluginManager().registerEvents(farmer, this);
        getServer().getPluginManager().registerEvents(new MinerRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new BlackSmithRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new ArcherRole(gameManager), this);
        RogueRole rogue = new RogueRole(gameManager);
        rogue.startStealth(this);
        getServer().getPluginManager().registerEvents(rogue, this);
        getServer().getPluginManager().registerEvents(new TheHatRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new ArcherShots(gameManager), this);
        getServer().getPluginManager().registerEvents(new HalfInventory(), this);
        getServer().getPluginManager().registerEvents(new BarbarianRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new MadScientistRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new BloodMedicRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new ScoutRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new TrailBlazerRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new TrapperRole(gameManager), this);
        TrapperRole.addRecipe(this);
        TrapperAllies allies = new TrapperAllies(gameManager);
        getServer().getPluginManager().registerEvents(allies, this);
        allies.start(this);
        getServer().getPluginManager().registerEvents(new DrownedRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new EnchanterRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new GluttonRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new BuilderRole(gameManager), this);
        getServer().getPluginManager().registerEvents(new HomeTurf(gameManager), this);
        getServer().getScheduler().runTaskTimer(this, this::updateRoles, 20, 20);

        Augments augments = new Augments(gameManager);
        augments.start(this);

        DifficultyScaler scaler = new DifficultyScaler(gameManager, augments);
        getServer().getPluginManager().registerEvents(scaler, this);
        scaler.start(this);
        SettingsMenu settings = new SettingsMenu(gameManager, augments, scaler);
        getServer().getPluginManager().registerEvents(settings, this);
        getCommand("settings").setExecutor(settings);
        new PlayerStats(gameManager).start(this);
        StatsMenu stats = new StatsMenu(gameManager);
        getServer().getPluginManager().registerEvents(stats, this);
        getCommand("stats").setExecutor(stats);
        LobbyItemListener roleMenu = new LobbyItemListener(gameManager, unlocks, settings);
        getServer().getPluginManager().registerEvents(roleMenu, this);
        Ambushes ambushes = new Ambushes(gameManager, augments);
        ambushes.start(this);
        training = new Training(this, gameManager, trials, ambushes);
        training.start();
        getCommand("training").setExecutor(training);
        guides = new Guides(this, gameManager, trials, augments, scaler, ambushes);
        guides.start();
        training.setCoach(guides::inFrontOfCoach);
        getCommand("guide").setExecutor(guides);
        LightView lightView = new LightView(gameManager);
        lightView.start(this);
        getCommand("light").setExecutor(lightView);

        Stages stages = new Stages(gameManager, augments);
        objectiveManager.setStages(stages);
        stages.start(this);
        new CurseEffects(gameManager).start(this);

        getCommand("kys").setExecutor(new KysCommand(this, gameManager)); // Registering the kys command
        getCommand("join").setExecutor(new JoinCommand(this, gameManager, augments)); // Registering the join command
        getCommand("lobby").setExecutor(new LobbyCommand(this, gameManager)); // Registering the lobby command
        getCommand("role").setExecutor(new RoleCommand(gameManager, unlocks, roleMenu));   // Registering the role command
        getCommand("role").setTabCompleter(new RoleTabCompleter());
        getCommand("roleinfo").setExecutor(new RoleInfoCommand(gameManager));

        getCommand("addseed").setExecutor(new AddSeedCommand(seedManager));   // Registering the addseed command
        getCommand("nextseed").setExecutor(new NextSeedCommand(seedManager));
        WorldsCommand worldsCommand = new WorldsCommand(this, gameManager);
        getCommand("worlds").setExecutor(worldsCommand);
        getCommand("worlds").setTabCompleter(worldsCommand);
        getCommand("keep").setExecutor(new KeepCommand(gameManager));
        getCommand("nextseed").setTabCompleter(new NextSeedCommand(seedManager));
        getCommand("revive").setExecutor(new ReviveCommand(gameManager));
        getCommand("minerspawn").setExecutor(new MinerSpawnCommand(gameManager));
        getCommand("handicap").setExecutor(new HandicapCommand(gameManager));
        getCommand("augments").setExecutor(new AugmentsCommand(gameManager, augments));
        getCommand("objective").setExecutor(new ObjectiveCommand(gameManager));
        getCommand("stages").setExecutor(new StagesCommand(gameManager));
        getCommand("bosses").setExecutor(new BossesCommand(gameManager));
        getCommand("curse").setExecutor((sender, command, label, args) -> {
            if (sender instanceof Player player) stages.openMenu(player);
            else sender.sendMessage("Only players can vote.");
            return true;
        });
        getCommand("unlocks").setExecutor(new UnlocksCommand(gameManager, unlocks));
        getCommand("challenge").setExecutor(new ChallengeCommand(gameManager, unlocks, arenas));
        getCommand("blueprint").setExecutor(new BlueprintCommand(wand, savedBuilds));
        getCommand("scaling").setExecutor(new ScalingCommand(gameManager, scaler));
        getCommand("fishing").setExecutor(new FishingCommand());
        getCommand("spawn").setExecutor(new SpawnCommand(this, gameManager));
        getCommand("games").setExecutor(new GamesCommand(gameManager));
        getCommand("givelobbyitem").setExecutor(new GiveLobbyItemCommand());   // Registering the addseed command
        getCommand("resetplayer").setExecutor(new ResetPlayerCommand(this, gameManager));   // Registering the addseed command
        getCommand("resetplayer").setTabCompleter(new ResetPlayerTabCompleter());

        new BlackSmithRecipes(this);

        getLogger().info("WorldResetOnDeath plugin has been enabled!");
    }

    private void updateRoles() {
        for (Player player : getServer().getOnlinePlayers()) {
            Role role = gameManager.getRole(player);
            if (role == null || !gameManager.canUseAbilities(player)) continue;
            if (role.hasHalfInventory()) HalfInventory.lock(player);
            role.everySecond();
        }
    }

    @Override
    public void onDisable() {
        if (training != null) {
            // First, so that the rest only sees what players really have
            getServer().getOnlinePlayers().stream().filter(training::isIn).forEach(wand::reset); // Or they'd get practice blocks back
            training.shutDown();
        }
        if (objectiveManager != null) {
            objectiveManager.saveChest();
        }
        if (bosses != null) bosses.shutDown();
        if (arenas != null) {
            arenas.shutDown();
            trials.shutDown();
            duels.shutDown();
            wand.shutDown();
            unlocks.save();
            gameManager.getWorlds().shutDown();
        }
        if (guides != null) guides.shutDown();
        getLogger().info("WorldResetOnDeath plugin has been disabled!");
    }

    public GameManager getGameManager() {
        return gameManager;
    }

    public File getDeathLogFile() {
        return deathLogFile;
    }

    /** Copies a file from the jar to the plugin's folder, unless there already is one. */
    private void installDefaultFile(String name) {
        if (!new File(getDataFolder(), name).exists()) {
            saveResource(name, false);
        }
    }

    private void initDeathLogFile() {
        deathLogFile = new File(getDataFolder(), "death_log.yml");
        if (!deathLogFile.exists()) {
            try {
                deathLogFile.getParentFile().mkdirs();
                deathLogFile.createNewFile();
                // Initialize the YAML file with an empty configuration
                YamlConfiguration deathLog = YamlConfiguration.loadConfiguration(deathLogFile);
                deathLog.save(deathLogFile);
            } catch (IOException e) {
                getLogger().severe("Failed to create death log file: " + e.getMessage());
            }
        }
    }
}