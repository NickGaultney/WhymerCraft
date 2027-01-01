package com.whymertech.worldresetondeath.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import com.whymertech.worldresetondeath.DifficultyScaler;
import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Handicap;

/** Chooses whether mobs get more dangerous as a run goes on, and whether they ambush players. */
public class ScalingCommand implements CommandExecutor {

    private final GameManager gameManager;
    private final DifficultyScaler scaler;

    public ScalingCommand(GameManager gameManager, DifficultyScaler scaler) {
        this.gameManager = gameManager;
        this.scaler = scaler;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("Difficulty scaling is " + (gameManager.isScalingEnabled() ? "on." : "off."));
            if (gameManager.isWorldReady()) {
                sender.sendMessage("Nights passed: " + gameManager.nightsPassed() + ". " + scaler.describe());
                if (gameManager.isActive(Handicap.CALM)) sender.sendMessage(gameManager.describe(Handicap.CALM));
            }
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }

        boolean enabled = args[0].equalsIgnoreCase("on");
        if (args.length > 1 || (!enabled && !args[0].equalsIgnoreCase("off"))) return false; // Shows the usage message

        gameManager.setScalingEnabled(enabled);
        Bukkit.broadcastMessage(enabled
            ? "Difficulty scaling is now on. Mobs get more dangerous every 2 nights, and ambush you from dark places every few minutes, starting on day 2."
            : "Difficulty scaling is now off.");
        scaler.update();
        return true;
    }
}
