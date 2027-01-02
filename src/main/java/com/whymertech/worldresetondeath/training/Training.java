package com.whymertech.worldresetondeath.training;

import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent;
import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.listeners.LobbyItemListener;
import com.whymertech.worldresetondeath.roles.AbilitiesResetEvent;
import com.whymertech.worldresetondeath.roles.GenericRole;
import com.whymertech.worldresetondeath.roles.Role;
import com.whymertech.worldresetondeath.trials.Relic;
import com.whymertech.worldresetondeath.trials.Relics;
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
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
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
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerStatisticIncrementEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BlockVector;
import org.bukkit.util.Vector;

/**
 * A world of its own where players try roles and relics, each in their own room. Nothing that happens there counts, and
 * what they had before is in a file until they get it back.
 */
public final class Training implements Listener, TabExecutor {

    public static final String WORLD_NAME = "training";
    static final int MOST_PLAYERS = 4;
    private static final int MOST_ROOMS = 6;
    private static final int TICKS_UNTIL_REMOVED = 60 * 20;
    private static final String FIRST_ROLE = "Adventurer";
    private static final long NOON = 6000;
    private static final long MIDNIGHT = 18000;
    /** These would take them out of their room, or change something in the run. */
    private static final Set<String> NOT_HERE = Set.of("join", "role", "lobby", "challenge", "keep", "trials", "curse");

    private final Plugin plugin;
    private final GameManager gameManager;
    private final Relics relics;
    private final ControlPanel panel = new ControlPanel(this);
    private final File folder;
    private final TrainingRoom[] rooms = new TrainingRoom[MOST_ROOMS];
    private final Map<UUID, Practice> practices = new HashMap<>();
    /** Whoever waits for a room, and where they want to start in it. */
    private final Map<UUID, BlockVector> queue = new LinkedHashMap<>();
    private World world;

