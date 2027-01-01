package com.whymertech.worldresetondeath.listeners;

import com.whymertech.worldresetondeath.PlayerStats;
import com.whymertech.worldresetondeath.HomeBase;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;
import org.joml.Random;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Handicap;
import com.whymertech.worldresetondeath.MobTargets;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.challenges.Arenas;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public class DeathListener implements Listener {

    private final Plugin plugin;
    private final GameManager gameManager;

    // Saved with the zombie, so it still belongs to its player after a restart
    private final NamespacedKey playerUuidKey;
    private final NamespacedKey playerNameKey;
    private final NamespacedKey huntedSinceKey;

    private static final int SECONDS_UNTIL_HUNTED = 5 * 60;
    private static final double HUNTED_RADIUS = 32;
    /** By then, the pressure plate has done what it can. */
    private static final int TICKS_UNTIL_REVIVER_HELPS = 40;
    /** Zombies whose players were already warned. */
    private final Set<UUID> warned = new HashSet<>();
    private boolean wasRespawning;
    private int lastGame;

    public DeathListener(Plugin plugin, GameManager gameManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerUuidKey = new NamespacedKey(plugin, "player_uuid");
        this.playerNameKey = new NamespacedKey(plugin, "player_name");
        this.huntedSinceKey = new NamespacedKey(plugin, "died_at");
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::huntZombies, 20, 20);
        Bukkit.getScheduler().runTaskTimer(plugin, this::announceEndOfRespawning, 20, 20);
    }

    private void announceEndOfRespawning() {
        if (!gameManager.isWorldReady()) return;
        boolean respawning = gameManager.isActive(Handicap.RESPAWN);
        if (wasRespawning && !respawning && lastGame == gameManager.getGameNumber()) {
            String others = Bukkit.getOnlinePlayers().stream().filter(gameManager::alwaysRespawns).map(Player::getName).collect(Collectors.joining(", "));
            Bukkit.broadcast(Component.text((others.isEmpty() ? "Nobody respawns" : "Only " + others + " can still respawn")
                + " from now on. If you die, you're dead.", NamedTextColor.RED));
        }
        wasRespawning = respawning;
        lastGame = gameManager.getGameNumber();
    }

    /** The team has a few minutes to revive someone. After that, every monster around goes after their zombie. */
    private void huntZombies() {
        if (!gameManager.isWorldReady()) return;

        for (Zombie zombie : Bukkit.getWorld(GameManager.WORLD_NAME).getEntitiesByClass(Zombie.class)) {
            UUID playerUuid = getPlayerUuid(zombie);
            if (playerUuid == null) continue;
            if (!gameManager.isTheirZombie(playerUuid, zombie.getUniqueId())) {
                zombie.remove(); // They came back some other way
                continue;
            }

            HomeBase base = gameManager.getHomeBase();
            if (base != null && zombie.getTicksLived() > TICKS_UNTIL_REVIVER_HELPS && base.isInReviver(zombie.getLocation())) {
                base.fireAgain();
                if (!zombie.isValid()) continue;
            }

            // Game time stops while the server is off, and sleeping doesn't skip it
            long now = zombie.getWorld().getGameTime();
            Long diedAt = zombie.getPersistentDataContainer().get(huntedSinceKey, PersistentDataType.LONG);
            if (diedAt == null) {
                zombie.getPersistentDataContainer().set(huntedSinceKey, PersistentDataType.LONG, now);
                continue;
            }
            if (now - diedAt < SECONDS_UNTIL_HUNTED * 20L) continue;

            if (warned.add(zombie.getUniqueId())) {
                Bukkit.broadcast(Component.text("Monsters have found " + getPlayerName(zombie) + "'s zombie. Revive them before it's too late!", NamedTextColor.RED));
            }
            for (Entity entity : zombie.getNearbyEntities(HUNTED_RADIUS, HUNTED_RADIUS, HUNTED_RADIUS)) {
                if (entity instanceof Enemy && entity instanceof Mob mob && getPlayerUuid(mob) == null && !Arenas.isArenaMob(mob)) {
                    MobTargets.attack(mob, zombie);
                }
            }
        }
    }

    /** Neither daylight nor anything else can set them on fire. */
    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent event) {
        if (getPlayerUuid(event.getEntity()) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(EntityDamageEvent event) {
        switch (event.getCause()) {
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR, CAMPFIRE -> {
                if (getPlayerUuid(event.getEntity()) != null) event.setCancelled(true);
            }
            default -> {}
        }
    }

    /** Skips players who were defeated in an arena, because that doesn't count. */
    @EventHandler(ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        if (!GameManager.isGameWorld(player.getWorld())) return;

        // Nobody goes through a normal death and respawn. They become a spectator, or the run ends.
        event.setCancelled(true);
        if (gameManager.isResetting()) return;

        if (gameManager.isDead(player)) {
            // Already a spectator, so they must have fallen into the void
            teleportToSpawn(player);
            return;
        }

        PlayerStats.countDeath(player, event.getDamageSource());
        if (gameManager.wouldRespawn(player)) {
            if (event.deathMessage() != null) Bukkit.broadcast(event.deathMessage());
            player.closeInventory();
            player.setGameMode(GameMode.SPECTATOR); // Nothing can hurt them until they're back
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && gameManager.isWorldReady()) gameManager.respawn(player);
            });
            return;
        }

        if (gameManager.zombieExists()) {
            Bukkit.broadcastMessage(player.getName() + " you're dead...and so is everyone else.");
            gameOver(player.getUniqueId(), player.getName());
            return;
        }

        Component deathMessage = event.deathMessage();
        if (deathMessage != null) {
            Bukkit.broadcast(deathMessage);
        }

        if (!gameManager.isReviveEnabled()) {
            Bukkit.broadcastMessage("There are no revives in this run, so it's over.");
            gameOver(player.getUniqueId(), player.getName());
            return;
        }
        Bukkit.broadcastMessage("Their strength grows stronger");

        gameManager.addDeadPlayer(player);
        player.closeInventory();
        player.setGameMode(GameMode.SPECTATOR);
        spawnPlayerZombie(player);
        teleportToSpawn(player);
    }

    private void teleportToSpawn(Player player) {
        // Players can't be moved to another world until the death event is over
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && gameManager.isWorldReady()) {
                player.teleport(gameManager.getGameSpawnLocation());
            }
        });
    }

    private void spawnPlayerZombie(Player player) {
        HomeBase base = gameManager.getHomeBase();
        boolean inReviver = base != null && base.hasRoomForZombie();
        Location spawnLocation = inReviver ? base.zombieSpot() : gameManager.getGameSpawnLocation();
        spawnLocation.getChunk().load(true);

        // Nothing random, or it could be riding a chicken that doesn't fit in the reviver
        Zombie zombie = spawnLocation.getWorld().spawn(spawnLocation, Zombie.class, false, spawned -> {});
        zombie.setCustomName(player.getName());
        zombie.setCustomNameVisible(true);
        zombie.getEquipment().setArmorContents(player.getInventory().getArmorContents());
        zombie.setHealth(20.0);
        zombie.setPersistent(true);
        zombie.setRemoveWhenFarAway(false);
        zombie.setAdult();
        zombie.getPersistentDataContainer().set(playerUuidKey, PersistentDataType.STRING, player.getUniqueId().toString());
        zombie.getPersistentDataContainer().set(playerNameKey, PersistentDataType.STRING, player.getName());
        zombie.getPersistentDataContainer().set(huntedSinceKey, PersistentDataType.LONG, zombie.getWorld().getGameTime());
        gameManager.setZombie(player.getUniqueId(), zombie.getUniqueId());
        if (inReviver && !base.isLoaded()) {
            Bukkit.broadcast(Component.text("Their zombie is in the reviver at the home base, but it's empty. Put a splash potion of weakness in the dispenser!", NamedTextColor.YELLOW));
        }
        Bukkit.broadcast(Component.text("Monsters will find their zombie in " + SECONDS_UNTIL_HUNTED / 60 + " minutes.", NamedTextColor.GRAY));
    }

    /** Returns the player this zombie belongs to, or null if it's an ordinary mob. */
    private UUID getPlayerUuid(Entity entity) {
        if (!(entity instanceof Zombie)) return null;
        String uuid = entity.getPersistentDataContainer().get(playerUuidKey, PersistentDataType.STRING);
        return uuid == null ? null : UUID.fromString(uuid);
    }

    private String getPlayerName(Entity zombie) {
        return zombie.getPersistentDataContainer().getOrDefault(playerNameKey, PersistentDataType.STRING, "Someone");
    }

    @EventHandler
    public void onEntityPotionEffect(EntityPotionEffectEvent event) {
        UUID playerUuid = getPlayerUuid(event.getEntity());
        if (playerUuid == null || !gameManager.isTheirZombie(playerUuid, event.getEntity().getUniqueId())) return;

        if (event.getAction() == EntityPotionEffectEvent.Action.ADDED && event.getNewEffect().getType().equals(PotionEffectType.WEAKNESS)) {
            Entity zombie = event.getEntity();
            Bukkit.broadcastMessage(getPlayerName(zombie) + " has been revived.");
            HomeBase base = gameManager.getHomeBase();
            // Coming back on the pressure plate would waste another potion
            boolean inReviver = base != null && base.isInReviver(zombie.getLocation());
            gameManager.revivePlayer(playerUuid, inReviver ? base.spawn() : zombie.getLocation());
            zombie.remove();
        }
    }

    @EventHandler
    public void onEntityTransform(EntityTransformEvent event) {
        // A zombie that drowns becomes a different mob, and the player could never be revived
        if (getPlayerUuid(event.getEntity()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        UUID playerUuid = getPlayerUuid(event.getEntity());

        if (playerUuid != null) {
            if (gameManager.isResetting() || !gameManager.isTheirZombie(playerUuid, event.getEntity().getUniqueId())) return; // They may be back already
            String playerName = getPlayerName(event.getEntity());
            Bukkit.broadcastMessage(playerName + "'s soul has been lost. The world shudders...");
            gameOver(playerUuid, playerName);
        } else if (event.getEntity() instanceof Animals) {
            Random random = new Random();
            int chance = random.nextInt(10);

            if (chance <= 2) {
                event.getDrops().add(new ItemStack(Material.BONE, (chance+1)));
            }
        }
    }

    /** Ends the run because this player died. */
    public void gameOver(UUID playerUuid, String playerName) {
        logDeath(playerUuid, playerName);
        gameManager.resetGame("Lost when " + playerName + " died");
    }

    private void logDeath(UUID playerUuid, String playerName) {
        YamlConfiguration deathLog = YamlConfiguration.loadConfiguration(plugin.getDeathLogFile());

        int deathCount = deathLog.getInt(playerName + ".deaths", 0) + 1;
        deathLog.set(playerName + ".deaths", deathCount);
        deathLog.set(playerName + ".uuid", playerUuid.toString());

        try {
            deathLog.save(plugin.getDeathLogFile());
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save death log file: " + e.getMessage());
        }

        plugin.getLogger().info(playerName + " has died " + deathCount + " times.");
    }
}
