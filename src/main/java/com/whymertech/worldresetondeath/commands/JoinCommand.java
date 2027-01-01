package com.whymertech.worldresetondeath.commands;

import com.whymertech.worldresetondeath.PlayerHandicap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.Augments;
import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Handicap;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.roles.GenericRole;

public class JoinCommand implements CommandExecutor {
    private Plugin plugin;
    private GameManager gameManager;
    private final Augments augments;

    public JoinCommand(Plugin plugin, GameManager gameManager, Augments augments) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.augments = augments;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("join")) {
            if (sender instanceof Player) {
                Player player = (Player) sender;

                if (gameManager.isResetting()) {
                    player.sendMessage("The new world is still being built. Try again in a moment.");
                } else if (gameManager.isWorldReady()) { // Check if the world exists
                    if (!GameManager.isGameWorld(player.getWorld())) {
                        if (gameManager.playerHasJoined(player)) {
                            sender.sendMessage("Joining World...");
                            plugin.getLogger().info(sender.getName() + " executed /join command");
                            teleportPlayerToWorld(player);
                            gameManager.getObjectiveManager().showObjective(player);
                        } else {
                            if (gameManager.getRole(player) != null) {
                                sender.sendMessage("Brace yourself.");
                                plugin.getLogger().info(sender.getName() + " executed /join command");
                                gameManager.addPlayer(player);
                                GenericRole.describe(gameManager.getRole(player), player);
                                for (Handicap handicap : Handicap.values()) {
                                    if (gameManager.isActive(handicap)) player.sendMessage(Component.text(gameManager.describe(handicap), NamedTextColor.GREEN));
                                }
                                if (gameManager.getHomeBase() != null) player.sendMessage(Component.text("Home base: Put the splash potions of weakness from the ender chest in the reviver's dispenser. Then anyone who dies is revived there.", NamedTextColor.GREEN));
                                PlayerHandicap own = gameManager.getPlayerHandicap(player);
                                if (own.respawns()) player.sendMessage(Component.text("Handicap: You always respawn when you die.", NamedTextColor.GREEN));
                                if (own.damageReduction() > 0) player.sendMessage(Component.text("Handicap: You take " + own.damageReduction() + "% less damage.", NamedTextColor.GREEN));
                                augments.describe(player);
                                gameManager.getObjectiveManager().showObjective(player);
                            } else {
                                player.sendMessage("You must select a role first.");
                            }
                            
                        }
                    } else {
                        player.sendMessage("You're already in the world...");
                        plugin.getLogger().info("Player attempted to join but is already in the world: " + player.getName());
                    }
                    
                } else {
                    player.sendMessage("Couldn't find a world to join");
                    plugin.getLogger().info("Failed join command attempt by: " + player.getName());
                }
            }
            return true;
        }
        return false;
    }

    private void teleportPlayerToWorld(Player player) {
        // Coming back doesn't bring anyone back to life
        player.setGameMode(gameManager.isDead(player) ? GameMode.SPECTATOR : GameMode.SURVIVAL);
        player.teleport(gameManager.getGameSpawnLocation());
    }
}
