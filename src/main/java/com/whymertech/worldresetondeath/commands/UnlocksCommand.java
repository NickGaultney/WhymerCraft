package com.whymertech.worldresetondeath.commands;

import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.Feat;
import com.whymertech.worldresetondeath.challenges.Unlocks;

/** Shows how to unlock each role, or chooses whether roles have to be unlocked at all. */
public class UnlocksCommand implements TabExecutor {

    private final GameManager gameManager;
    private final Unlocks unlocks;

    public UnlocksCommand(GameManager gameManager, Unlocks unlocks) {
        this.gameManager = gameManager;
        this.unlocks = unlocks;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!gameManager.areUnlocksEnabled()) sender.sendMessage("Every role is unlocked right now.");
            else if (sender instanceof Player player) show(player);
            else sender.sendMessage("Players have to unlock roles.");
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }

        boolean enabled = args[0].equalsIgnoreCase("on");
        if (args.length > 1 || (!enabled && !args[0].equalsIgnoreCase("off"))) return false; // Shows the usage message

        gameManager.setUnlocksEnabled(enabled);
        Bukkit.broadcastMessage(enabled ? "Roles have to be unlocked now. Use /unlocks to see how." : "Everyone can pick any role now.");
        return true;
    }

    private void show(Player player) {
        player.sendMessage(Component.text("Do these to earn a fight for a role:", NamedTextColor.GOLD));
        for (Feat feat : Feat.values()) {
            Component line = unlocks.isUnlocked(player.getUniqueId(), feat) ? Component.text("Unlocked", NamedTextColor.GREEN)
                : unlocks.isReady(player.getUniqueId(), feat) ? Component.text("Win the fight: /challenge " + feat.role(), NamedTextColor.YELLOW)
                : Component.text(feat.description() + " (" + unlocks.getProgress(player.getUniqueId(), feat) + "/" + feat.goal() + ")", NamedTextColor.GRAY);
            player.sendMessage(Component.text(" " + feat.role() + ": ", NamedTextColor.WHITE).append(line));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return args.length == 1 && sender.isOp() ? List.of("on", "off") : List.of();
    }
}
