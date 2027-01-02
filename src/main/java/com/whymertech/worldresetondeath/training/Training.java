package com.whymertech.worldresetondeath.training;

import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent;
import com.whymertech.worldresetondeath.Ambushes;
import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.listeners.LobbyItemListener;
import com.whymertech.worldresetondeath.roles.AbilitiesResetEvent;
import com.whymertech.worldresetondeath.roles.GenericRole;
import com.whymertech.worldresetondeath.roles.Role;
import com.whymertech.worldresetondeath.trials.PracticeTrial;
import com.whymertech.worldresetondeath.trials.Relic;
import com.whymertech.worldresetondeath.trials.Relics;
import com.whymertech.worldresetondeath.trials.Trial;
import com.whymertech.worldresetondeath.trials.Trials;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BrewingStartEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerStatisticIncrementEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * A world of its own where players try roles and relics, each in their own room. Nothing that happens there counts, and
 * what they had before is in a file until they get it back.
 */
public final class Training implements Listener, TabExecutor {

    public static final String WORLD_NAME = "training";
    static final int MOST_PLAYERS = 4;
    /** What the one in the yard likes. Farmers do, too. */
    public static final Material STAND_IN_FOOD = Yard.STAND_IN_FOOD;
    private static final int MOST_ROOMS = 6;
    private static final int TICKS_UNTIL_REMOVED = 60 * 20;
    private static final String FIRST_ROLE = "Adventurer";
    private static final int BREWING_TICKS = 60;
    private static final int FISHING_TICKS = 20;
    private static final long NOON = 6000;
    private static final long MIDNIGHT = 18000;
    /** These would take them out of their room, or change something in the run. */
    private static final Set<String> NOT_HERE = Set.of("join", "role", "lobby", "challenge", "keep", "trials", "curse");

    private final Plugin plugin;
    private final GameManager gameManager;
    private final Relics relics;
    private final Trials trials;
    private final Ambushes ambushes;
    private final ControlPanel panel = new ControlPanel(this);
    private final Lessons lessons = new Lessons(this);
    private final File folder;
    private final TrainingRoom[] rooms = new TrainingRoom[MOST_ROOMS];
    private final Map<UUID, Practice> practices = new HashMap<>();
    /** Whoever waits for a room, and where they want to start in it. */
    private final Map<UUID, Spot> queue = new LinkedHashMap<>();
    private World world;
    /** Where the one stands who knows about roles, or null if they aren't in the lobby. */
    private Supplier<Location> coach = () -> null;

