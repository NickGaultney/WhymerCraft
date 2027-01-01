package com.whymertech.worldresetondeath.commands;

import java.util.List;
import java.util.stream.Collectors;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import com.whymertech.worldresetondeath.Curse;
import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Handicap;

/** Shows how far the run has come, or chooses whether runs have more than one objective. */
public class StagesCommand implements TabExecutor {

    private final GameManager gameManager;

    public StagesCommand(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!gameManager.isStaged()) {
                sender.sendMessage("This run has only one objective. Stages are " + (gameManager.areStagesEnabled() ? "on" : "off") + " for new runs.");
                return true;
            }
            int cleared = gameManager.getClearedObjectives().size();
            String curses = gameManager.getCurses().stream().map(Curse::title).collect(Collectors.joining(", "));
            sender.sendMessage("Stage " + (cleared + 1) + ", with " + cleared + " cleared so far.");
            sender.sendMessage("Monsters have " + gameManager.activeMobMultiplier() + "x health and damage. Curses: " + (curses.isEmpty() ? "none yet" : curses));
            if (gameManager.isWorldReady() && gameManager.isActive(Handicap.CALM)) sender.sendMessage(Handicap.CALM.title() + ": " + Handicap.CALM.description());
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }

        boolean enabled = args[0].equalsIgnoreCase("on");
        if (args.length > 1 || (!enabled && !args[0].equalsIgnoreCase("off"))) return false; // Shows the usage message

        boolean appliesNow = gameManager.setStagesEnabled(enabled);
        Bukkit.broadcastMessage((enabled ? "Runs now have more than one objective, and get harder after each one."
            : "Runs now have a single random objective.") + (appliesNow ? "" : " This starts with the next run."));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return args.length == 1 ? List.of("on", "off") : List.of();
    }
}