    public Training(Plugin plugin, GameManager gameManager, Relics relics) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.relics = relics;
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
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
        Bukkit.getScheduler().runTaskTimer(plugin, this::keepInside, 5, 5);
        gameManager.setTraining(this);
    }

    /** Everyone gets their things before they're saved with the server. */
    public void shutDown() {
        for (Practice practice : List.copyOf(practices.values())) end(practice, false, true);
    }

    Plugin plugin() {
        return plugin;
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
        return practiceOf(player).room.night;
    }

    public boolean isInRain(Player player) {
        return practiceOf(player).room.rain && player.getLocation().getBlock().getLightFromSky() >= 15;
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

    private void go(Player player, BlockVector start) {
        String problem = whyNot(player);
        if (problem != null) {
            player.sendMessage(Component.text(problem, NamedTextColor.RED));
            return;
        }
        for (TrainingRoom room : rooms) {
            if (room == null || !room.owner.equals(player.getUniqueId())) continue;
            if (room.isReady()) enterSoon(player, room, start);
            else {
                room.arriving.put(player.getUniqueId(), start);
                player.sendMessage(Component.text("Your room is almost ready.", NamedTextColor.YELLOW));
            }
            return;
        }
        // Not even if there's a free one, as long as others are waiting
        if (!queue.isEmpty() || !openRoom(player, start)) {
            queue.put(player.getUniqueId(), start);
            tellPlace(player);
        }
    }

    private void tellPlace(Player player) {
        int place = new ArrayList<>(queue.keySet()).indexOf(player.getUniqueId()) + 1;
        player.sendMessage(Component.text("All training rooms are taken. You're number " + place + " in line, and go there on your own when it's your turn.", NamedTextColor.YELLOW));
    }

    /** Returns false if there's no place for another room. */
    private boolean openRoom(Player player, BlockVector start) {
        int number = -1;
        for (int i = 0; i < MOST_ROOMS && number < 0; i++) {
            if (rooms[i] == null) number = i;
        }
        for (int i = 0; i < MOST_ROOMS && number < 0; i++) {
            if (!rooms[i].isReady() || !rooms[i].players.isEmpty() || rooms[i].entering > 0) continue;
            rooms[i].remove(); // Someone left it a moment ago
            number = i;
        }
        if (number < 0) return false;
        TrainingRoom room = new TrainingRoom(plugin, world, number, player.getUniqueId());
        rooms[number] = room;
        player.sendMessage(Component.text("Building your training room...", NamedTextColor.GRAY));
        room.arriving.put(player.getUniqueId(), start);
        room.build(() -> letIn(room));
        return true;
    }

    private void letIn(TrainingRoom room) {
        room.arriving.forEach((uuid, start) -> {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) enterSoon(player, room, start);
        });
        room.arriving.clear();
    }

    /** Players can't be moved safely in the middle of whatever they did to get here. */
    private void enterSoon(Player player, TrainingRoom room, BlockVector start) {
        room.entering++;
        Bukkit.getScheduler().runTask(plugin, () -> {
            room.entering--;
            if (player.isOnline()) enter(player, room, start);
        });
    }

    private File fileOf(UUID uuid) {
        return new File(folder, uuid + ".yml");
    }

    private void enter(Player player, TrainingRoom room, BlockVector start) {
        String problem = whyNot(player);
        if (problem == null && (rooms[room.number] != room || !room.isReady())) problem = "That room isn't there anymore.";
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
        Practice practice = new Practice(player, room, saved);
        practices.put(player.getUniqueId(), practice);
        room.players.add(player.getUniqueId());

        setRole(practice, runRole == null ? FIRST_ROLE : runRole.name());
        if (!player.teleport(room.standOn(start, start.equals(Yard.START) ? 180 : 0))) {
            end(practice, false, false);
            player.sendMessage(Component.text("That didn't work. You have all your things back.", NamedTextColor.RED));
            return;
        }
        updateSky(player, room);
        player.sendMessage(Component.text("Welcome to the training ground! ", NamedTextColor.GOLD, TextDecoration.BOLD)
            .append(Component.text("Nothing here counts, and you can't really die. Your own things are safe. Use the control panel in your hotbar for everything, and the barrier next to it to leave.", NamedTextColor.YELLOW).decoration(TextDecoration.BOLD, false)));
        if (start.equals(Yard.START) && room.owner.equals(player.getUniqueId())) panel.openRoles(player);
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
        new AbilitiesResetEvent(player).callEvent();
        if (practice.role != null) practice.role.resetPlayer();
        GenericRole.removeAbilities(player);
        clear(player);
        practice.role = gameManager.getRoleFromName(player, name);
        ControlPanel.giveItems(player);
        practice.role.prepareForTraining();
        relics.check(player);
        refresh(practice);
    }

    void changeRole(Player player, String name) {
        Practice practice = practiceOf(player);
        setRole(practice, name);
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
        Relic relic = practice == null || player.getGameMode() != GameMode.SURVIVAL ? null : practice.room.relicOf(entity);
        if (relic != null) toggleRelic(player, relic);
        return relic != null;
    }

    // ---------------------------------------------------------------- In the room

    void moveTo(Player player, BlockVector place, float yaw) {
        player.closeInventory();
        player.setFallDistance(0);
        player.teleport(practiceOf(player).room.standOn(place, yaw));
    }

    void updateSky(TrainingRoom room) {
        room.playersInside().forEach(player -> updateSky(player, room));
    }

    private static void updateSky(Player player, TrainingRoom room) {
        player.setPlayerTime(room.night ? MIDNIGHT : NOON, false);
        player.setPlayerWeather(room.rain ? WeatherType.DOWNFALL : WeatherType.CLEAR);
    }

    void startOver(Player player) {
        TrainingRoom room = practiceOf(player).room;
        if (!room.owner.equals(player.getUniqueId())) {
            player.sendMessage(Component.text("Only whoever's room this is can do that.", NamedTextColor.RED));
            return;
        }
        if (!room.isReady()) return;
        for (Player inside : room.playersInside()) {
            inside.closeInventory();
            inside.setFallDistance(0);
            inside.teleport(room.standOn(Yard.START, 180));
            inside.sendActionBar(Component.text("Everything is being put back...", NamedTextColor.YELLOW));
        }
        room.build(() -> {
            room.playersInside().forEach(inside -> inside.sendActionBar(Component.text("The room is like new", NamedTextColor.GREEN)));
            letIn(room);
        });
    }

    private void keepInside() {
        for (Practice practice : List.copyOf(practices.values())) {
            Player player = practice.player;
            if (!player.getWorld().equals(world) || practice.room.contains(player.getLocation())) continue;
            player.setFallDistance(0);
            player.teleport(practice.room.standOn(Yard.START, 180));
        }
    }

    private void everySecond() {
        for (Practice practice : List.copyOf(practices.values())) {
            if (!practice.player.getWorld().equals(world)) end(practice, false, false);
            else ControlPanel.giveItems(practice.player);
        }
        for (Player player : world.getPlayers()) {
            // Operators may look around in creative
            if (!isIn(player) && player.getGameMode() == GameMode.SURVIVAL) player.teleport(GameManager.getLobbySpawnLocation());
        }
        for (int i = 0; i < MOST_ROOMS; i++) {
            TrainingRoom room = rooms[i];
            if (room == null || !room.isReady()) continue;
            if (!room.players.isEmpty()) room.everySecond();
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
        enterSoon(player, practice.room, Yard.START);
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

    /** Nobody dies. They're back at the start, like new. */
    @EventHandler(priority = EventPriority.LOWEST)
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
            player.teleport(practice.room.standOn(Yard.START, 180));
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

    private boolean isFixed(Block block) {
        return block.getWorld().equals(world) && Arrays.stream(rooms).filter(Objects::nonNull)
            .filter(room -> room.number == Math.floorDiv(block.getX() + 256, 512)).allMatch(room -> room.isFixed(block));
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
        if (practice == null || block == null || !event.getAction().isRightClick() || block.getType() != Material.IRON_DOOR || !practice.room.isFixed(block)) return;
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        leaveSoon(event.getPlayer());
    }

    /** After everything that changes how much it hurts. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHitDummy(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Enemy) || !event.getEntity().getWorld().equals(world)) return;
        for (TrainingRoom room : rooms) {
            if (room != null && room.isDummy(event.getEntity())) room.showDamage(event.getFinalDamage());
        }
    }

    // ---------------------------------------------------------------- Commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can practice.");
            return true;
        }
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "" -> {
                if (isIn(player)) panel.open(player);
                else go(player, Yard.START);
            }
            case "leave" -> {
                boolean wasComing = queue.remove(player.getUniqueId()) != null;
                for (TrainingRoom room : rooms) wasComing |= room != null && room.arriving.remove(player.getUniqueId()) != null;
                if (wasComing) player.sendMessage("You're not going there anymore.");
                else if (isIn(player)) leaveSoon(player);
                else player.sendMessage("You're not in a training room.");
            }
            case "relics" -> {
                if (isIn(player)) moveTo(player, Yard.HALL_START, 0);
                else go(player, Yard.HALL_START);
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
            return Stream.concat(Stream.of("leave", "relics", "invite", "join"), GameManager.ROLE_NAMES.stream())
                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        return args.length == 2 && Set.of("invite", "join").contains(args[0].toLowerCase(Locale.ROOT)) ? null : List.of(); // null means the names of players
    }
}
