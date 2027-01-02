package com.whymertech.worldresetondeath.duelists;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.SmallFireball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.projectiles.ProjectileSource;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.challenges.Arenas;
import com.whymertech.worldresetondeath.challenges.Land;
import com.whymertech.worldresetondeath.challenges.Protection;
import com.whymertech.worldresetondeath.worlds.KeptResources;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/** Duelists out in the world, who players can challenge for a prize. This puts them there, and keeps duels fair. */
public final class Duels implements Listener {

    /** To other duelists, arenas and trials. */
    private static final int DISTANCE_BETWEEN = 64;
    private static final int NO_GAME = -1;
    private static final double FIREBALL_DAMAGE = 5;
    private static final List<String> DIRECTIONS = List.of("east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east");

    private final Plugin plugin;
    private final GameManager gameManager;
    private final WorldKeeper worlds;
    private final Protection protection;
    private final DuelRecord record;
    private final DuelWindow window = new DuelWindow();
    private final List<Camp> camps = new ArrayList<>();
    /** The run that they're for. */
    private int openGame = NO_GAME;

    public Duels(Plugin plugin, GameManager gameManager, Protection protection) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.worlds = gameManager.getWorlds();
        this.protection = protection;
        this.record = new DuelRecord(worlds);
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(window, plugin);
        DuelsCommand command = new DuelsCommand(gameManager, this);
        plugin.getCommand("duels").setExecutor(command);
        plugin.getCommand("duels").setTabCompleter(command);
        gameManager.setDuelCheck(player -> campOf(player) != null);
        gameManager.addOtherResources(this::countStakes);
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> camps.forEach(Camp::everyTick), 1, 1);
    }

    /** Duels that are going on are a draw. The camps are still there after a restart. */
    public void shutDown() {
        camps.forEach(Camp::disappear);
    }

    // ---------------------------------------------------------------- Every second

    private void everySecond() {
        if (openGame != NO_GAME && openGame != gameManager.getGameNumber()) {
            // The run is over, but the land stays. It's only unloaded a few seconds after this
            List.copyOf(camps).forEach(this::remove);
            openGame = NO_GAME;
        }
        if (!gameManager.isWorldReady() || !record.isAvailable()) return;
        if (openGame == NO_GAME) open();

        for (Camp camp : List.copyOf(camps)) {
            if (!camp.everySecond()) remove(camp);
        }
        payBack();
    }

    /** Called for every run, and after a restart. */
    private void open() {
        openGame = gameManager.getGameNumber();
        boolean isThisRun = record.isThisRun();
        for (Map.Entry<String, ConfigurationSection> saved : record.camps().entrySet()) {
            if (!isThisRun || saved.getValue().getBoolean("beaten")) {
                // The server stopped before this could happen, or it's from a backup
                putLandBack(saved.getKey(), Camp.placeOf(saved.getValue()));
                continue;
            }
            Camp camp = Camp.load(plugin, gameManager, record, saved.getKey(), saved.getValue());
            // Only there if the server crashed during a duel
            String challenger = saved.getValue().getString("challenger");
            if (challenger != null) record.owe(UUID.fromString(challenger), DuelRecord.decode(saved.getValue().getString("stake")));
            add(camp);
        }
        record.startRunIfNew();
    }

    private void payBack() {
        for (UUID owner : record.owners()) {
            Player player = Bukkit.getPlayer(owner);
            if (player == null || !gameManager.isPlaying(player) || gameManager.isFighting(player)) continue;
            List<ItemStack> stake = record.owed(owner);
            record.setPaid(owner);
            give(player, stake);
            player.sendMessage(Component.text("You got your stake back: " + Camp.describe(stake) + ".", NamedTextColor.GREEN));
        }
    }

    static void give(Player player, List<ItemStack> items) {
        player.getInventory().addItem(items.toArray(ItemStack[]::new)).values().forEach(rest -> player.getWorld().dropItem(player.getLocation(), rest));
    }

    /** For the handicap that saves some of what players have. What they've lost for good isn't theirs anymore. */
    private void countStakes(Map<Material, Integer> total) {
        if (!record.isAvailable() || !record.isThisRun()) return;
        List<ItemStack> stakes = new ArrayList<>();
        camps.forEach(camp -> stakes.addAll(camp.stake()));
        record.owners().forEach(owner -> stakes.addAll(record.owed(owner)));
        for (ItemStack stake : stakes) {
            Inventory inventory = Bukkit.createInventory(null, 9);
            inventory.addItem(stake);
            KeptResources.count(inventory, total);
        }
    }

    // ---------------------------------------------------------------- Coming and going

    private File landFile(String id) {
        return worlds.folder().resolve("whymercraft-duel-" + id + ".nbt").toFile();
    }

    private void add(Camp camp) {
        camp.place.build(); // Also after a restart, because the server may have stopped with the fire out
        camp.place.putUp(camp.duelist.banner());
        camp.save();
        protection.add(camp.place);
        camps.add(camp);
    }

    private void remove(Camp camp) {
        camp.disappear();
        camps.remove(camp);
        protection.remove(camp.place);
        putLandBack(camp.id, camp.place);
    }

    private void putLandBack(String id, DuelPlace place) {
        File file = landFile(id);
        try {
            Land.putBack(file, place.corner());
            file.delete();
        } catch (IOException e) {
            plugin.getLogger().severe("Couldn't put back the land under a duelist's camp: " + e.getMessage());
        }
        record.setCamp(id, null);
    }

    /**
     * Puts a duelist where this player stands. If they already have a camp, they move.
     *
     * @return what went wrong, or null
     */
    String spawn(Player player, Duelist duelist, Level level) {
        if (!record.isAvailable() || openGame != gameManager.getGameNumber() || !player.getWorld().getName().equals(GameManager.WORLD_NAME)) return "Duelists only come to the overworld, during a run.";
        Camp before = camps.stream().filter(camp -> camp.duelist == duelist).findFirst().orElse(null);
        if (before != null && before.isFighting()) return duelist.title() + " is in a duel right now.";
        if (before != null) remove(before);

        DuelPlace place = new DuelPlace(player.getLocation().subtract(0, 0.5, 0).getBlock());
        if (protection.isNear(player.getLocation(), DISTANCE_BETWEEN)) return "That's too close to a trial, an arena or another duelist.";
        if (!DuelPlace.hasRoomForCamp(place.center())) return "They need a bit of level ground, 3 by 3 blocks.";
        if (place.sides(player.getLocation()).isEmpty()) return "There's no room for a duel here.";
        String id = Long.toString(System.currentTimeMillis(), Character.MAX_RADIX);
        try {
            Land.save(landFile(id), place.corner(), DuelPlace.CAMP_SIZE);
        } catch (IOException e) {
            plugin.getLogger().severe("Couldn't save the land under a duelist's camp: " + e.getMessage()); // Without this it couldn't be undone
            return "Something went wrong.";
        }
        Camp camp = new Camp(plugin, gameManager, record, id, duelist, level, place, gameManager.nightsPassed() + 1);
        add(camp);
        player.teleport(place.besideCamp()); // They're standing in the fire
        Bukkit.broadcast(Component.text(duelist.title() + " has made camp " + describeWay(gameManager.getGameSpawnLocation(), camp) + ". The prize: " + duelist.describePrize() + ".", NamedTextColor.GOLD));
        return null;
    }

    List<Camp> camps() {
        return camps;
    }

    /** Such as "about 200 blocks to the north-east". */
    static String describeWay(Location from, Camp camp) {
        Location to = camp.place.home();
        double east = to.getX() - from.getX();
        double south = to.getZ() - from.getZ();
        long distance = Math.round(Math.hypot(east, south) / 10) * 10;
        if (distance < 20) return "very close by";
        int direction = Math.floorMod((int) Math.round(Math.atan2(south, east) / (Math.PI / 4)), DIRECTIONS.size());
        return "about " + distance + " blocks to the " + DIRECTIONS.get(direction);
    }

    // ---------------------------------------------------------------- Talking and dying

    /** The duel that this player is in, or null. */
    private Camp campOf(Player player) {
        for (Camp camp : camps) {
            if (camp.isFighting(player)) return camp;
        }
        return null;
    }

    /** The camp of this duelist, or null if it's something else. */
    private Camp campOf(Entity entity) {
        for (Camp camp : camps) {
            if (camp.isDuelist(entity)) return camp;
        }
        return null;
    }

    /** The one with a duel going on at this place, or null. */
    private Camp duelAt(Location location) {
        for (Camp camp : camps) {
            if (camp.place.isClosed() && camp.place.isInRing(location)) return camp;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTalk(PlayerInteractEntityEvent event) {
        Camp camp = campOf(event.getRightClicked());
        if (camp == null) return;
        event.setCancelled(true); // Name tags and so on
        Player player = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND || camp.isFighting() || !gameManager.isPlaying(player)) return;
        camp.say(player, camp.duelist.greeting());
        window.open(player, camp);
    }

    /** Runs first, so that nothing else notices that someone died. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Camp camp = campOf(event.getEntity());
        if (camp == null) return;
        event.setCancelled(true);
        event.setReviveHealth(camp.defeat(event.getEntity()));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        camps.forEach(camp -> camp.onQuit(event.getPlayer()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDuelistDeath(EntityDeathEvent event) {
        Camp camp = event.getEntity() instanceof Player ? null : campOf(event.getEntity());
        if (camp == null) return;
        event.getDrops().clear();
        camp.onMonsterDeath(event.getEntity());
    }

    // ---------------------------------------------------------------- One on one

    /** Whether this has something to do with the duel. If nobody did it, it's part of the land or of something from before. */
    private static boolean isPartOf(Camp camp, Object source) {
        return source == null || source instanceof Player player && camp.isFighting(player) || source instanceof Entity entity && camp.isDuelist(entity);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (camps.isEmpty()) return;
        Entity victim = event.getEntity();
        Entity cause = event.getDamageSource().getCausingEntity();
        Camp camp = victim instanceof Player player ? campOf(player) : campOf(victim);
        if (camp == null) {
            // Nobody who's watching gets hurt
            if (cause != null && campOf(cause) != null) event.setCancelled(true);
            return;
        }
        boolean isWeather = camp.isDuelist(victim) && event.getCause() == DamageCause.DROWNING && !victim.isInWater(); // Rain hurts blazes
        boolean isStuck = camp.isDuelist(victim) && event.getCause() == DamageCause.SUFFOCATION;
        if (event.getCause() != DamageCause.KILL && (!camp.hasStarted() || isWeather || isStuck || !isPartOf(camp, cause))) event.setCancelled(true);
    }

    /** Fireballs of blazes always do the same damage, whatever their strength is. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onShot(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof SmallFireball fireball) || !(fireball.getShooter() instanceof Entity shooter)) return;
        Camp camp = campOf(shooter);
        if (camp != null) event.setDamage(event.getDamage() * camp.level.damage() / FIREBALL_DAMAGE);
    }

    /** Whether someone who isn't in the duel does something to one of the two. */
    private boolean isMeddling(ProjectileSource source, LivingEntity affected) {
        Camp camp = affected instanceof Player player ? campOf(player) : campOf(affected);
        return camp != null && (source == null || !isPartOf(camp, source));
    }

    @EventHandler(ignoreCancelled = true)
    public void onSplash(PotionSplashEvent event) {
        if (camps.isEmpty()) return;
        for (LivingEntity affected : event.getAffectedEntities()) {
            if (isMeddling(event.getPotion().getShooter(), affected)) event.setIntensity(affected, 0);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCloud(AreaEffectCloudApplyEvent event) {
        AreaEffectCloud cloud = event.getEntity();
        if (!camps.isEmpty()) event.getAffectedEntities().removeIf(affected -> isMeddling(cloud.getSource(), affected));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPull(PlayerFishEvent event) {
        if (event.getCaught() instanceof LivingEntity caught && isMeddling(event.getPlayer(), caught)) event.setCancelled(true);
    }

    /** A duelist only goes after who they're dueling, and nobody else goes after that player. */
    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (camps.isEmpty() || event.getTarget() == null) return;
        Camp own = campOf(event.getEntity());
        Camp theirs = event.getTarget() instanceof Player player ? campOf(player) : campOf(event.getTarget());
        if (own != theirs) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (event.getEntity() instanceof Enemy && !Arenas.isArenaMob(event.getEntity()) && duelAt(event.getLocation()) != null) event.setCancelled(true);
    }

    /** Fireballs would burn down the whole forest. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        boolean isFromDuelist = event.getIgnitingEntity() instanceof Projectile shot && shot.getShooter() instanceof Entity shooter && campOf(shooter) != null;
        if (isFromDuelist || duelAt(event.getBlock().getLocation()) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent event) {
        if (event.isGliding() && event.getEntity() instanceof Player player && campOf(player) != null) event.setCancelled(true);
    }
}
