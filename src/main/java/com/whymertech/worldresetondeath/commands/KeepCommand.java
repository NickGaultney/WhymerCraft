package com.whymertech.worldresetondeath.commands;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;

/** Keeps a tunnel open for good. Ones that lead to something players built already stay by themselves. */
public class KeepCommand implements CommandExecutor {

    private static final int MOST_BLOCKS = 50000;

    private final GameManager gameManager;

    public KeepCommand(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }
        if (!gameManager.isPlaying(player)) {
            player.sendMessage(Component.text("You have to be in the run for that.", NamedTextColor.RED));
            return true;
        }
        int blocks = gameManager.getWorlds().keepOpen(player.getLocation().getBlock(), MOST_BLOCKS);
        player.sendMessage(blocks == 0
            ? Component.text("Nothing was dug out here, or it already stays. Stand in the tunnel or room you want to keep.", NamedTextColor.RED)
            : Component.text("This place stays open in later runs: " + blocks + (blocks == 1 ? " block." : " blocks.") + " Ores grow back in every run, but not where they'd be in the way.", NamedTextColor.GREEN));
        return true;
    }
}
