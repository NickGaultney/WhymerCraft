package com.whymertech.worldresetondeath.commands;

import java.util.List;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.roles.Role;
import com.whymertech.worldresetondeath.roles.RoleBook;

/** Opens a book about a role. */
public class RoleInfoCommand implements TabExecutor {

    private final GameManager gameManager;

    public RoleInfoCommand(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can read about roles.");
            return true;
        }

        String name = String.join("", args); // Some names have a space in them
        Role role = name.isEmpty() ? gameManager.getRole(player) : gameManager.getRoleFromName(player, name);
        if (role == null) {
            player.sendMessage(name.isEmpty() ? "You don't have a role yet. Use /roleinfo <role> to read about one."
                : "There is no role called " + name + ". Press Tab after /roleinfo to see them all.");
            return true;
        }
        RoleBook.open(player, role, !gameManager.playerHasJoined(player));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) return List.of();
        return GameManager.ROLE_NAMES.stream().filter(role -> role.toLowerCase().startsWith(args[0].toLowerCase())).toList();
    }
}
