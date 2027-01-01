package com.whymertech.worldresetondeath.commands;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.building.BuildingWand;
import com.whymertech.worldresetondeath.building.SavedBuild;
import com.whymertech.worldresetondeath.building.SavedBuilds;

/** Opens a Builder's blueprints, or gives one a name. */
public class BlueprintCommand implements TabExecutor {

    private static final int LONGEST_NAME = 32;

    private final BuildingWand wand;
    private final SavedBuilds builds;

    public BlueprintCommand(BuildingWand wand, SavedBuilds builds) {
        this.wand = wand;
        this.builds = builds;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players have blueprints.");
            return true;
        }
        if (args.length == 0) {
            if (wand.isHoldingWand(player)) wand.openMenu(player);
            else player.sendMessage("Hold your building wand to open your blueprints.");
            return true;
        }
        if (args.length < 3 || !args[0].equalsIgnoreCase("rename")) return false; // Shows the usage message

        int slot;
        try {
            slot = Integer.parseInt(args[1]) - 1;
        } catch (NumberFormatException e) {
            return false;
        }
        SavedBuild build = slot < 0 || slot >= SavedBuilds.SLOTS ? null : builds.of(player)[slot];
        String name = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        if (build == null) player.sendMessage("There's no blueprint in slot " + args[1] + ".");
        else if (name.length() > LONGEST_NAME) player.sendMessage("That name is too long. " + LONGEST_NAME + " letters at most.");
        else if (builds.set(player, slot, build.renamed(name))) player.sendMessage("Blueprint " + args[1] + " is called " + name + " now.");
        else player.sendMessage("Something went wrong saving that.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) return List.of("rename");
        if (args.length != 2 || !(sender instanceof Player player)) return List.of();
        return IntStream.range(0, SavedBuilds.SLOTS).filter(slot -> builds.of(player)[slot] != null).mapToObj(slot -> String.valueOf(slot + 1)).toList();
    }
}
