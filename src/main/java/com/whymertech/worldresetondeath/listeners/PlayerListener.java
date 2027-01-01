package com.whymertech.worldresetondeath.listeners;

import com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import com.whymertech.worldresetondeath.GameManager;

public class PlayerListener implements Listener {

    private final GameManager gameManager;

    public PlayerListener(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (gameManager.playerHasJoined(player)) {
            if (isInLobby(player)) {
                player.teleport(GameManager.getLobbySpawnLocation()); // The lobby may have changed since they left
            }
            gameManager.restoreSpectator(player);
        } else {
            gameManager.resetPlayer(player);
        }
        player.sendMessage(welcomeMessage());
        gameManager.getObjectiveManager().showObjective(player); // Only if they logged back into the run
    }

    /** Everyone would get the same advancements again in every run. The hidden ones that unlock recipes still work. */
    @EventHandler(ignoreCancelled = true)
    public void onAdvancement(PlayerAdvancementCriterionGrantEvent event) {
        if (!event.getAdvancement().getKey().getKey().startsWith("recipes/")) event.setCancelled(true);
    }

    private Component welcomeMessage() {
        Component header = Component.text("--------- ", NamedTextColor.YELLOW)
            .append(Component.text("Welcome", NamedTextColor.WHITE))
            .append(Component.text(" ----------------------------"))
            .appendNewline();

        if (!gameManager.isWorldReady()) {
            return header.append(Component.text("There's no world to play in right now.", NamedTextColor.WHITE));
        }

        Component status = gameManager.zombieExists()
            ? Component.text("One of your players counts among the dead...", NamedTextColor.RED)
            : Component.text("Everybody is alive!", NamedTextColor.GREEN);

        return header.append(Component.text()
            .color(NamedTextColor.WHITE)
            .append(Component.text("Welcome to game "))
            .append(Component.text(gameManager.getGameNumber(), NamedTextColor.YELLOW))
            .append(Component.text("! The objective is: "))
            .append(Component.text(gameManager.getObjectiveMaterial().toString(), NamedTextColor.BLUE))
            .appendNewline()
            .append(Component.text("The current mob multiplier is "))
            .append(Component.text(gameManager.activeMobMultiplier(), NamedTextColor.RED))
            .appendNewline()
            .append(status));
    }

    // Runs last, because other listeners still need the player's role when they log off
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        gameManager.rememberCarried(event.getPlayer());
        gameManager.forgetPlayer(event.getPlayer());
    }

    private static boolean isInLobby(Player player) {
        return player.getWorld().getName().equals(GameManager.LOBBY_WORLD_NAME);
    }

    /** Nobody can die by falling off the lobby. */
    @EventHandler
    public void onVoidDamage(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID && event.getEntity() instanceof Player player && isInLobby(player)) {
            event.setCancelled(true);
            player.setFallDistance(0);
            player.teleport(GameManager.getLobbySpawnLocation());
        }
    }

    /** Without this, leaving The End would send players to the lobby, because that's the server's main world. */
    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        if (gameManager.playerHasJoined(event.getPlayer())
                && gameManager.isWorldReady()
                && !GameManager.isGameWorld(event.getRespawnLocation().getWorld())) {
            event.setRespawnLocation(gameManager.getGameSpawnLocation());
        }
    }
}
