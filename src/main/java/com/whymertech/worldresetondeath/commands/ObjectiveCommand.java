package com.whymertech.worldresetondeath.commands;

import java.util.List;
import java.util.Locale;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.ObjectiveManager;

/** Shows what the current run needs, or changes it. */
public class ObjectiveCommand implements TabExecutor {

    private final GameManager gameManager;

    public ObjectiveCommand(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage((gameManager.isStaged() ? "Stage " + (gameManager.getClearedObjectives().size() + 1) + ". " : "")
                + "The objective is: " + name(gameManager.getObjectiveMaterial()));
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }
        if (args.length > 1) return false; // Shows the usage message

        Material objective = ObjectiveManager.OBJECTIVES.stream()
            .filter(material -> name(material).equalsIgnoreCase(args[0])).findFirst().orElse(null);
        if (objective == null) {
            sender.sendMessage("Pick one of: " + String.join(", ", names()));
            return true;
        }
        if (!gameManager.isWorldReady()) {
            sender.sendMessage("There's no run to change right now. Try again in a moment.");
            return true;
        }

        gameManager.setObjective(objective);
        Bukkit.broadcastMessage("The objective is now: " + name(objective));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) return List.of();
        return names().stream().filter(name -> name.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }

    private static List<String> names() {
        return ObjectiveManager.OBJECTIVES.stream().map(ObjectiveCommand::name).toList();
    }

    private static String name(Material material) {
        return material.getKey().getKey();
    }
}
