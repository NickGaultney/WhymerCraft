package com.whymertech.worldresetondeath.commands;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.Feat;
import com.whymertech.worldresetondeath.challenges.Unlocks;
import com.whymertech.worldresetondeath.listeners.LobbyItemListener;
import com.whymertech.worldresetondeath.roles.Role;

public class RoleCommand implements CommandExecutor {

    private final GameManager gameManager;
    private final Unlocks unlocks;
    private final LobbyItemListener menu;

    public RoleCommand(GameManager gameManager, Unlocks unlocks, LobbyItemListener menu) {
        this.gameManager = gameManager;
        this.unlocks = unlocks;
        this.menu = menu;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Only players can choose roles!");
            return true;
        }

        Player player = (Player) sender;

        String roleName = String.join("", args); // Some names have a space in them
        Role role;

        if (gameManager.playerHasJoined(player)) {
            player.sendMessage("You can't change your role in the middle of a run.");
            return true;
        }
        if (roleName.isEmpty()) {
            menu.openRoleSelectorMenu(player);
            return true;
        }

        boolean noRepeats = roleName.equalsIgnoreCase("randomNoRepeats");
        if (noRepeats || roleName.equalsIgnoreCase("random")) roleName = unlocks.pickRandom(player, noRepeats);

        role = gameManager.getRoleFromName(player, roleName);
        if (role == null) {
            player.sendMessage("There is no role called " + roleName + ". Press Tab after /role to see them all.");
            return true;
        }

        Feat locked = unlocks.lockedBy(player, role.name());
        if (locked != null) {
            player.sendMessage(Component.text(locked.role() + " is locked. ", NamedTextColor.RED).append(Component.text(unlocks.isReady(player.getUniqueId(), locked)
                ? "You've earned a fight for it, so use /challenge " + locked.role() + " during a run." : locked.description() + " to earn a fight for it.", NamedTextColor.GRAY)));
            return true;
        }

        gameManager.setRole(player, role);
        player.sendMessage("You have chosen the role: " + role.name());
        return true;
    }
}
