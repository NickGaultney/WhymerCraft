package com.whymertech.worldresetondeath.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import com.whymertech.worldresetondeath.Augment;
import com.whymertech.worldresetondeath.Augments;
import com.whymertech.worldresetondeath.GameManager;

/** Chooses whether mobs get a different augment every day. */
public class AugmentsCommand implements CommandExecutor {

    private final GameManager gameManager;
    private final Augments augments;

    public AugmentsCommand(GameManager gameManager, Augments augments) {
        this.gameManager = gameManager;
        this.augments = augments;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("Augments are " + (gameManager.isAugmentsEnabled() ? "on. " : "off.") + today());
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }

        boolean enabled = args[0].equalsIgnoreCase("on");
        if (args.length > 1 || (!enabled && !args[0].equalsIgnoreCase("off"))) return false; // Shows the usage message

        gameManager.setAugmentsEnabled(enabled);
        augments.update();
        Bukkit.broadcastMessage("Augments are now " + (enabled ? "on. Mobs get a new one every morning. " : "off.") + today());
        return true;
    }

    private String today() {
        Augment current = augments.getCurrent();
        if (!gameManager.isWorldReady() || current == null) return "";
        return "Today's is " + current.title() + ": " + current.description();
    }
}