    public Training(Plugin plugin, GameManager gameManager, Trials trials, Ambushes ambushes) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.relics = trials.relics();
        this.trials = trials;
        this.ambushes = ambushes;
        this.folder = new File(plugin.getDataFolder(), "training");
    }

    public void start() {
        Yard.prepare();
        world = Bukkit.createWorld(new WorldCreator(WORLD_NAME).generator(new VoidGenerator()).generateStructures(false));
        world.setAutoSave(false); // Rooms are built again every time
        world.setDifficulty(Difficulty.HARD);
        // Always night, or monsters would burn. Players see the time that their room has
        world.setGameRule(GameRules.ADVANCE_TIME, false);
        world.setFullTime(MIDNIGHT);
        world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        world.setStorm(false);
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.SPAWN_PHANTOMS, false);
        world.setGameRule(GameRules.SPAWN_PATROLS, false);
        world.setGameRule(GameRules.SPAWN_WANDERING_TRADERS, false);
        world.setGameRule(GameRules.RAIDS, false);
        world.setGameRule(GameRules.RANDOM_TICK_SPEED, 0);
        world.setGameRule(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0);
        world.setGameRule(GameRules.KEEP_INVENTORY, true);
        world.setGameRule(GameRules.LOCATOR_BAR, false);

        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(panel, plugin);
        lessons.start();
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
        Bukkit.getScheduler().runTaskTimer(plugin, this::keepInside, 5, 5);
        gameManager.setTraining(this);
    }

    /** Everyone gets their things before they're saved with the server. */
    public void shutDown() {
        for (Practice practice : List.copyOf(practices.values())) end(practice, false, true);
    }

    public void setCoach(Supplier<Location> coach) {
        this.coach = coach;
    }

    Plugin plugin() {
        return plugin;
    }

    GameManager gameManager() {
        return gameManager;
    }

    Trials trials() {
        return trials;
    }

    Ambushes ambushes() {
        return ambushes;
    }

    Lessons lessons() {
        return lessons;
    }

    // ---------------------------------------------------------------- Questions about players

    public boolean isIn(Player player) {
        return practices.containsKey(player.getUniqueId());
    }

    Practice practiceOf(Player player) {
        return practices.get(player.getUniqueId());
    }

    public Role getRole(Player player) {
        return practiceOf(player).role;
    }

    public boolean isNight(Player player) {
        return isNight(practiceOf(player));
    }

    public boolean isInRain(Player player) {
        return practiceOf(player).room.rain && player.getLocation().getBlock().getLightFromSky() >= 15;
    }

    private static boolean isNight(Practice practice) {
        return practice.room.night || practice.area.isAlwaysNight();
    }

    /** Whether it makes sense to show where monsters could come from. */
    public boolean hasDarkSpots(Player player) {
        return practiceOf(player).area instanceof Street;
    }

    /** Someone to heal who isn't a player, or null. */
    public LivingEntity getStandIn(Player player) {
        return practiceOf(player).area instanceof Yard yard && yard.isReady() ? yard.standIn() : null;
    }

    public List<Player> othersInRoom(Player player) {
        return practiceOf(player).room.playersInside().stream().filter(other -> !other.equals(player) && gameManager.canUseAbilities(other)).toList();
    }

    public Set<Relic> relicsOf(Player player) {
        return practiceOf(player).relics;
    }

    public Set<Relic> charmsTakenOutBy(Player player) {
        return practiceOf(player).takenOut;
    }

    public int relicStrength(Player player) {
        return practiceOf(player).room.relicStrength;
    }

    public Inventory backpackOf(Player player) {
        return practiceOf(player).backpack;
    }

    /** Where nobody can see it, for the brewing stand of a Mad Scientist. */
    public Chunk hiddenChunk(Player player) {
        return practiceOf(player).room.hiddenChunk();
    }

    // ---------------------------------------------------------------- Going there

    /** Why this player can't go there now, or null if they can. */
    private String whyNot(Player player) {
        if (isIn(player)) return "You're already there.";
        if (gameManager.isResetting()) return "A new world is being made. Try again in a moment.";
        if (player.isDead()) return "Not right now.";
        if (gameManager.isFighting(player)) return "Finish this fight first.";
        boolean alive = gameManager.playerHasJoined(player) && !gameManager.isDead(player);
        if (alive && !player.isOp()) return "You're alive in the run, and the others need you. You can practice before a run, or while you wait to be revived.";
        return null;
    }

    /** Takes them there, whether they're already in a room or not. */
    void go(Player player, Spot spot) {
        if (spot.trial() != null && !PracticeTrial.allowedFor(player).contains(spot.trial())) {
            player.sendMessage(Component.text("You have to face " + spot.trial().title() + " for real.", NamedTextColor.RED));
            return;
        }
        if (isIn(player)) {
            travel(practiceOf(player), spot);
            return;
        }
        String problem = whyNot(player);
        if (problem != null) {
            player.sendMessage(Component.text(problem, NamedTextColor.RED));
            return;
        }
        for (TrainingRoom room : rooms) {
            if (room == null || !room.owner.equals(player.getUniqueId())) continue;
            letIn(player, room, spot);
            return;
        }
        // Not even if there's a free one, as long as others are waiting
        if (!queue.isEmpty() || !openRoom(player, spot)) {
            queue.put(player.getUniqueId(), spot);
            tellPlace(player);
        }
    }

    private void tellPlace(Player player) {
        int place = new ArrayList<>(queue.keySet()).indexOf(player.getUniqueId()) + 1;
        player.sendMessage(Component.text("All training rooms are taken. You're number " + place + " in line, and go there on your own when it's your turn.", NamedTextColor.YELLOW));
    }

    /** Returns false if there's no place for another room. */
    private boolean openRoom(Player player, Spot spot) {
        int number = -1;
        for (int i = 0; i < MOST_ROOMS && number < 0; i++) {
            if (rooms[i] == null) number = i;
        }
        for (int i = 0; i < MOST_ROOMS && number < 0; i++) {
            if (!rooms[i].players.isEmpty() || rooms[i].isExpected()) continue;
            rooms[i].remove(); // Someone left it a moment ago
            number = i;
        }
        if (number < 0) return false;
        rooms[number] = new TrainingRoom(this, world, number, player.getUniqueId());
        letIn(player, rooms[number], spot);
        return true;
    }

    /** As soon as the part of the room that they go to is there. */
    private void letIn(Player player, TrainingRoom room, Spot spot) {
        Area area = room.area(spot.scene());
        if (!area.isReady()) player.sendMessage(Component.text("Building your training room...", NamedTextColor.GRAY));
        room.arriving.put(player.getUniqueId(), spot);
        area.whenReady(() -> {
            if (room.arriving.remove(player.getUniqueId(), spot) && player.isOnline()) enterSoon(player, room, spot);
        });
    }

    /** Players can't be moved safely in the middle of whatever they did to get here. */
    private void enterSoon(Player player, TrainingRoom room, Spot spot) {
        room.entering++;
        Bukkit.getScheduler().runTask(plugin, () -> {
            room.entering--;
            if (player.isOnline()) enter(player, room, spot);
        });
    }

    /** To another part of the room that they're in. */
    private void travel(Practice practice, Spot spot) {
        Player player = practice.player;
        Area area = practice.room.area(spot.scene());
        if (area == practice.area && isBusy(player)) return; // It would take them out of the trial
        practice.goingTo = spot;
        player.closeInventory();
        if (!area.isReady()) player.sendMessage(Component.text("Building the " + spot.scene().title().toLowerCase(Locale.ROOT) + "...", NamedTextColor.GRAY));
        area.whenReady(() -> Bukkit.getScheduler().runTask(plugin, () -> {
            // They may have left, or gone somewhere else
            if (practiceOf(player) == practice && practice.goingTo == spot && area.isReady()) arrive(practice, area, spot);
        }));
    }

    private void arrive(Practice practice, Area area, Spot spot) {
        Player player = practice.player;
        Area before = practice.area;
        practice.goingTo = null;
        if (before != area) {
            lessons.stop(practice);
            before.onLeave(practice);
            practice.area = area;
        }
        player.leaveVehicle();
        player.setFallDistance(0);
        player.setVelocity(new Vector());
        player.teleport(area.standOn(spot.place(), spot.yaw()));
        ControlPanel.giveItems(player, area.hasPanel());
        updateSky(practice);
        arrived(practice, spot);
        if (before == area) return;
        for (Player other : practice.room.playersInside()) {
            if (other.equals(player) || practiceOf(other).area == area) continue;
            other.sendMessage(Component.text(player.getName() + " went to the " + area.scene.title().toLowerCase(Locale.ROOT) + ". ", NamedTextColor.YELLOW)
                .append(Component.text("[Go there too]", NamedTextColor.GREEN, TextDecoration.BOLD).clickEvent(ClickEvent.runCommand("/training " + area.scene.key()))));
        }
    }

    private void arrived(Practice practice, Spot spot) {
        practice.area.onArrive(practice);
        if (practice.area instanceof Yard && spot.equals(Yard.START) && !practice.hasLearned) practice.wantsLesson = true;
        if (practice.area instanceof TrialGround ground) {
            if (spot.trial() != null) ground.choose(practice.player, spot.trial());
            else if (ground.trial() == null || ground.playersInside().size() == 1) panel.openTrials(practice.player);
        }
    }

    private File fileOf(UUID uuid) {
        return new File(folder, uuid + ".yml");
    }

    private void enter(Player player, TrainingRoom room, Spot spot) {
        String problem = whyNot(player);
        if (problem == null && (rooms[room.number] != room || !room.area(spot.scene()).isReady())) problem = "That room isn't there anymore.";
        if (problem == null && room.players.size() >= MOST_PLAYERS) problem = "That room is full.";
        if (problem != null) {
            player.sendMessage(Component.text(problem, NamedTextColor.RED));
            return;
        }
        // Everything they're still owed, such as blocks that weren't used for a building
        new AbilitiesResetEvent(player).callEvent();
        player.closeInventory();
        player.leaveVehicle();
        player.eject();
        removeThrown(player);

        SavedPlayer saved;
        try {
            saved = SavedPlayer.save(player, fileOf(player.getUniqueId()), gameManager);
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Couldn't save what " + player.getName() + " has, so they can't practice", e);
            player.sendMessage(Component.text("Your things couldn't be saved, so it's safer to stay here. An operator can find out why in the server's log.", NamedTextColor.RED));
            return;
        }
        Role runRole = gameManager.getRole(player);
        queue.remove(player.getUniqueId());
        room.invited.remove(player.getUniqueId());
        Practice practice = new Practice(player, room, saved, room.area(spot.scene()));
        practices.put(player.getUniqueId(), practice);
        room.players.add(player.getUniqueId());

        setRole(practice, runRole == null ? FIRST_ROLE : runRole.name());
        if (!player.teleport(practice.area.standOn(spot.place(), spot.yaw()))) {
            end(practice, false, false);
            player.sendMessage(Component.text("That didn't work. You have all your things back.", NamedTextColor.RED));
            return;
        }
        updateSky(practice);
        player.sendMessage(Component.text("Welcome to the training ground! ", NamedTextColor.GOLD, TextDecoration.BOLD)
            .append(Component.text("Nothing here counts, and you can't really die. Your own things are safe. "
                + (practice.area.hasPanel() ? "Use the control panel in your hotbar for everything, and the barrier next to it to leave." : "Use the barrier in your hotbar to leave."), NamedTextColor.YELLOW).decoration(TextDecoration.BOLD, false)));
        arrived(practice, spot);
        if (spot.equals(Yard.START) && room.owner.equals(player.getUniqueId())) panel.openRoles(player);
    }

    private static void removeThrown(Player player) {
        player.getEnderPearls().forEach(Entity::remove); // They'd pull the player back
        if (player.getFishHook() != null) player.getFishHook().remove();
    }

    private static void clear(Player player) {
        player.closeInventory();
        player.getInventory().clear();
        player.setItemOnCursor(null);
        player.getEnderChest().clear();
        player.getActivePotionEffects().forEach(effect -> player.removePotionEffect(effect.getType()));
        player.setLevel(30);
        player.setExp(0);
        player.setGameMode(GameMode.SURVIVAL);
        player.setInvulnerable(false);
        player.setAllowFlight(false);
        player.setFireTicks(0);
        player.setFreezeTicks(0);
        player.setFallDistance(0);
        player.setAbsorptionAmount(0);
        player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(20);
    }

    // ---------------------------------------------------------------- Roles and relics

    String menuName(Role role) {
        return LobbyItemListener.icons().keySet().stream().filter(name -> isSameRole(name, role.name())).findFirst().orElse(role.name());
    }

    private static boolean isSameRole(String one, String other) {
        return one.replace(" ", "").equalsIgnoreCase(other.replace(" ", ""));
    }

    List<String> summaryOf(Player player, String role) {
        return gameManager.getRoleFromName(player, role).summary();
    }

    /** Starts over with what this role has at the start of a run. Relics stay. */
    private void setRole(Practice practice, String name) {
        Player player = practice.player;
        lessons.stop(practice);
        new AbilitiesResetEvent(player).callEvent();
        if (practice.role != null) practice.role.resetPlayer();
        GenericRole.removeAbilities(player);
        clear(player);
        practice.role = gameManager.getRoleFromName(player, name);
        ControlPanel.giveItems(player, practice.area.hasPanel());
        practice.role.prepareForTraining();
        relics.check(player);
        refresh(practice);
    }

    /** In a practice trial, they'd lose what they've borrowed. Returns whether that's what they're in. */
    boolean isBusy(Player player) {
        if (!gameManager.isFighting(player)) return false;
        player.sendMessage(Component.text("Not in the middle of a fight.", NamedTextColor.RED));
        return true;
    }

    void changeRole(Player player, String name) {
        if (isBusy(player)) return;
        Practice practice = practiceOf(player);
        setRole(practice, name);
        practice.hasLearned = false;
        practice.wantsLesson = practice.area instanceof Yard;
        GenericRole.describe(practice.role, player);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
    }

    void refresh(Practice practice) {
        Player player = practice.player;
        player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
        player.setFoodLevel(20);
        player.setSaturation(20);
        player.setFireTicks(0);
        player.setRemainingAir(player.getMaximumAir());
    }

    void makeReady(Player player) {
        new AbilitiesResetEvent(player).callEvent();
        clearCooldowns(player);
        player.sendActionBar(Component.text("Everything is ready again", NamedTextColor.GREEN));
    }

    private static void clearCooldowns(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && !item.isEmpty() && player.hasCooldown(item)) player.setCooldown(item, 0);
        }
        for (Material type : Material.values()) {
            if (!type.isLegacy() && type.isItem() && !type.isAir() && player.hasCooldown(type)) player.setCooldown(type, 0);
        }
    }

    void updateRelics(TrainingRoom room) {
        room.playersInside().forEach(relics::check);
    }

    private void toggleRelic(Player player, Relic relic) {
        Practice practice = practiceOf(player);
        if (practice.relics.remove(relic)) {
            practice.takenOut.remove(relic);
            player.playSound(player.getLocation(), Sound.BLOCK_VAULT_INSERT_ITEM, 1, 1);
            player.sendActionBar(Component.text("You put the " + relic.title() + " back", NamedTextColor.GRAY));
        } else {
            if (relic.kind() != Relic.Kind.CHARM && player.getInventory().firstEmpty() < 0) {
                player.sendMessage(Component.text("Make some room in your inventory for the " + relic.title() + " first.", NamedTextColor.RED));
                return;
            }
            practice.relics.add(relic);
            if (relic.kind() == Relic.Kind.CHARM) practice.takenOut.add(relic); // So they can use it right away
            player.playSound(player.getLocation(), Sound.BLOCK_VAULT_EJECT_ITEM, 1, 1);
            player.sendMessage(Component.text(relic.title() + ": ", NamedTextColor.AQUA).append(Component.text(relic.description(), NamedTextColor.GRAY)));
        }
        relics.check(player);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onClickStand(PlayerInteractEntityEvent event) {
        if (clickStand(event.getPlayer(), event.getRightClicked())) event.setCancelled(true);
    }

    /** Players try both buttons. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHitStand(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player) clickStand(player, event.getEntity());
    }

    private boolean clickStand(Player player, Entity entity) {
        Practice practice = practiceOf(player);
        Relic relic = practice == null || player.getGameMode() != GameMode.SURVIVAL || !(practice.area instanceof Yard yard) ? null : yard.relicOf(entity);
        if (relic != null) toggleRelic(player, relic);
        return relic != null;
    }

    // ---------------------------------------------------------------- In the room

    void updateSky(TrainingRoom room) {
        room.practices().forEach(Training::updateSky);
    }

    private static void updateSky(Practice practice) {
        practice.player.setPlayerTime(isNight(practice) ? MIDNIGHT : NOON, false);
        practice.player.setPlayerWeather(practice.room.rain ? WeatherType.DOWNFALL : WeatherType.CLEAR);
    }

    void startOver(Player player) {
        Practice practice = practiceOf(player);
        if (!practice.room.owner.equals(player.getUniqueId())) {
            player.sendMessage(Component.text("Only whoever's room this is can do that.", NamedTextColor.RED));
            return;
        }
        if (!practice.area.isReady()) return;
        if (practice.area instanceof Yard) practice.room.clearHidden();
        buildAgain(practice.area);
    }

    /** Everyone who's there waits at the start of it. */
    void buildAgain(Area area) {
        List<Practice> inside = area.practicesInside();
        for (Practice practice : inside) {
            lessons.stop(practice);
            area.onLeave(practice);
            practice.player.closeInventory();
            practice.player.setFallDistance(0);
            practice.player.teleport(area.startLocation());
            practice.player.sendActionBar(Component.text("Everything is being put back...", NamedTextColor.YELLOW));
        }
        area.build();
        area.whenReady(() -> area.practicesInside().forEach(practice -> {
            practice.player.sendActionBar(Component.text("The room is like new", NamedTextColor.GREEN));
            area.onArrive(practice);
        }));
    }

    private void keepInside() {
        for (Practice practice : List.copyOf(practices.values())) {
            Player player = practice.player;
            // Practice trials have their own rules about that
            if (!player.getWorld().equals(world) || gameManager.isFighting(player) || practice.area.contains(player.getLocation())) continue;
            player.setFallDistance(0);
            player.teleport(practice.area.startLocation());
        }
    }

    private void everySecond() {
        for (Practice practice : List.copyOf(practices.values())) {
            if (!practice.player.getWorld().equals(world)) end(practice, false, false);
            else ControlPanel.giveItems(practice.player, practice.area.hasPanel());
        }
        for (Player player : world.getPlayers()) {
            // Operators may look around in creative
            if (!isIn(player) && player.getGameMode() == GameMode.SURVIVAL) player.teleport(GameManager.getLobbySpawnLocation());
        }
        for (int i = 0; i < MOST_ROOMS; i++) {
            TrainingRoom room = rooms[i];
            if (room == null) continue;
            room.everySecond();
            if (!room.players.isEmpty() || room.isExpected()) room.emptySince = Bukkit.getCurrentTick();
            else if (Bukkit.getCurrentTick() - room.emptySince > TICKS_UNTIL_REMOVED) {
                room.remove();
                rooms[i] = null;
            }
        }
        for (UUID uuid : List.copyOf(queue.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || whyNot(player) != null) queue.remove(uuid);
            else if (openRoom(player, queue.get(uuid))) queue.remove(uuid);
            else break;
        }
    }

    // ---------------------------------------------------------------- Friends

    List<Player> invitable(Player player) {
        return Bukkit.getOnlinePlayers().stream().filter(other -> !other.equals(player) && whyNot(other) == null).map(Player.class::cast).toList();
    }

    void invite(Player player, Player friend) {
        TrainingRoom room = practiceOf(player).room;
        String problem = friend.equals(player) ? "That's you." : whyNot(friend) != null ? friend.getName() + " can't come right now." : room.players.size() >= MOST_PLAYERS ? "Your room is full." : null;
        if (problem != null) {
            player.sendMessage(Component.text(problem, NamedTextColor.RED));
            return;
        }
        room.invited.add(friend.getUniqueId());
        player.sendMessage(Component.text("You invited " + friend.getName() + ".", NamedTextColor.GREEN));
        friend.sendMessage(Component.text(player.getName() + " invites you to practice together. ", NamedTextColor.GOLD)
            .append(Component.text("[Go there]", NamedTextColor.GREEN, TextDecoration.BOLD).clickEvent(ClickEvent.runCommand("/training join " + player.getName()))));
    }

    private void joinFriend(Player player, String name) {
        Player friend = Bukkit.getPlayerExact(name);
        Practice practice = friend == null ? null : practiceOf(friend);
        if (practice == null || !practice.room.invited.contains(player.getUniqueId())) {
            player.sendMessage(Component.text(name + " hasn't invited you, or isn't there anymore.", NamedTextColor.RED));
            return;
        }
        letIn(player, practice.room, practice.area.start());
    }

    // ---------------------------------------------------------------- Going back

    void leaveSoon(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) leave(player);
        });
    }

    /** Brings someone back to where they were, with everything they had. */
    public void leave(Player player) {
        Practice practice = practiceOf(player);
        if (practice != null) end(practice, true, false);
    }

    /** The same, but someone who came from the lobby ends up where they can find out more. */
    void leaveToCoach(Player player) {
        leave(player);
        Location place = coach.get();
        if (place != null && player.getWorld().equals(place.getWorld())) player.teleport(place);
    }

    /** The same, but for when they're moved somewhere else right after this. */
    public void giveBack(Player player) {
        Practice practice = practiceOf(player);
        if (practice != null) end(practice, false, false);
    }

    /** For the end of a run. */
    public void giveEverythingBack() {
        for (Practice practice : List.copyOf(practices.values())) end(practice, false, false);
    }

    /**
     * @param move whether they go back to where they were
     * @param keepFile whether the rest has to happen when they log in again
     */
    private void end(Practice practice, boolean move, boolean keepFile) {
        Player player = practice.player;
        lessons.stop(practice);
        practice.area.onLeave(practice); // They may be in a practice trial, with things they've borrowed
        new AbilitiesResetEvent(player).callEvent(); // While they still have their practice role
        player.closeInventory();
        practice.role.resetPlayer();
        GenericRole.removeAbilities(player);
        removeThrown(player);
        clearCooldowns(player);
        practices.remove(player.getUniqueId());
        practice.room.players.remove(player.getUniqueId());
        practice.room.emptySince = Bukkit.getCurrentTick();
        player.resetPlayerTime();
        player.resetPlayerWeather();

        giveBack(player, practice.saved, move, keepFile);
    }

    private void giveBack(Player player, SavedPlayer saved, boolean move, boolean keepFile) {
        player.eject();
        player.leaveVehicle();
        saved.giveBack(player);
        if (keepFile) return;
        if (move) {
            player.teleport(saved.location());
            player.setFallDistance(0);
        }
        player.saveData(); // Only then it's safe to do without the file
        putAway(player.getUniqueId());
    }

    /** The last one of each player stays, in case something went wrong. */
    private void putAway(UUID uuid) {
        Path file = fileOf(uuid).toPath();
        try {
            Path old = folder.toPath().resolve("given-back");
            Files.createDirectories(old);
            if (Files.exists(file)) Files.move(file, old.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Couldn't put away " + file + ". Delete it, or that player gets those things again", e);
        }
    }

    /** They logged off in there, or the server stopped. Before anything else looks at what they have. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        File file = fileOf(player.getUniqueId());
        if (!file.exists()) return;
        try {
            SavedPlayer saved = SavedPlayer.load(file);
            if (saved.isFromOldRun(gameManager)) putAway(player.getUniqueId()); // That run is over, and so are their things from it
            else giveBack(player, saved, true, false);
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Couldn't give " + player.getName() + " back what's in " + file, e);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        queue.remove(event.getPlayer().getUniqueId());
        Practice practice = practiceOf(event.getPlayer());
        if (practice != null) end(practice, false, true);
    }

    /** However they got out of there, they can't bring anything. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChangeWorld(PlayerChangedWorldEvent event) {
        Practice practice = practiceOf(event.getPlayer());
        if (practice != null && !event.getPlayer().getWorld().equals(world)) end(practice, false, false);
    }

    // ---------------------------------------------------------------- Rules

    /** Nobody dies. They're back at the start, like new. A practice trial takes care of it first. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        Practice practice = practiceOf(player);
        if (practice == null) return;
        event.setCancelled(true);
        event.setReviveHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (practiceOf(player) != practice) return;
            player.setVelocity(new Vector());
            player.setFallDistance(0);
            player.teleport(practice.area.startLocation());
            player.getActivePotionEffects().forEach(effect -> player.removePotionEffect(effect.getType()));
            practice.role.addEffects();
            refresh(practice);
            player.sendActionBar(Component.text("In a run, you'd be dead now", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_BREATH, 1, 0.8f);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onStatistic(PlayerStatisticIncrementEvent event) {
        if (isIn(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!isIn(event.getPlayer())) return;
        String command = event.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        if (!NOT_HERE.contains(command.substring(command.indexOf(':') + 1))) return;
        event.setCancelled(true);
        event.getPlayer().sendMessage(Component.text("Not while you're practicing. Use /training leave first.", NamedTextColor.RED));
    }

    /** Ghosts of Miners could follow someone into the run. */
    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE && isIn(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        if (isIn(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEntityPortal(EntityPortalEvent event) {
        if (event.getFrom().getWorld().equals(world)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onCreatePortal(PortalCreateEvent event) {
        if (event.getWorld().equals(world)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSleep(PlayerBedEnterEvent event) {
        if (isIn(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSetSpawn(PlayerSetSpawnEvent event) {
        if (isIn(event.getPlayer())) event.setCancelled(true);
    }

    private TrainingRoom roomAt(int x) {
        int number = Math.floorDiv(x + TrainingRoom.APART / 2, TrainingRoom.APART);
        return number < 0 || number >= MOST_ROOMS ? null : rooms[number];
    }

    /** The part of a room that this is in, or null. */
    private Area areaAt(Location location) {
        TrainingRoom room = location.getWorld().equals(world) ? roomAt(location.getBlockX()) : null;
        return room == null ? null : room.areas().stream().filter(area -> area.isReady() && area.contains(location)).findFirst().orElse(null);
    }

    private boolean isFixed(Block block) {
        if (!block.getWorld().equals(world)) return false;
        TrainingRoom room = roomAt(block.getX());
        return room == null || room.isFixed(block);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (isFixed(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (isFixed(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent event) {
        if (isFixed(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::isFixed);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::isFixed);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClickDoor(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        Practice practice = practiceOf(event.getPlayer());
        if (practice == null || block == null || !event.getAction().isRightClick() || event.getPlayer().getGameMode() != GameMode.SURVIVAL) return;
        boolean isExit = block.getType() == Material.IRON_DOOR && practice.room.isFixed(block);
        if (!isExit) {
            if (event.getHand() == EquipmentSlot.HAND && practice.area.isReady() && practice.area.onClick(practice, block)) event.setCancelled(true);
            return;
        }
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        leaveSoon(event.getPlayer());
    }

    /** After everything that changes how much it hurts. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHitDummy(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Enemy) || !event.getEntity().getWorld().equals(world)) return;
        if (areaAt(event.getEntity().getLocation()) instanceof Yard yard && yard.isDummy(event.getEntity())) yard.showDamage(event.getFinalDamage());
    }

    /** They only lose health when it's part of the practice. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHurtStandIn(EntityDamageEvent event) {
        if (event.getEntity() instanceof Mannequin && event.getEntity().getWorld().equals(world)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWeaken(EntityPotionEffectEvent event) {
        if (event.getAction() != EntityPotionEffectEvent.Action.ADDED || !event.getModifiedType().equals(PotionEffectType.WEAKNESS)) return;
        if (!(event.getEntity() instanceof Zombie zombie) || !zombie.getWorld().equals(world)) return;
        Area area = areaAt(zombie.getLocation());
        // It can't be removed in the middle of this
        if (area != null) Bukkit.getScheduler().runTask(plugin, () -> {
            if (area.isReady() && zombie.isValid()) area.onWeakened(zombie);
        });
    }

    /** Nobody wants to spend their practice waiting. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onStartBrewing(BrewingStartEvent event) {
        if (event.getBlock().getWorld().equals(world)) event.setBrewingTime(BREWING_TICKS);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCast(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.FISHING && isIn(event.getPlayer())) event.getHook().setWaitTime(FISHING_TICKS, 2 * FISHING_TICKS);
    }

    // ---------------------------------------------------------------- Commands

    private static String keyOf(Trial trial) {
        return trial.name().toLowerCase(Locale.ROOT).replace("_", "");
    }

    /** With or without "the", or null if there's no such trial. */
    private static Trial findTrial(String name) {
        String wanted = name.toLowerCase(Locale.ROOT).replace("_", "");
        return Arrays.stream(Trial.values()).filter(trial -> keyOf(trial).equals(wanted) || ("the" + keyOf(trial)).equals(wanted)).findFirst().orElse(null);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can practice.");
            return true;
        }
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "" -> {
                if (!isIn(player)) go(player, Yard.START);
                else if (practiceOf(player).area.hasPanel()) panel.open(player);
                else player.sendMessage("Use /training leave to go back, or /training yard to try a role.");
            }
            case "leave" -> {
                boolean wasComing = queue.remove(player.getUniqueId()) != null;
                for (TrainingRoom room : rooms) wasComing |= room != null && room.arriving.remove(player.getUniqueId()) != null;
                if (wasComing) player.sendMessage("You're not going there anymore.");
                else if (isIn(player)) leaveSoon(player);
                else player.sendMessage("You're not in a training room.");
            }
            case "relics" -> go(player, Yard.HALL_START);
            case "yard", "graveyard", "street", "first", "trials" -> go(player, Scene.find(action).start());
            case "trial" -> {
                Trial trial = findTrial(String.join("", Arrays.copyOfRange(args, 1, args.length)));
                if (trial == null) player.sendMessage("Which trial? " + PracticeTrial.allowedFor(player).stream().map(Training::keyOf).collect(Collectors.joining(", ")));
                else go(player, TrialGround.START.with(trial));
            }
            case "invite", "join" -> {
                if (args.length != 2) return false;
                Player other = Bukkit.getPlayerExact(args[1]);
                if (action.equals("join")) joinFriend(player, args[1]);
                else if (!isIn(player)) player.sendMessage("Go to a training room first, with /training.");
                else if (other == null) player.sendMessage("There's nobody online called " + args[1] + ".");
                else invite(player, other);
            }
            default -> {
                String role = String.join(" ", args);
                if (gameManager.getRoleFromName(player, role) == null) return false; // Shows the usage message
                if (isIn(player)) changeRole(player, role);
                else player.sendMessage("Go to a training room first, with /training.");
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) {
            return Stream.concat(Stream.of("leave", "first", "yard", "relics", "graveyard", "street", "trials", "trial", "invite", "join"), GameManager.ROLE_NAMES.stream())
                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("trial") && sender instanceof Player player) {
            return PracticeTrial.allowedFor(player).stream().map(Training::keyOf).filter(option -> option.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        return args.length == 2 && Set.of("invite", "join").contains(args[0].toLowerCase(Locale.ROOT)) ? null : List.of(); // null means the names of players
    }
}
