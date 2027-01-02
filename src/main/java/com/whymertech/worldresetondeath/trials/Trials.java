package com.whymertech.worldresetondeath.trials;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.WindCharge;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRiptideEvent;
import org.bukkit.inventory.EquipmentSlot;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Handicap;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.Stages;
import com.whymertech.worldresetondeath.building.LentItems;
import com.whymertech.worldresetondeath.challenges.ArenaFinder;
import com.whymertech.worldresetondeath.challenges.Arenas;
import com.whymertech.worldresetondeath.challenges.Land;
import com.whymertech.worldresetondeath.challenges.Protection;
import com.whymertech.worldresetondeath.listeners.MeleeDamageListener;
import com.whymertech.worldresetondeath.roles.TrapperRole;
import com.whymertech.worldresetondeath.roles.UndeadRole;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/**
 * Challenges near spawn that players choose from, one at a time. Each gives a {@link Relic}. This decides what there is
 * to choose from, puts the chosen one in the world, and takes it away afterwards.
 */
public final class Trials implements Listener, TrialGame.Outcome {

    /** From spawn, in blocks. */
    static final int NEAREST = 80;
    public static final int FARTHEST = 300;
    /** To arenas and Hat islands. */
    static final int DISTANCE_BETWEEN = 64;

    private static final int CHOICES = 3;
    private static final int CHOICES_WITH_OBJECTIVE = 4;
    private static final int PAD_CHECK_TICKS = 5;
    private static final int NO_GAME = -1;
    private static final String IN_THE_MORNING = "You can choose another trial in the morning.";

    private final Plugin plugin;
    private final GameManager gameManager;
    private final WorldKeeper worlds;
    private final Protection protection;
    private final TrialRecord record;
    private final Relics relics;
    private final WindBoots windBoots;
    private final Hover hover;
    private final BloodBond bloodBond;
    private final Backpack backpack;
    private final RaidHorn horn;
    private final Seeker seeker;
    private final TrialBoard board;
    private final TrialCompass compass;
    private final SpawnStands stands;

    /** The run that everything below is for. */
    private int openGame = NO_GAME;
    private TrialGame current;
    /** What goes on in training rooms. None of it has anything to do with the run. */
    private final List<PracticeTrial> practices = new ArrayList<>();
    private boolean searching;

