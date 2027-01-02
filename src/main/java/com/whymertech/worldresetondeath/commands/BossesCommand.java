package com.whymertech.worldresetondeath.commands;

import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import com.whymertech.worldresetondeath.GameManager;

/** Shows or chooses whether the dragon and the Wither are harder than usual. */
public class BossesCommand implements TabExecutor {

    private final GameManager gameManager;

    public BossesCommand(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("The Ender Dragon and the Wither are " + (gameManager.hasHardBosses() ? "hard" : "normal") + " in this run, and "
                + (gameManager.areBossesHardForNewRuns() ? "hard" : "normal") + " in new runs.");
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }

        boolean hard = args[0].equalsIgnoreCase("hard");
        if (args.length > 1 || (!hard && !args[0].equalsIgnoreCase("normal"))) return false; // Shows the usage message

        boolean appliesNow = gameManager.setHardBosses(hard);
        Bukkit.broadcastMessage((hard ? "The Ender Dragon and the Wither are much harder now." : "The Ender Dragon and the Wither are like in ordinary Minecraft now.")
            + (appliesNow ? "" : " This starts with the next run."));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return args.length == 1 ? List.of("normal", "hard") : List.of();
    }
}
