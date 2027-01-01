package com.whymertech.worldresetondeath.challenges;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.configuration.file.YamlConfiguration;
import com.whymertech.worldresetondeath.CurseEffects;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.structure.Structure;
import org.bukkit.util.BlockVector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.building.BuildingWand;
import com.whymertech.worldresetondeath.building.LentItems;
import com.whymertech.worldresetondeath.roles.TrapperRole;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/**
 * Builds arenas, protects them, and puts the land back the way it was afterwards. They're saved, so a restart in
 * between is no problem.
 */
public class Arenas implements Listener {

    static final NamespacedKey ARENA_MOB = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "arena_mob");
    static final NamespacedKey ARENA_BOSS = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "arena_boss");
    private static final NamespacedKey COMPASS = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "arena_compass");
    private static final int DISTANCE_BETWEEN = 64;
    private static final BlockVector SIZE = new BlockVector(2 * ArenaBlueprint.RADIUS + 1, ArenaBlueprint.TOP - ArenaBlueprint.BOTTOM + 1, 2 * ArenaBlueprint.RADIUS + 1);

    private final Plugin plugin;
    private final GameManager gameManager;
    private final Unlocks unlocks;
    private final BuildingWand wand;
    private final ArenaFinder finder;
    private final File folder;
    private final File listFile;
    private final List<Arena> arenas = new ArrayList<>();
    private final Set<UUID> searching = new HashSet<>();
    private int gameNumber;

    public Arenas(Plugin plugin, GameManager gameManager, Unlocks unlocks, WorldKeeper worlds, BuildingWand wand) {
        this.wand = wand;
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.unlocks = unlocks;
        this.finder = new ArenaFinder(gameManager, worlds, this::isNearArena);
        this.folder = new File(plugin.getDataFolder(), "arenas");
        this.listFile = new File(folder, "arenas.yml");
        this.gameNumber = gameManager.getGameNumber();
        worlds.setArenaCheck(this::isInArena);
    }

    public void start() {
        load();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
    }

    /** Whether this monster is part of a fight. Nothing that makes other monsters stronger applies to it. */
    public static boolean isArenaMob(Entity entity) {
        return entity.getPersistentDataContainer().has(ARENA_MOB);
    }

    /** Whether this is a boss of any kind, which special tricks don't work on. */
    public static boolean isBoss(Entity entity) {
        return entity instanceof Boss || entity.getPersistentDataContainer().has(ARENA_BOSS) || CurseEffects.isHunter(entity);
    }

    // ---------------------------------------------------------------- Saving

    private File landFile(UUID id) {
        return new File(folder, id + ".nbt");
    }

    private void save() {
        YamlConfiguration saved = new YamlConfiguration();
        saved.set("game", gameNumber);
        for (Arena arena : arenas) {
            String path = "arenas." + arena.id + ".";
            Block center = arena.blueprint.center();
            saved.set(path + "owner", arena.owner.toString());
            saved.set(path + "name", arena.ownerName);
            saved.set(path + "feat", arena.feat.name());
            saved.set(path + "center", List.of(center.getX(), center.getY(), center.getZ()));
            saved.set(path + "door", arena.blueprint.door().name());
        }
        try {
            saved.save(listFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save arenas.yml: " + e.getMessage());
        }
    }

    private void load() {
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(listFile);
        World world = Bukkit.getWorld(GameManager.WORLD_NAME);
        var list = saved.getConfigurationSection("arenas");
        if (list == null) return;
        if (saved.getInt("game") != gameNumber || world == null) {
            list.getKeys(false).forEach(id -> landFile(UUID.fromString(id)).delete());
            save();
            return;
        }
        for (String id : list.getKeys(false)) {
            List<Integer> center = list.getIntegerList(id + ".center");
            Arena arena = new Arena(plugin, gameManager, unlocks, wand, UUID.fromString(id), UUID.fromString(list.getString(id + ".owner")), list.getString(id + ".name"),
                Feat.valueOf(list.getString(id + ".feat")), world.getBlockAt(center.get(0), center.get(1), center.get(2)), BlockFace.valueOf(list.getString(id + ".door")));
            arenas.add(arena);
            arena.blueprint.build(false); // The server may have stopped with the door closed, or before the world was saved
        }
    }

    public void shutDown() {
        arenas.forEach(Arena::shutDown);
    }

    // ---------------------------------------------------------------- Building and removing

    private boolean isNearArena(Location spot) {
        return arenas.stream().anyMatch(arena -> {
            Block center = arena.blueprint.center();
            return Math.hypot(center.getX() - spot.getX(), center.getZ() - spot.getZ()) < DISTANCE_BETWEEN;
        });
    }

    private Arena arenaOf(Player player) {
        return arenas.stream().filter(arena -> arena.owner.equals(player.getUniqueId())).findFirst().orElse(null);
    }

    /** Called when a player has just done a feat. An arena they already have stays, because they may be on their way to it. */
    public void onFeatDone(Player player, Feat feat) {
        if (arenaOf(player) == null && !searching.contains(player.getUniqueId()) && player.getWorld().getName().equals(GameManager.WORLD_NAME)) {
            summon(player, feat);
        } else {
            player.sendMessage(Component.text("Use /challenge " + feat.role() + " in the overworld when you're ready for it.", NamedTextColor.YELLOW));
        }
    }

    /** Looks for a place near the player and builds an arena there. It replaces the one they had. */
    public void summon(Player player, Feat feat) {
        if (!player.getWorld().getName().equals(GameManager.WORLD_NAME)) {
            player.sendMessage(Component.text("Arenas only appear in the overworld.", NamedTextColor.RED));
            return;
        }
        Arena current = arenaOf(player);
        if (current != null && current.isFighting()) {
            player.sendMessage(Component.text("There's a fight going on in your arena.", NamedTextColor.RED));
            return;
        }
        if (!searching.add(player.getUniqueId())) {
            player.sendMessage(Component.text("Still looking for a good place.", NamedTextColor.GRAY));
            return;
        }

        player.sendMessage(Component.text("Looking for a place for your arena...", NamedTextColor.GRAY));
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        finder.find(player.getLocation(), site -> {
            searching.remove(uuid);
            Player owner = Bukkit.getPlayer(uuid);
            if (site == null) {
                if (owner != null && gameManager.isWorldReady()) {
                    owner.sendMessage(Component.text("There's no good place for an arena near here. Try /challenge " + feat.role() + " again somewhere else.", NamedTextColor.RED));
                }
                return;
            }
            if (owner == null || !gameManager.isPlaying(owner) || unlocks.isUnlocked(uuid, feat)) return;
            Arena old = arenaOf(owner);
            if (old != null) {
                if (old.isFighting()) return;
                remove(old);
            }
            build(owner, name, feat, site);
        });
    }

    private void build(Player owner, String name, Feat feat, ArenaFinder.Site site) {
        Arena arena = new Arena(plugin, gameManager, unlocks, wand, UUID.randomUUID(), owner.getUniqueId(), name, feat, site.center(), site.door());
        Structure land = Bukkit.getStructureManager().createStructure();
        land.fill(corner(arena), SIZE, false);
        try {
            folder.mkdirs();
            Bukkit.getStructureManager().saveStructure(landFile(arena.id), land);
        } catch (IOException e) {
            // Without this it couldn't be undone
            plugin.getLogger().severe("Couldn't save the land under a new arena: " + e.getMessage());
            owner.sendMessage(Component.text("Something went wrong building your arena.", NamedTextColor.RED));
            return;
        }
        arenas.add(arena);
        save();

        // Animals that happen to be there shouldn't end up in a wall
        for (Entity entity : site.center().getWorld().getNearbyEntities(site.center().getLocation(), SIZE.getX() / 2 + 1, SIZE.getY(), SIZE.getZ() / 2 + 1)) {
            if (arena.blueprint.contains(entity.getLocation()) && !(entity instanceof Player)) entity.teleport(arena.exit());
        }
        arena.blueprint.build(true);

        Location center = site.center().getLocation();
        int distance = (int) Math.hypot(center.getX() - owner.getLocation().getX(), center.getZ() - owner.getLocation().getZ());
        giveCompass(owner, arena);
        owner.sendMessage(Component.text("An arena has appeared " + distance + " blocks away, at " + center.getBlockX() + " " + center.getBlockY() + " " + center.getBlockZ() + ". Your new compass points to it.", NamedTextColor.GOLD));
        owner.sendMessage(Component.text("Win there to unlock " + feat.role() + ". You can bring friends, and dying in the fight doesn't end the run.", NamedTextColor.YELLOW));
        plugin.getLogger().info("Built a " + feat.role() + " arena for " + name + " at " + center.getBlockX() + " " + center.getBlockY() + " " + center.getBlockZ());
    }

    private static Location corner(Arena arena) {
        return arena.blueprint.center().getLocation().add(-ArenaBlueprint.RADIUS, ArenaBlueprint.BOTTOM, -ArenaBlueprint.RADIUS);
    }

    private void remove(Arena arena) {
        arena.empty();
        File file = landFile(arena.id);
        try {
            Bukkit.getStructureManager().loadStructure(file).place(corner(arena), false, StructureRotation.NONE, Mirror.NONE, 0, 1, new Random());
        } catch (IOException e) {
            plugin.getLogger().severe("Couldn't put back the land under an arena: " + e.getMessage());
        }
        arenas.remove(arena);
        file.delete();
        save();
        Bukkit.getOnlinePlayers().forEach(this::removeOldCompasses);
    }

    private void everySecond() {
        if (gameNumber != gameManager.getGameNumber()) {
            // The run is over, but the land they're on stays. It's only unloaded a few seconds after this
            gameNumber = gameManager.getGameNumber();
            List.copyOf(arenas).forEach(this::remove);
            save();
        }
        if (!gameManager.isWorldReady()) return;
        for (Arena arena : List.copyOf(arenas)) {
            if (!arena.everySecond()) remove(arena);
        }
    }

    // ---------------------------------------------------------------- Compass

    private void giveCompass(Player player, Arena arena) {
        ItemStack compass = new ItemStack(Material.COMPASS);
        compass.editMeta(CompassMeta.class, meta -> {
            meta.setLodestone(arena.blueprint.center().getLocation());
            meta.setLodestoneTracked(false);
            meta.displayName(Component.text(arena.feat.role() + " Arena", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
            meta.getPersistentDataContainer().set(COMPASS, PersistentDataType.STRING, arena.id.toString());
        });
        player.getInventory().addItem(compass).values().forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
    }

    private void removeOldCompasses(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null || item.getType() != Material.COMPASS) continue;
            String id = item.getPersistentDataContainer().get(COMPASS, PersistentDataType.STRING);
            if (id != null && arenas.stream().noneMatch(arena -> arena.id.toString().equals(id))) player.getInventory().removeItemAnySlot(item);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        removeOldCompasses(event.getPlayer());
        LentItems.takeBack(event.getPlayer()); // Only there if the server crashed during a fight
    }

    // ---------------------------------------------------------------- The fight

    private Arena arenaAt(Location location) {
        for (Arena arena : arenas) {
            if (arena.blueprint.contains(location)) return arena;
        }
        return null;
    }

    @EventHandler
    public void onClickAltar(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Arena arena = arenaAt(event.getClickedBlock().getLocation());
        if (arena == null || !arena.blueprint.isAltar(event.getClickedBlock()) || !gameManager.isPlaying(event.getPlayer())) return;
        event.setCancelled(true);
        arena.tryToStart(event.getPlayer());
    }

    /** Runs first, so that nothing else notices that someone died. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        for (Arena arena : arenas) {
            if (!arena.isFighting(player)) continue;
            event.setCancelled(true);
            event.setReviveHealth(arena.defeat(player));
            return;
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        arenas.forEach(arena -> arena.onQuit(event.getPlayer()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMonsterDeath(EntityDeathEvent event) {
        if (!isArenaMob(event.getEntity())) return;
        event.getDrops().clear();
        arenas.forEach(arena -> arena.onMonsterDeath(event.getEntity()));
    }

    /** Only monsters that belong to the fight get to be in an arena, and ones a Trapper lets out of an egg. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof Enemy) || isArenaMob(entity) || entity.getPersistentDataContainer().has(TrapperRole.TRAPPED)) return;
        Arena arena = arenaAt(event.getLocation());
        if (arena == null) return;

        boolean partOfTheFight = switch (event.getSpawnReason()) {
            case SLIME_SPLIT, SPELL -> true;
            default -> false;
        };
        if (partOfTheFight && arena.isFighting() && entity instanceof Mob monster) arena.adopt(monster);
        else event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Projectile) || !(event.getEntity() instanceof LivingEntity mob) || !isArenaMob(mob)) return;
        if (arenas.stream().anyMatch(arena -> arena.isProjectileProof(mob))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (event.getEntity() instanceof LivingEntity mob && isArenaMob(mob)) arenas.forEach(arena -> arena.onHurt(mob, event));
    }

    // ---------------------------------------------------------------- Protection

    boolean isInArena(Block block) {
        return arenaAt(block.getLocation()) != null;
    }

    private boolean isProtected(Block block) {
        Arena arena = arenas.isEmpty() ? null : arenaAt(block.getLocation());
        return arena != null && arena.blueprint.isOwnBlock(block);
    }

    private void protect(Block block, Cancellable event) {
        if (isProtected(block)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!isProtected(event.getBlock())) return;
        event.setCancelled(true);
        event.getPlayer().sendActionBar(Component.text("You can only break blocks you placed yourself in here", NamedTextColor.RED));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        protect(event.getBlock(), event);
        // What's borrowed can't be used anywhere else
        if (LentItems.isLent(event.getItemInHand()) && !(gameManager.isFighting(event.getPlayer()) && isInArena(event.getBlock()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlaced(BlockPlaceEvent event) {
        Arena arena = arenas.isEmpty() ? null : arenaAt(event.getBlock().getLocation());
        if (arena != null && arena.siege() != null) arena.siege().onPlace(event.getBlock(), event.getItemInHand());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBroken(BlockBreakEvent event) {
        Arena arena = arenas.isEmpty() ? null : arenaAt(event.getBlock().getLocation());
        if (arena != null && arena.siege() != null) arena.siege().onBreak(event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEmptyBucket(PlayerBucketEmptyEvent event) {
        protect(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFillBucket(PlayerBucketFillEvent event) {
        protect(event.getBlock(), event);
    }

    /** For example an axe on stripped wood, an enderman, or a ravager running into something. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent event) {
        protect(event.getBlock(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        protect(event.getBlock(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) {
        protect(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        shield(event.getLocation(), event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent event) {
        shield(event.getBlock().getLocation(), event.blockList());
    }

    /** What happens in the arena stays in the arena, so an explosion can't reach the land around it either. */
    private void shield(Location source, List<Block> blocks) {
        if (arenas.isEmpty()) return;
        Arena inside = arenaAt(source);
        blocks.removeIf(block -> isProtected(block) || inside != null && !inside.blueprint.contains(block));
        if (inside != null && inside.siege() != null) inside.siege().onExplode(blocks);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPush(BlockPistonExtendEvent event) {
        stopPiston(event.getBlocks(), event.getDirection(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPull(BlockPistonRetractEvent event) {
        stopPiston(event.getBlocks(), event.getDirection(), event);
    }

    private void stopPiston(List<Block> blocks, BlockFace direction, Cancellable event) {
        if (!arenas.isEmpty() && blocks.stream().anyMatch(block -> isProtected(block) || isProtected(block.getRelative(direction)))) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPortal(PortalCreateEvent event) {
        if (!arenas.isEmpty() && event.getBlocks().stream().anyMatch(state -> arenaAt(state.getLocation()) != null)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onGrow(StructureGrowEvent event) {
        if (!arenas.isEmpty()) event.getBlocks().removeIf(state -> isProtected(state.getBlock()));
    }
}
