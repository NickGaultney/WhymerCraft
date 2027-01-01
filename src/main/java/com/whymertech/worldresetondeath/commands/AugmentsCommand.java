package com.whymertech.worldresetondeath.commands;

import java.util.Locale;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import com.whymertech.worldresetondeath.Augment;
import com.whymertech.worldresetondeath.Augments;
import com.whymertech.worldresetondeath.Curse;
import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Handicap;

/** Chooses how many augments there are each day, if any. */
public class AugmentsCommand implements CommandExecutor {

    private final GameManager gameManager;
    private final Augments augments;

    public AugmentsCommand(GameManager gameManager, Augments augments) {
        this.gameManager = gameManager;
        this.augments = augments;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            int perDay = gameManager.getAugmentsPerDay();
            sender.sendMessage("Augments are " + (perDay == 0 ? "off." : "on, with " + perDay + " each day."));
            sendToday(sender);
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }
        if (args.length > 1) return false; // Shows the usage message

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "on" -> gameManager.setAugmentsEnabled(true);
            case "off" -> gameManager.setAugmentsEnabled(false);
            case "1", "2", "3" -> gameManager.setAugmentsPerDay(Integer.parseInt(args[0]));
            default -> {
                return false;
            }
        }
        augments.update();

        int perDay = gameManager.getAugmentsPerDay();
        Bukkit.broadcastMessage(perDay == 0 ? "Augments are now off."
            : "Augments are now on. There " + (perDay == 1 ? "is a new one" : "are " + perDay + " new ones") + " every morning.");
        sendToday(Bukkit.getConsoleSender());
        Bukkit.getOnlinePlayers().forEach(this::sendToday);
        return true;
    }

    private void sendToday(CommandSender receiver) {
        if (!gameManager.isWorldReady()) return;
        if (gameManager.isActive(Handicap.CALM)) receiver.sendMessage(Handicap.CALM.title() + ": " + Handicap.CALM.description());
        for (Augment augment : augments.getCurrent()) {
            receiver.sendMessage("Today: " + augment.title() + ". " + augments.describe(augment));
        }
        for (Curse curse : gameManager.getCurses()) {
            receiver.sendMessage("Curse: " + curse.title() + ". " + curse.description());
        }
    }
}
