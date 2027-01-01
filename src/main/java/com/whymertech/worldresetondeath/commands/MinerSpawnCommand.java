package com.whymertech.worldresetondeath.commands;

import java.util.List;
import java.util.stream.Stream;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import com.whymertech.worldresetondeath.GameManager;

/** Chooses whether Miners start underground or where everyone else does. */
public class MinerSpawnCommand implements TabExecutor {

    private final GameManager gameManager;

    public MinerSpawnCommand(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("Miners start " + describe() + ".");
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }

        boolean underground = args[0].equalsIgnoreCase("underground");
        if (args.length > 1 || (!underground && !args[0].equalsIgnoreCase("spawn"))) return false; // Shows the usage message

        gameManager.setMinersStartUnderground(underground);
        Bukkit.broadcastMessage("Miners who join a run now start " + describe() + ".");
        return true;
    }

    private String describe() {
        return gameManager.doMinersStartUnderground() ? "deep underground" : "at spawn, like everyone else";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1 || !sender.isOp()) return List.of();
        return Stream.of("underground", "spawn").filter(option -> option.startsWith(args[0].toLowerCase())).toList();
    }
}
