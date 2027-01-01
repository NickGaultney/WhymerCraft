package com.whymertech.worldresetondeath.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import com.whymertech.worldresetondeath.GameManager;

/** Chooses whether dead players can be revived. */
public class ReviveCommand implements CommandExecutor {

    private final GameManager gameManager;

    public ReviveCommand(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("Reviving is " + onOrOff(gameManager.isReviveEnabled()) + " in this run and "
                + onOrOff(gameManager.isReviveEnabledForNewRuns()) + " for new runs.");
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }

        boolean enabled = args[0].equalsIgnoreCase("on");
        if (args.length > 1 || (!enabled && !args[0].equalsIgnoreCase("off"))) return false; // Shows the usage message

        boolean appliesNow = gameManager.setReviveEnabled(enabled);
        Bukkit.broadcastMessage("Reviving is now " + onOrOff(enabled) + (appliesNow ? "." : ", starting with the next run."));
        return true;
    }

    private static String onOrOff(boolean enabled) {
        return enabled ? "on" : "off";
    }
}
