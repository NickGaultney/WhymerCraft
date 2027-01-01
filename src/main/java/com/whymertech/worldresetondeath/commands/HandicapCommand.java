package com.whymertech.worldresetondeath.commands;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Handicap;

/** Chooses what makes the start of a run easier. */
public class HandicapCommand implements TabExecutor {

    private final GameManager gameManager;

    public HandicapCommand(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            for (Handicap handicap : Handicap.values()) {
                sender.sendMessage(handicap.title() + " (" + handicap.key() + ") is " + onOrOff(gameManager.hasHandicap(handicap)) + " in this run and "
                    + onOrOff(gameManager.isHandicapEnabledForNewRuns(handicap)) + " for new runs. " + handicap.description());
            }
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }
        if (args.length != 2) return false; // Shows the usage message

        Handicap handicap = Arrays.stream(Handicap.values()).filter(each -> each.key().equalsIgnoreCase(args[0])).findFirst().orElse(null);
        boolean enabled = args[1].equalsIgnoreCase("on");
        if (handicap == null || (!enabled && !args[1].equalsIgnoreCase("off"))) return false;

        boolean appliesNow = gameManager.setHandicap(handicap, enabled);
        Bukkit.broadcastMessage("Handicap: " + handicap.title() + " is now " + onOrOff(enabled) + (appliesNow ? ". " : ", starting with the next run. ")
            + (enabled ? handicap.description() : ""));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.isOp() || args.length > 2) return List.of();
        Stream<String> options = args.length == 1 ? Arrays.stream(Handicap.values()).map(Handicap::key) : Stream.of("on", "off");
        return options.filter(option -> option.startsWith(args[args.length - 1].toLowerCase())).toList();
    }

    private static String onOrOff(boolean enabled) {
        return enabled ? "on" : "off";
    }
}
