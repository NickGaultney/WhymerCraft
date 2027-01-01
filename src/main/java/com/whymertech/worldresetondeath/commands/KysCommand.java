package com.whymertech.worldresetondeath.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

public class KysCommand implements CommandExecutor {
    private Plugin plugin;
    private GameManager gameManager;

    public KysCommand(Plugin plugin, GameManager gameManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("kys")) {
            if (!sender.isOp()) { // Operators and the console
                sender.sendMessage("You do not have permission to use this command.");
                plugin.getLogger().info("Unauthorized kys command attempt by: " + sender.getName());
            } else if (gameManager.isResetting()) {
                sender.sendMessage("A new world is already being built.");
            } else {
                if (gameManager.isWorldReady()) {
                    Bukkit.broadcastMessage(sender.getName() + " ended the run.");
                }
                sender.sendMessage("Kill Yourself");
                plugin.getLogger().info(sender.getName() + " executed /kys command");
                gameManager.resetGame("Abandoned");
            }
            return true;
        }
        return false;
    }
}
