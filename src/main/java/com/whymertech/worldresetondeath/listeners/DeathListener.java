package com.whymertech.worldresetondeath.listeners;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;
import org.joml.Random;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

import java.io.IOException;
import java.util.UUID;

public class DeathListener implements Listener {

    private final Plugin plugin;
    private final GameManager gameManager;

    // Saved with the zombie, so it still belongs to its player after a restart
    private final NamespacedKey playerUuidKey;
    private final NamespacedKey playerNameKey;

    public DeathListener(Plugin plugin, GameManager gameManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerUuidKey = new NamespacedKey(plugin, "player_uuid");
        this.playerNameKey = new NamespacedKey(plugin, "player_name");
    }

    @EventHandler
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

        if (gameManager.zombieExists()) {
            Bukkit.broadcastMessage(player.getName() + " you're dead...and so is everyone else.");
            gameOver(player.getUniqueId(), player.getName());
            return;
        }

        boolean canRevive = gameManager.isReviveEnabled();
        if (!canRevive && gameManager.countJoinedPlayers() <= 1) {
            // Playing alone without revives, so there is nobody left to carry on
            Bukkit.broadcastMessage(player.getName() + " died, and there are no revives in this run.");
            gameOver(player.getUniqueId(), player.getName());
            return;
        }

        Component deathMessage = event.deathMessage();
        if (deathMessage != null) {
            Bukkit.broadcast(deathMessage);
        }
        Bukkit.broadcastMessage("Their strength grows stronger");

        gameManager.addDeadPlayer(player);
        player.closeInventory();
        player.setGameMode(GameMode.SPECTATOR);
        if (canRevive) {
            spawnPlayerZombie(player);
        } else {
            Bukkit.broadcastMessage(player.getName() + " can't be revived in this run. One more death ends it.");
        }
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
        Location spawnLocation = gameManager.getGameSpawnLocation();
        spawnLocation.getChunk().load(true);

        Zombie zombie = spawnLocation.getWorld().spawn(spawnLocation, Zombie.class);
        zombie.setCustomName(player.getName());
        zombie.setCustomNameVisible(true);
        zombie.getEquipment().setArmorContents(player.getInventory().getArmorContents());
        zombie.setHealth(20.0);
        zombie.setPersistent(true);
        zombie.setRemoveWhenFarAway(false);
        zombie.setAdult();
        zombie.getPersistentDataContainer().set(playerUuidKey, PersistentDataType.STRING, player.getUniqueId().toString());
        zombie.getPersistentDataContainer().set(playerNameKey, PersistentDataType.STRING, player.getName());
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
        if (playerUuid == null) return;

        if (event.getAction() == EntityPotionEffectEvent.Action.ADDED && event.getNewEffect().getType().equals(PotionEffectType.WEAKNESS)) {
            Entity zombie = event.getEntity();
            Bukkit.broadcastMessage(getPlayerName(zombie) + " has been revived.");
            gameManager.revivePlayer(playerUuid, zombie.getLocation());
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
            if (gameManager.isResetting() || !gameManager.zombieExists()) return;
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

    private void gameOver(UUID playerUuid, String playerName) {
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
