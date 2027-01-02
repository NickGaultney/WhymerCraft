package com.whymertech.worldresetondeath.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.WorldType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import com.whymertech.worldresetondeath.SeedManager;

public class NextSeedCommand implements TabExecutor {

    private final SeedManager seedManager;

    public NextSeedCommand(SeedManager seedManager) {
        this.seedManager = seedManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }
        if (args.length > 2) return false; // Shows the usage message

        if (args.length > 0) {
            SeedManager.Mode mode = findMode(args[0]);
            if (args.length == 1 && mode != null) {
                seedManager.setMode(mode);
            } else {
                Long seed = SeedManager.parseSeed(args[0]);
                if (seed == null) {
                    sender.sendMessage("The seed has to be a whole number, \"same\", \"random\" or \"pool\".");
                    return true;
                }

                WorldType type = args.length == 2 ? findWorldType(args[1]) : WorldType.NORMAL;
                if (type == null) {
                    sender.sendMessage("There is no world type called " + args[1] + ". Press Tab after the seed to see them all.");
                    return true;
                }
                seedManager.selectNextSeed(new SeedManager.SeedChoice(seed, type));
            }
        }

        sender.sendMessage(seedManager.describeNextSeed());
        if (args.length == 1 && findMode(args[0]) == SeedManager.Mode.RANDOM) {
            sender.sendMessage(Component.text("Relics stay in the world they were won in. With a new world every run, you start without any each time.", NamedTextColor.YELLOW));
        }
        return true;
    }

    private static SeedManager.Mode findMode(String name) {
        for (SeedManager.Mode mode : SeedManager.Mode.values()) {
            if (mode.name().equalsIgnoreCase(name)) return mode;
        }
        return null;
    }

    private static WorldType findWorldType(String name) {
        for (WorldType type : WorldType.values()) {
            if (type.name().equalsIgnoreCase(name)) return type;
        }
        return null;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.add("same");
            options.add("random");
            options.add("pool");
        } else if (args.length == 2) {
            for (WorldType type : WorldType.values()) {
                options.add(type.name().toLowerCase(Locale.ROOT));
            }
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.startsWith(typed)).toList();
    }
}
