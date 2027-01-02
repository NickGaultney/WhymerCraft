package com.whymertech.worldresetondeath.bosses;

import java.util.logging.Level;

import com.destroystokyo.paper.event.entity.EnderDragonFireballHitEvent;
import com.destroystokyo.paper.event.entity.EnderDragonFlameEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wither;
import org.bukkit.entity.WitherSkull;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EnderDragonChangePhaseEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.challenges.Arenas;
import com.whymertech.worldresetondeath.challenges.Protection;
import com.whymertech.worldresetondeath.roles.TrapperRole;

/** The harder fights against the Ender Dragon and the Wither. Runs that don't have them keep the ordinary bosses. */
public final class Bosses implements Listener {

    /** Marks what a fight made itself. */
    static final NamespacedKey BOSS = Arenas.BOSS_FIGHT;
    private static final NamespacedKey LEFT_IN_ARENA = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "left_in_wither_arena");
    private static final double MORE_PER_PLAYER = 0.5;

    private final Plugin plugin;
    private final GameManager gameManager;
    private final Protection protection;
    private int tick;
    /** The last run that turned out to have ordinary bosses. */
    private int ordinaryRun;
    private BossRecord record;
    private DragonFight dragon;
    private WitherFight wither;

    public Bosses(Plugin plugin, GameManager gameManager, Protection protection) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.protection = protection;
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::everyTick, 1, 1);
        gameManager.setBeforeClosing(this::repair);
    }

    static double playerFactor(int players) {
        return 1 + MORE_PER_PLAYER * (players - 1);
    }

    // ---------------------------------------------------------------- From one run to the next

    private void everyTick() {
        tick++;
        if (!gameManager.isWorldReady()) {
            shutDown();
            return;
        }
        if (dragon == null) {
            if (tick % 20 != 0 || ordinaryRun == gameManager.getRunId() && !gameManager.hasHardBosses()) return;
            open();
        }
        if (dragon == null) return;
        if (tick % 20 == 0 && !gameManager.hasHardBosses()) { // That can change until someone joins the run
            repair();
            ordinaryRun = gameManager.getRunId();
            return;
        }
        dragon.tick(tick);
        if (tick % 20 == 0) dragon.everySecond();
        if (wither == null) return;
        wither.tick(tick);
        if (tick % 20 == 0) wither.everySecond();
        if (wither.isOver()) wither = null;
    }

    private void open() {
        record = new BossRecord(gameManager.getWorlds().folder());
        if (record.run() != gameManager.getRunId()) {
            // The server stopped before the last run was cleaned up
            if (record.run() != 0) repair();
            ordinaryRun = gameManager.getRunId();
            if (!gameManager.hasHardBosses()) return;
            record = new BossRecord(gameManager.getWorlds().folder());
            record.startRun(gameManager.getRunId());
        }
        dragon = createDragonFight(record);
        wither = WitherFight.resume(plugin, gameManager, protection, record);
    }

    private DragonFight createDragonFight(BossRecord record) {
        return new DragonFight(plugin, gameManager, record, new Repairs(record, gameManager.getWorlds()), protection::contains);
    }

    /** Called when the run is over, right before its worlds are put away. */
    private void repair() {
        BossRecord record = new BossRecord(gameManager.getWorlds().folder());
        shutDown();
        if (record.run() == 0 || Bukkit.getWorld(GameManager.WORLD_NAME) == null) return;
        try {
            createDragonFight(record).repair();
            WitherFight unfinished = WitherFight.resume(plugin, gameManager, protection, record);
            if (unfinished != null) unfinished.stop(true);
            new Repairs(record, gameManager.getWorlds()).putBack();
            record.startRun(0);
        } catch (RuntimeException e) {
            // It's still in the file, so the next run tries again
            plugin.getLogger().log(Level.SEVERE, "Couldn't repair what the bosses broke", e);
        }
    }

    public void shutDown() {
        if (dragon != null) dragon.stop();
        if (wither != null) wither.stop(false);
        dragon = null;
        wither = null;
    }

    // ---------------------------------------------------------------- The dragon

    private boolean isMade(Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(BOSS, PersistentDataType.BOOLEAN);
    }

    /** What the dragon breaks at home is up to the fight, because it has to be repaired later. Skulls never break anything. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onExplode(EntityExplodeEvent event) {
        if (isMade(event.getEntity())) event.blockList().clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (dragon != null && event.getEntity() instanceof EnderDragon hurt) dragon.onHurt(hurt, event);
        if (wither != null) wither.onHurt(event.getEntity(), event);
    }

    /** The fight counts its dives at a player's zombie. Brushing past it doesn't hurt it. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        Entity cause = event.getDamageSource().getCausingEntity();
        if (isMade(cause) && (TrapperRole.isPlayerZombie(event.getEntity()) || isMade(event.getEntity()))) event.setCancelled(true);
        else if (wither != null && cause != null) wither.onHit(cause, event.getEntity(), event);
    }

    /** Only one of the crystals heals it, and the fight does that itself. */
    @EventHandler(ignoreCancelled = true)
    public void onHeal(EntityRegainHealthEvent event) {
        if (dragon != null && event.getEntity() instanceof EnderDragon && event.getRegainReason() == EntityRegainHealthEvent.RegainReason.ENDER_CRYSTAL) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreath(EnderDragonFlameEvent event) {
        if (dragon != null && !isMade(event.getEntity())) dragon.powers().onBreath(event.getAreaEffectCloud());
    }

    @EventHandler(ignoreCancelled = true)
    public void onFireball(EnderDragonFireballHitEvent event) {
        if (dragon != null && event.getEntity().getShooter() instanceof EnderDragon shooter && !isMade(shooter)) dragon.powers().onBreath(event.getAreaEffectCloud());
    }

    @EventHandler(ignoreCancelled = true)
    public void onChangePhase(EnderDragonChangePhaseEvent event) {
        if (dragon != null && !isMade(event.getEntity())) dragon.onChangePhase(event);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        if (wither != null) wither.onDeath(event.getEntity());
        if (!(event.getEntity() instanceof EnderDragon dead)) return;
        if (isMade(dead)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        } else if (dragon != null) {
            dragon.onDeath(dead);
        }
    }

    // ---------------------------------------------------------------- The Wither

    /** The last skull is in place. The server makes an ordinary Wither out of the blocks, which is gone before anyone sees it. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBuildWither(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.BUILD_WITHER || dragon == null || !GameManager.isGameWorld(event.getEntity().getWorld())) return;
        if (wither != null || dragon.isAtHome()) {
            event.setCancelled(true);
            event.getLocation().getNearbyPlayers(16).forEach(player -> player.sendMessage(Component.text("One at a time! Finish the other fight first, and then place the last skull again.", NamedTextColor.RED)));
            return;
        }
        Wither ordinary = (Wither) event.getEntity();
        ordinary.setSilent(true);
        Location origin = event.getLocation();
        Bukkit.getScheduler().runTask(plugin, () -> {
            ordinary.remove();
            if (dragon != null && wither == null) wither = WitherFight.start(plugin, gameManager, protection, record, origin);
        });
    }

    /** Nothing that shows up by itself. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (wither != null && event.getEntity() instanceof Enemy && !isMade(event.getEntity()) && !event.getEntity().getPersistentDataContainer().has(TrapperRole.TRAPPED)
            && wither.contains(event.getLocation())) event.setCancelled(true);
    }

    /** They shoot too much by themselves, and can't be told to stop. */
    @EventHandler(ignoreCancelled = true)
    public void onShoot(ProjectileLaunchEvent event) {
        if (event.getEntity() instanceof WitherSkull skull && !isMade(skull) && skull.getShooter() instanceof Entity shooter && isMade(shooter)) event.setCancelled(true);
    }

    /** A stray shot doesn't make them go for each other. */
    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (isMade(event.getEntity()) && isMade(event.getTarget())) event.setCancelled(true);
    }

    /** Withers break what's around them when they're hurt. */
    @EventHandler(ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent event) {
        if (isMade(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onRegenerate(EntityRegainHealthEvent event) {
        if (event.getEntity() instanceof Wither && isMade(event.getEntity())) event.setCancelled(true);
    }

    /** Runs before the arena's protection, which doesn't let anyone break anything. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (wither != null && wither.breakGrave(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPotion(EntityPotionEffectEvent event) {
        if (wither == null || event.getNewEffect() == null || !event.getNewEffect().getType().equals(PotionEffectType.WEAKNESS)) return;
        wither.onWeakness(event.getEntity());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (wither == null) return;
        wither.onQuit(event.getPlayer());
        if (wither.contains(event.getPlayer().getLocation())) event.getPlayer().getPersistentDataContainer().set(LEFT_IN_ARENA, PersistentDataType.BOOLEAN, true);
    }

    /** Takes care of who logs back in after the arena is gone, or after the server crashed while they were possessed. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Possession.giveHealthBack(player);
        boolean leftInArena = player.getPersistentDataContainer().has(LEFT_IN_ARENA);
        player.getPersistentDataContainer().remove(LEFT_IN_ARENA);
        if (!gameManager.isPlaying(player)) return;
        if (wither != null && wither.contains(player.getLocation())) {
            if (wither.arena().isInDuelRoom(player.getLocation())) player.teleport(wither.arena().middle());
        } else if (leftInArena) {
            player.teleport(gameManager.getGameSpawnLocation()); // Or they'd fall onto the roof of the Nether
        }
    }

    // ---------------------------------------------------------------- Portals

    /** Runs after the plugin has decided where portals lead. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        if (dragon == null || event.getTo() == null || event.getTo().getWorld().getEnvironment() != World.Environment.THE_END || event.getFrom().getWorld().equals(event.getTo().getWorld())) return;
        if (dragon.isAtHome()) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(Component.text("The dragon isn't in The End. It's attacking your home!", NamedTextColor.LIGHT_PURPLE));
            return;
        }
        Location arrival = dragon.arrival();
        if (arrival != null) event.setTo(arrival);
    }
}
