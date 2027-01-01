package com.whymertech.worldresetondeath.commands;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import com.whymertech.worldresetondeath.GameManager;

/** Revives someone right away, or chooses whether dead players can be revived. */
public class ReviveCommand implements TabExecutor {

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

        if (args.length > 1) return false; // Shows the usage message

        boolean enabled = args[0].equalsIgnoreCase("on");
        if (!enabled && !args[0].equalsIgnoreCase("off")) {
            revive(sender, args[0]);
            return true;
        }

        boolean appliesNow = gameManager.setReviveEnabled(enabled);
        Bukkit.broadcastMessage("Reviving is now " + onOrOff(enabled) + (appliesNow ? "." : ", starting with the next run."));
        return true;
    }

    /** Brings them back at the run's spawn. Their zombie disappears by itself. */
    private void revive(CommandSender sender, String name) {
        UUID uuid = gameManager.isWorldReady() && !gameManager.isResetting() ? gameManager.getDeadPlayer(name) : null;
        if (uuid == null) {
            List<String> dead = gameManager.getDeadPlayerNames();
            sender.sendMessage(name + " isn't dead. " + (dead.isEmpty() ? "Nobody is." : "Dead: " + String.join(", ", dead)));
            return;
        }

        // The same name, but with the right capital letters
        String realName = gameManager.getDeadPlayerNames().stream().filter(name::equalsIgnoreCase).findFirst().orElse(name);
        gameManager.revivePlayer(uuid, gameManager.getGameSpawnLocation());
        Bukkit.broadcastMessage(realName + " has been revived.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1 || !sender.isOp()) return List.of();
        return Stream.concat(gameManager.getDeadPlayerNames().stream(), Stream.of("on", "off"))
            .filter(option -> option.toLowerCase().startsWith(args[0].toLowerCase())).toList();
    }

    private static String onOrOff(boolean enabled) {
        return enabled ? "on" : "off";
    }
}
