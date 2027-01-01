package com.whymertech.worldresetondeath.commands;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Handicap;

/** Chooses what makes the start of a run easier, and which players always respawn. */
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
            var players = gameManager.getRespawningPlayers().values();
            sender.sendMessage("Players who always respawn: " + (players.isEmpty() ? "none" : String.join(", ", players)));
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }
        if (args.length != 2) return false; // Shows the usage message

        Handicap handicap = Arrays.stream(Handicap.values()).filter(each -> each.key().equalsIgnoreCase(args[0])).findFirst().orElse(null);
        boolean enabled = args[1].equalsIgnoreCase("on");
        if (!enabled && !args[1].equalsIgnoreCase("off")) return false;
        if (handicap == null) {
            setAlwaysRespawns(sender, args[0], enabled);
            return true;
        }

        boolean appliesNow = gameManager.setHandicap(handicap, enabled);
        Bukkit.broadcastMessage("Handicap: " + handicap.title() + " is now " + onOrOff(enabled) + (appliesNow ? ". " : ", starting with the next run. ")
            + (enabled ? handicap.description() : ""));
        return true;
    }

    private void setAlwaysRespawns(CommandSender sender, String typedName, boolean enabled) {
        UUID uuid = null;
        String name = null;
        // Someone who already has it can be found even if the server has forgotten them
        for (var player : gameManager.getRespawningPlayers().entrySet()) {
            if (!player.getValue().equalsIgnoreCase(typedName)) continue;
            uuid = player.getKey();
            name = player.getValue();
        }
        OfflinePlayer known = Bukkit.getPlayerExact(typedName);
        if (known == null) known = Bukkit.getOfflinePlayerIfCached(typedName);
        if (uuid == null && known != null) {
            uuid = known.getUniqueId();
            name = known.getName();
        }
        if (uuid == null || name == null) {
            sender.sendMessage("There's no handicap or player called " + typedName + ". Players have to join the server once first.");
            return;
        }

        gameManager.setAlwaysRespawns(uuid, name, enabled);
        Bukkit.broadcastMessage("Handicap: " + name + (enabled ? " now always respawns with their items instead of leaving a zombie." : " no longer always respawns."));
        if (enabled && gameManager.isDead(uuid)) sender.sendMessage(name + " is still dead. Use /revive " + name + " to bring them back.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.isOp() || args.length > 2) return List.of();
        Stream<String> names = Stream.concat(Bukkit.getOnlinePlayers().stream().map(Player::getName), gameManager.getRespawningPlayers().values().stream());
        Stream<String> options = args.length == 1 ? Stream.concat(Arrays.stream(Handicap.values()).map(Handicap::key), names).distinct() : Stream.of("on", "off");
        return options.filter(option -> option.toLowerCase().startsWith(args[args.length - 1].toLowerCase())).toList();
    }

    private static String onOrOff(boolean enabled) {
        return enabled ? "on" : "off";
    }
}
