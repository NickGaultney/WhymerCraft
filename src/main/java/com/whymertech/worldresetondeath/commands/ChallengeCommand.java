package com.whymertech.worldresetondeath.commands;

import java.util.List;
import java.util.stream.Collectors;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.Arenas;
import com.whymertech.worldresetondeath.challenges.Feat;
import com.whymertech.worldresetondeath.challenges.Unlocks;

/** Lets players fight for a role once they've done its feat. */
public class ChallengeCommand implements TabExecutor {

    private final GameManager gameManager;
    private final Unlocks unlocks;
    private final Arenas arenas;

    public ChallengeCommand(GameManager gameManager, Unlocks unlocks, Arenas arenas) {
        this.gameManager = gameManager;
        this.unlocks = unlocks;
        this.arenas = arenas;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can fight for a role.");
            return true;
        }
        if (!gameManager.areUnlocksEnabled()) {
            player.sendMessage("Every role is unlocked right now.");
            return true;
        }
        List<Feat> ready = unlocks.getReady(player);
        if (ready.isEmpty()) {
            player.sendMessage("You haven't earned a fight yet. Use /unlocks to see what to do.");
            return true;
        }
        if (!gameManager.isPlaying(player)) {
            player.sendMessage("You have to be in the run for that.");
            return true;
        }
        Feat feat = args.length == 0 ? (ready.size() == 1 ? ready.getFirst() : null) : Feat.forRole(String.join("", args));
        if (feat == null || !ready.contains(feat)) {
            player.sendMessage("You can fight for: " + ready.stream().map(Feat::role).collect(Collectors.joining(", ")) + ". Pick one with /challenge <role>");
            return true;
        }
        arenas.summon(player, feat);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return args.length == 1 && sender instanceof Player player
            ? unlocks.getReady(player).stream().map(feat -> feat.role().replace(" ", "")).filter(role -> role.toLowerCase().startsWith(args[0].toLowerCase())).toList() : List.of();
    }
}
