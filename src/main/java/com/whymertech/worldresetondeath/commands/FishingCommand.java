package com.whymertech.worldresetondeath.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import com.whymertech.worldresetondeath.roles.FisherManRole;

/** Shows what a Fisherman can catch and how likely it is. */
public class FishingCommand implements CommandExecutor {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        FisherManRole.describeDrops().forEach(sender::sendMessage);
        return true;
    }
}