    public Trials(Plugin plugin, GameManager gameManager, Protection protection) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.worlds = gameManager.getWorlds();
        this.protection = protection;
        this.record = new TrialRecord(worlds);
        this.relics = new Relics(gameManager, record);
        this.hover = new Hover(gameManager, relics, this);
        this.windBoots = new WindBoots(gameManager, relics, hover::isHovering);
        this.bloodBond = new BloodBond(gameManager, relics);
        this.backpack = new Backpack(record);
        this.horn = new RaidHorn(gameManager, record);
        this.seeker = new Seeker(gameManager);
        this.board = new TrialBoard(gameManager, this, record);
        this.compass = new TrialCompass(gameManager);
        this.stands = new SpawnStands(gameManager, board::open, relics::openVault);
    }

    public void start() {
        for (Listener listener : List.of(this, board, stands, new GiantSlayer(relics), backpack, new Charms(gameManager, this, relics, backpack, horn, seeker))) Bukkit.getPluginManager().registerEvents(listener, plugin);
        relics.start(plugin);
        windBoots.start(plugin);
        hover.start(plugin);
        bloodBond.start(plugin);
        compass.start(plugin);
        gameManager.addOtherResources(backpack::count);
        protection.alsoProtect(block -> find(game -> game.isProp(block)) != null);
        plugin.getCommand("trials").setExecutor(board);
        plugin.getCommand("trials").setTabCompleter(board);
        plugin.getCommand("relics").setExecutor(relics);
        plugin.getCommand("relics").setTabCompleter(relics);
        plugin.getCommand("pouch").setExecutor(relics);
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> games().forEach(TrialGame::onTick), 1, 1);
        Bukkit.getScheduler().runTaskTimer(plugin, this::liftPlayers, PAD_CHECK_TICKS, PAD_CHECK_TICKS);
    }

    public void shutDown() {
        if (current != null) {
            current.shutDown();
            // There's no time left to wait until everyone has left
            if (!current.isOpen()) remove();
            // The sky isn't a good place to come back to
            else if (current.place instanceof SkyPlace sky) playersIn(sky).forEach(player -> player.teleport(sky.exit()));
        }
        horn.shutDown();
        stands.removeAll();
        hover.stopAll();
        backpack.save();
    }

    public Relics relics() {
        return relics;
    }

    public WindBoots windBoots() {
        return windBoots;
    }

    /** The one in the run, and the ones in training rooms. */
    private List<TrialGame> games() {
        List<TrialGame> games = new ArrayList<>();
        if (current != null) games.add(current);
        practices.forEach(practice -> games.add(practice.game()));
        return games;
    }

    /** Returns null if there's no such trial. */
    private TrialGame find(Predicate<TrialGame> wanted) {
        if (current != null && wanted.test(current)) return current;
        for (PracticeTrial practice : practices) {
            if (wanted.test(practice.game())) return practice.game();
        }
        return null;
    }

    private TrialGame gameOf(Player player) {
        return find(game -> game.isFighting(player));
    }

    /** Puts a trial in a training room, for as long as someone needs it there. */
    public PracticeTrial createPractice(Trial trial, Block spot, Consumer<Component> tell) {
        PracticeTrial practice = new PracticeTrial(this, trial, spot, tell);
        practices.add(practice);
        protection.add(practice.place());
        return practice;
    }

    void removePractice(PracticeTrial practice) {
        practices.remove(practice);
        protection.remove(practice.place());
    }

    private List<Player> playersIn(TrialPlace place) {
        return place.center().getWorld().getPlayers().stream().filter(player -> place.isInRoom(player.getLocation())).toList();
    }

    // ---------------------------------------------------------------- Every second

    private void everySecond() {
        if (openGame != NO_GAME && openGame != gameManager.getGameNumber()) {
            // The run is over, but the land stays. It's only unloaded a few seconds after this
            remove();
            stands.removeAll();
            searching = false;
            openGame = NO_GAME;
            backpack.forget();
            horn.stop();
            seeker.forget();
        }
        if (!gameManager.isWorldReady() || !record.isAvailable()) return;
        if (openGame == NO_GAME) open();

        if (current != null && !current.everySecond()) remove();
        if (!gameManager.hasBeenEntered()) return;

        countObjectives();
        stands.everySecond();
        horn.everySecond();
        if (record.chosen() != null) {
            if (current == null && !searching) search(record.chosen());
        } else if (record.choices().isEmpty() && gameManager.nightsPassed() >= record.nextDay()) {
            draw();
        } else {
            board.everySecond();
        }
    }

    /** Called for every run, and after a restart. */
    private void open() {
        openGame = gameManager.getGameNumber();
        board.clearVotes();
        ConfigurationSection saved = record.place();
        // One in the sky from an older version of the game would be built differently now, so it gets another place
        boolean goesOn = record.isThisRun() && record.chosen() != null
            && (saved == null || !saved.contains("sky") || saved.getInt("layout") == SkyPlace.LAYOUT);
        if (saved != null && goesOn && record.chosen().name().equals(saved.getString("trial"))) {
            TrialPlace place = load(record.chosen(), saved);
            place.build(false); // The server may have stopped with the door closed, or before the world was saved
            place.save(saved); // What it had put somewhere during the last try is gone
            record.setPlace(saved);
            begin(record.chosen(), place);
        } else if (saved != null) {
            putLandBack(saved); // The server stopped before this could happen, or it's from a backup
        }
        record.startRunIfNew();
        record.update();
        horn.recover();
    }

    /** For trials that only open later on. */
    private void countObjectives() {
        int cleared = gameManager.getClearedObjectives().size();
        if (cleared > record.countedObjectives()) record.countObjectives(cleared, Stages.STAGES_TO_WIN);
    }

    // ---------------------------------------------------------------- Choosing

    /** Every trial that hasn't been won in this world. */
    List<Trial> left() {
        List<Relic> won = record.relics();
        return List.of(Trial.values()).stream().filter(trial -> !won.contains(trial.prize())).toList();
    }

    /** @param lost the one that was just lost. It only comes back right away if there isn't enough else */
    static List<Trial> pick(List<Trial> left, Trial lost, int count) {
        List<Trial> others = new ArrayList<>(left);
        boolean canComeBack = others.remove(lost);
        Collections.shuffle(others);
        if (others.size() < count && canComeBack) others.add(lost);
        return List.copyOf(others.subList(0, Math.min(count, others.size())));
    }

    private void draw() {
        List<Trial> choices = pick(left(), record.lost(), record.objectives() > 0 ? CHOICES_WITH_OBJECTIVE : CHOICES);
        if (choices.isEmpty()) return;
        record.setChoices(choices);
        board.clearVotes();
        Bukkit.broadcast(Component.text("New trials to choose from: ", NamedTextColor.GOLD)
            .append(Component.text("[click here or use /trials]", NamedTextColor.YELLOW).clickEvent(ClickEvent.runCommand("/trials"))));
        for (Trial trial : choices) {
            Bukkit.broadcast(Component.text("- " + trial.title() + ", for ", NamedTextColor.GRAY).append(Component.text(trial.prize().title(), NamedTextColor.AQUA)));
        }
    }

    /** Called when the vote is over. */
    void choose(Trial trial) {
        record.setChoices(List.of());
        record.setChosen(trial);
    }

    /** The one that everyone is on their way to, or null. */
    public Trial chosen() {
        return record.isAvailable() ? record.chosen() : null;
    }

    /** What there is to vote for right now. */
    public List<Trial> choices() {
        return record.isAvailable() ? record.choices() : List.of();
    }

    boolean isRunning() {
        return current != null && current.isFighting();
    }

    /** Gives someone another compass. */
    void giveCompass(Player player) {
        compass.give(player);
    }

    /** Lets everyone choose something else, but only from the next morning on. */
    void giveUp(Player player) {
        Trial trial = record.chosen();
        if (trial == null || isRunning() || !gameManager.isPlaying(player)) return;
        record.setChosen(null);
        record.setLost(trial);
        record.setNextDay(gameManager.nightsPassed() + 1);
        remove();
        Bukkit.broadcast(Component.text(player.getName() + " gave up on " + trial.title() + ". You can choose another trial in the morning.", NamedTextColor.YELLOW));
    }

    // ---------------------------------------------------------------- Putting it in the world

    private void search(Trial trial) {
        World world = Bukkit.getWorld(GameManager.WORLD_NAME);
        Location spawn = world.getSpawnLocation();
        searching = true;
        Bukkit.broadcast(Component.text("Looking for a place for " + trial.title() + "...", NamedTextColor.GRAY));
        switch (trial.place()) {
            case SKY -> {
                long seed = ThreadLocalRandom.current().nextLong();
                Course course = courseFor(trial, seed);
                new SkyFinder(gameManager, worlds, protection, course.radius() + SkyPlace.AROUND).find(spawn, pad -> found(trial, pad == null ? null : new SkyPlace(pad, seed, course)));
            }
            case SURFACE -> searchOnSurface(trial, spawn);
            case CAMP -> new SpotFinder(gameManager, worlds, protection, NEAREST, FARTHEST, spot -> !protection.isNear(spot, DISTANCE_BETWEEN))
                .find(spawn, camp -> found(trial, camp == null ? null : CampPlace.create(camp)));
            case UNDERGROUND -> {
                // In a superflat world there's no ground to dig in
                if (spawn.getY() - RoomPlace.USUAL_DEPTH * 2 < world.getMinHeight()) searchOnSurface(trial, spawn);
                else new RoomFinder(gameManager, worlds, protection).find(spawn, site -> {
                    if (site == null) searchOnSurface(trial, spawn);
                    else found(trial, RoomPlace.create(site.center(), site.door(), RoomPlace.USUAL_DEPTH, trial.look(), trial.extras()));
                });
            }
        }
    }

    private void searchOnSurface(Trial trial, Location spawn) {
        new ArenaFinder(gameManager, worlds, spot -> protection.isNear(spot, DISTANCE_BETWEEN)).find(spawn,
            site -> found(trial, site == null ? null : RoomPlace.create(site.center(), site.door(), 0, trial.look(), trial.extras())));
    }

    /** @param place null if there isn't any */
    private void found(Trial trial, TrialPlace place) {
        if (!searching || openGame != gameManager.getGameNumber()) return; // The run ended in the meantime
        searching = false;
        if (!gameManager.isWorldReady() || record.chosen() != trial || current != null) return;
        if (place == null || !build(trial, place)) {
            Bukkit.broadcast(Component.text("There's no room for " + trial.title() + " near spawn. Choose another one.", NamedTextColor.RED));
            record.setChosen(null);
            record.setLost(trial);
        }
    }

    static Course courseFor(Trial trial, long seed) {
        Random random = new Random(seed);
        return switch (trial) {
            case CLIMB -> Course.climb(random);
            case PHASE_RUN -> Course.phaseRun(random);
            case STEPPING_STONES -> Course.steppingStones(random);
            case RING_RACE -> Course.ringRace(random);
            default -> throw new IllegalArgumentException(trial + " isn't in the sky");
        };
    }

    private static TrialPlace load(Trial trial, ConfigurationSection saved) {
        World world = Bukkit.getWorld(GameManager.WORLD_NAME);
        return switch (trial.place()) {
            case SKY -> SkyPlace.load(saved, world, seed -> courseFor(trial, seed));
            case CAMP -> CampPlace.load(saved, world);
            case UNDERGROUND, SURFACE -> RoomPlace.load(saved, world, trial.look(), trial.extras());
        };
    }

    TrialGame createGame(Trial trial, TrialPlace place, TrialGame.Outcome outcome) {
        return switch (trial) {
            case HEADHUNTERS -> new HeadhuntersGame(plugin, gameManager, trial, place, outcome);
            case SHOOTING_GALLERY -> new GalleryGame(plugin, gameManager, trial, place, outcome);
            case CHAINED -> new ChainedGame(plugin, gameManager, trial, place, outcome);
            case HOLD_THE_BELL -> new BellGame(plugin, gameManager, trial, place, outcome);
            case CLIMB -> new ClimbGame(plugin, gameManager, trial, (SkyPlace) place, outcome);
            case PHASE_RUN -> new PhaseGame(plugin, gameManager, trial, (SkyPlace) place, outcome);
            case STEPPING_STONES -> new PearlGame(plugin, gameManager, trial, (SkyPlace) place, outcome);
            case RING_RACE -> new RingGame(plugin, gameManager, trial, (SkyPlace) place, outcome);
            case HEIST -> new HeistGame(plugin, gameManager, trial, place, outcome);
            case RUSH_HOUR -> new KitchenGame(plugin, gameManager, trial, place, outcome);
            case TREASURE_HUNT -> new HuntGame(plugin, gameManager, trial, (CampPlace) place, outcome, protection);
        };
    }

    private File landFile(int piece) {
        return worlds.folder().resolve("whymercraft-trial-" + piece + ".nbt").toFile();
    }

    private boolean build(Trial trial, TrialPlace place) {
        ConfigurationSection saved = new MemoryConfiguration();
        saved.set("trial", trial.name());
        place.save(saved);
        List<TrialPlace.Piece> pieces = place.land();
        try {
            for (int i = 0; i < pieces.size(); i++) {
                Location corner = pieces.get(i).corner();
                Land.save(landFile(i), corner, pieces.get(i).size());
                saved.set("land." + i, List.of(corner.getBlockX(), corner.getBlockY(), corner.getBlockZ()));
            }
        } catch (IOException e) {
            plugin.getLogger().severe("Couldn't save the land under a trial: " + e.getMessage()); // Without this it couldn't be undone
            return false;
        }
        if (place instanceof SkyPlace sky) {
            Block bottom = sky.center();
            saved.set("sky", List.of(bottom.getX(), bottom.getY(), bottom.getZ(), sky.course().radius(), sky.course().top()));
        }
        record.setPlace(saved);

        // Animals that happen to be there shouldn't end up in a wall
        for (Entity entity : place.center().getWorld().getLivingEntities()) {
            if (!(entity instanceof Player) && place.contains(entity.getLocation())) entity.teleport(place.exit());
        }
        place.build(true);
        begin(trial, place);

        Block entrance = place.entrance();
        Location spawn = gameManager.getGameSpawnLocation();
        int distance = (int) Math.hypot(entrance.getX() - spawn.getX(), entrance.getZ() - spawn.getZ());
        String where = switch (trial.place()) {
            case SKY -> ". A glowing pad there takes you up.";
            case UNDERGROUND, SURFACE -> ((RoomPlace) place).depth() == 0 ? "." : ". A staircase leads down to it.";
            case CAMP -> ". The hunt starts at the camp there.";
        };
        Bukkit.broadcast(Component.text(trial.title() + " has appeared " + distance + " blocks from spawn, at " + entrance.getX() + " " + entrance.getY() + " " + entrance.getZ() + where, NamedTextColor.GOLD));
        Bukkit.broadcast(Component.text("Everyone in the run has a compass that points to it.", NamedTextColor.YELLOW));
        plugin.getLogger().info("Built " + trial.title() + " at " + entrance.getX() + " " + entrance.getY() + " " + entrance.getZ());
        return true;
    }

    private void begin(Trial trial, TrialPlace place) {
        protection.add(place);
        current = createGame(trial, place, this);
        compass.pointTo(trial, place.entrance());
    }

    private void remove() {
        if (current == null) return;
        current.empty();
        protection.remove(current.place);
        current = null;
        compass.pointTo(null, null);
        putLandBack(record.place());
    }

    /** Goes by what was saved, because another version of the game may have built it in another way. */
    private void putLandBack(ConfigurationSection saved) {
        World world = Bukkit.getWorld(GameManager.WORLD_NAME);
        ConfigurationSection land = saved.getConfigurationSection("land");
        if (land != null) {
            for (String piece : land.getKeys(false)) {
                List<Integer> corner = land.getIntegerList(piece);
                File file = landFile(Integer.parseInt(piece));
                try {
                    Land.putBack(file, new Location(world, corner.get(0), corner.get(1), corner.get(2)));
                    file.delete();
                } catch (IOException e) {
                    plugin.getLogger().severe("Couldn't put back the land under a trial: " + e.getMessage());
                }
            }
        }
        CampPlace.removeChests(saved, world);
        List<Integer> sky = saved.getIntegerList("sky");
        if (!sky.isEmpty()) {
            int radius = sky.get(3);
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    for (int y = 0; y <= sky.get(4); y++) {
                        Block block = world.getBlockAt(sky.get(0) + x, sky.get(1) + y, sky.get(2) + z);
                        if (!block.isEmpty()) block.setType(Material.AIR, false);
                    }
                }
            }
        }
        record.setPlace(null);
    }

    // ---------------------------------------------------------------- Winning and losing

    @Override
    public void onWin(TrialGame game, List<Player> winners) {
        compass.pointTo(null, null);
        record.setChosen(null);
        record.setLost(null);
        record.setNextDay(gameManager.nightsPassed() + 1);
        Bukkit.broadcast(Component.text(game.trial.title() + " is won! ", NamedTextColor.GREEN)
            .append(Component.text("This world has the " + game.trial.prize().title() + " now, in every run. Everyone gets their own.", NamedTextColor.AQUA)));
        relics.win(game.trial.prize());
        Bukkit.broadcast(left().isEmpty() ? Component.text("You've won every trial in this world!", NamedTextColor.GOLD) : Component.text(IN_THE_MORNING, NamedTextColor.GRAY));
    }

    /** However they lost it, and however many of them were defeated, it counts as one death. */
    @Override
    public void onLoss(TrialGame game) {
        putBack(game);
        if (!gameManager.isWorldReady()) return; // The run is over anyway
        int tomorrow = gameManager.nightsPassed() + 1;
        record.setNextDay(tomorrow);
        gameManager.countAsDeath();
        String stronger = gameManager.mobMultiplier + "x health and damage";
        Bukkit.broadcast(Component.text(game.trial.title() + " is lost. ", NamedTextColor.RED)
            .append(Component.text("That counts as a death: " + (gameManager.isActive(Handicap.CALM) ? "monsters will have " + stronger + " after the calm start." : "monsters now have " + stronger + "."), NamedTextColor.YELLOW)));
        if (gameManager.getAugmentsPerDay() > 0 && gameManager.getHandicapNights(Handicap.CALM) <= tomorrow) {
            gameManager.addExtraAugment(tomorrow);
            Bukkit.broadcast(Component.text("Tomorrow has one more augment than usual.", NamedTextColor.YELLOW));
        }
        Bukkit.broadcast(Component.text("It goes back in the shuffle, so you may see it again later. " + IN_THE_MORNING, NamedTextColor.GRAY));
    }

    @Override
    public void onCalledOff(TrialGame game) {
        putBack(game);
        Bukkit.broadcast(Component.text(game.trial.title() + " is off. That doesn't count as losing, so you can choose again right away.", NamedTextColor.YELLOW));
    }

    private void putBack(TrialGame game) {
        compass.pointTo(null, null);
        record.setChosen(null);
        record.setLost(game.trial);
    }

    @Override
    public void onPlaceChange(TrialGame game) {
        ConfigurationSection saved = record.place();
        game.place.save(saved);
        record.setPlace(saved);
    }

    // ---------------------------------------------------------------- What happens in there

    /** Whether someone may use this relic where they are now. */
    boolean allows(Player player, Relic relic) {
        TrialGame game = find(other -> other.place.isInRoom(player.getLocation()));
        return game == null || game.allows(relic);
    }

    /** Takes whoever stands on the pad up to the trial. */
    private void liftPlayers() {
        for (TrialGame game : games()) {
            if (game.place instanceof SkyPlace sky && (game != current || gameManager.isWorldReady())) liftPlayers(game, sky);
        }
    }

    private void liftPlayers(TrialGame game, SkyPlace sky) {
        World world = sky.pad().getWorld();
        if (world.isChunkLoaded(sky.pad().getX() >> 4, sky.pad().getZ() >> 4)) {
            world.spawnParticle(org.bukkit.Particle.END_ROD, sky.pad().getLocation().add(0.5, 4, 0.5), 6, 0.4, 3, 0.4, 0);
        }
        for (Player player : world.getPlayers()) {
            if (!sky.isOnPad(player.getLocation()) || !gameManager.canUseAbilities(player) || gameManager.isFighting(player)) continue;
            if (!game.isOpen()) continue;
            if (game.isFighting()) {
                player.sendActionBar(Component.text("It has already started without you", NamedTextColor.RED));
                continue;
            }
            player.leaveVehicle();
            player.setFallDistance(0);
            player.teleport(sky.start());
            player.playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1, 0.8f);
            player.sendMessage(Component.text("Jump off to go back down.", NamedTextColor.GRAY));
        }
    }

    @EventHandler
    public void onClickAltar(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        if (block == null || event.getAction() == Action.PHYSICAL) return;
        if (player.getGameMode() == GameMode.SPECTATOR) return; // A Miner in the middle of x-ray
        TrialGame fight = gameOf(player);
        if (fight != null && event.getHand() == EquipmentSlot.HAND && fight.onClick(player, block)) {
            event.setCancelled(true);
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        TrialGame game = find(other -> other.place.isAltar(block));
        if (game == null || !gameManager.canUseAbilities(player)) return;
        event.setCancelled(true);
        game.tryToStart(player);
    }

    /** Not by opening what's only there for the trial. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (!(event.getInventory().getLocation() instanceof Location location) || location.getBlock().getType() == Material.ENDER_CHEST) return;
        if (find(game -> game.place.contains(location) && game.place.isOwnBlock(location.getBlock())) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClickGuest(PlayerInteractEntityEvent event) {
        TrialGame game = find(other -> other.isGuest(event.getRightClicked()));
        if (game == null) return;
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND && game.isFighting(event.getPlayer())) game.onClick(event.getPlayer(), event.getRightClicked());
    }

    /** Treasure and so on is taken by clicking it. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (find(game -> game.isProp(event.getBlock())) != null) event.setCancelled(true);
    }

    /** Food from the trial is for the customers. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        if (LentItems.isLent(event.getItem()) && gameOf(event.getPlayer()) != null) event.setCancelled(true);
    }

    /** Runs first, so that nothing else notices that someone died. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        TrialGame game = gameOf(event.getEntity());
        if (game == null) return;
        event.setCancelled(true);
        event.setReviveHealth(game.defeat(event.getEntity()));
    }

    /** Whoever practices is already back where they were. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (current == null) return;
        current.onQuit(event.getPlayer());
        // It may be gone when they come back, and then they'd be stuck in the ground or fall out of the sky
        if (current.place.contains(event.getPlayer().getLocation())) event.getPlayer().teleport(current.place.exit());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMonsterDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!Arenas.isArenaMob(entity)) return;
        TrialGame host = find(game -> game.isGuest(entity));
        if (host != null) {
            event.getDrops().clear();
            host.onGuestDeath(entity);
        } else games().forEach(game -> game.onMonsterDeath(entity));
    }

    /** Only monsters that belong to it get to be in there, and ones a Trapper lets out of an egg. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof Enemy) || Arenas.isArenaMob(entity) || entity.getPersistentDataContainer().has(TrapperRole.TRAPPED)) return;
        TrialGame game = find(other -> other.place.contains(event.getLocation()));
        if (game == null) return;
        boolean partOfIt = event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.SLIME_SPLIT || event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.SPELL;
        if (partOfIt && game.isFighting() && entity instanceof Mob monster) game.takeIn(monster);
        else event.setCancelled(true);
    }

    /** The trial in the sky that this is in, or null. */
    private TrialGame skyGameAt(Entity entity) {
        return find(game -> game.place instanceof SkyPlace sky && sky.isInRoom(entity.getLocation()));
    }

    boolean isInSky(Entity entity) {
        return skyGameAt(entity) != null;
    }

    /** Falling has its own price there, and only for falling off. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if ((event.getCause() == EntityDamageEvent.DamageCause.FALL || event.getCause() == EntityDamageEvent.DamageCause.FLY_INTO_WALL) && event.getEntity() instanceof Player && isInSky(event.getEntity())) event.setCancelled(true);
    }

    /** These would get someone past everything. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent event) {
        if (!event.isGliding()) return;
        TrialGame game = skyGameAt(event.getEntity());
        if (game != null && !game.allowsGliding()) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onRiptide(PlayerRiptideEvent event) {
        if (!isInSky(event.getPlayer())) return;
        event.setCancelled(true);
        event.getPlayer().sendActionBar(Component.text("That doesn't work here", NamedTextColor.RED));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onThrow(ProjectileLaunchEvent event) {
        Projectile projectile = event.getEntity();
        if (!(projectile instanceof EnderPearl) && !(projectile instanceof WindCharge)) return;
        if (!(projectile.getShooter() instanceof Player player)) return;
        TrialGame game = skyGameAt(player);
        if (game == null || game.allowsThrowing(projectile)) return;
        event.setCancelled(true);
        player.sendActionBar(Component.text("That doesn't work here", NamedTextColor.RED));
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (event.getTarget() == null || !(event.getEntity() instanceof Mob monster) || !Arenas.isTrialMob(monster)) return;
        TrialGame game = find(other -> other.hasMonster(monster));
        if (game == null) game = current;
        if (game != null && !game.mayTarget(monster, event.getTarget())) event.setCancelled(true);
    }

    /** Shulkers would leave their post. */
    @EventHandler(ignoreCancelled = true)
    public void onTeleport(EntityTeleportEvent event) {
        if (event.getEntity() instanceof Shulker && Arenas.isTrialMob(event.getEntity())) event.setCancelled(true);
    }

    /** Players can't hurt each other there, whether it has started or not. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHurtTeammate(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !(event.getDamageSource().getCausingEntity() instanceof Player attacker) || attacker.equals(player)) return;
        if (MeleeDamageListener.isMagic(event) && gameManager.getRole(player) instanceof UndeadRole) return; // That heals them
        if (find(game -> game.isFighting(player) || game.place.isInRoom(player.getLocation())) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity mob) || !Arenas.isArenaMob(mob)) return;
        // Rain hurts blazes, and nobody should win because of the weather
        if (event.getCause() == EntityDamageEvent.DamageCause.DROWNING && !mob.isInWater()) {
            if (!games().isEmpty()) event.setCancelled(true);
            return;
        }
        TrialGame host = find(game -> game.isGuest(mob));
        if (host != null) host.onGuestHurt(mob, event);
        else games().forEach(game -> game.onMonsterHurt(mob, event));
    }
}
