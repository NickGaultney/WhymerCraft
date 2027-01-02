package com.whymertech.worldresetondeath.commands;

import com.whymertech.worldresetondeath.HomeBase;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Handicap;
import com.whymertech.worldresetondeath.PlayerHandicap;

/** Chooses for how many nights the start of a run is easier, and which players have it easier all the time. */
public class HandicapCommand implements TabExecutor {

    private static final String BASE = "base";
    private static final String RESOURCES = "resources";
    private static final String LIMIT = "limit";
    private static final int DEFAULT_RESOURCES = 25;

    private final GameManager gameManager;

    public HandicapCommand(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            list(sender);
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }

        if (args[0].equalsIgnoreCase(BASE)) return args.length == 2 && setHomeBase(sender, args[1]);
        if (args[0].equalsIgnoreCase(RESOURCES)) return args.length == 2 ? setResources(args[1]) : args.length == 3 && args[1].equalsIgnoreCase(LIMIT) && setResourceLimit(args[2]);
        Handicap handicap = Arrays.stream(Handicap.values()).filter(each -> each.key().equalsIgnoreCase(args[0])).findFirst().orElse(null);
        if (handicap != null) return args.length == 2 && setNights(handicap, args[1]); // Shows the usage message if it's false

        // Turning something on or off without saying what is about respawning
        String what = args.length == 2 ? "respawn" : args.length == 3 ? args[1].toLowerCase() : "";
        String value = args[args.length - 1];
        return switch (what) {
            case "respawn" -> {
                if (!value.equalsIgnoreCase("on") && !value.equalsIgnoreCase("off")) yield false;
                setAlwaysRespawns(sender, args[0], value.equalsIgnoreCase("on"));
                yield true;
            }
            case "damage" -> {
                int percent = value.equalsIgnoreCase("off") ? 0 : parse(value.replace("%", ""), 100);
                if (percent >= 0) setDamageReduction(sender, args[0], percent);
                yield percent >= 0;
            }
            default -> false;
        };
    }

    private void list(CommandSender sender) {
        for (Handicap handicap : Handicap.values()) {
            int now = gameManager.getHandicapNights(handicap);
            int later = gameManager.getHandicapNightsForNewRuns(handicap);
            sender.sendMessage(handicap.title() + " (" + handicap.key() + "): " + nights(now) + " in this run, " + nights(later) + " for new runs."
                + (now + later > 0 ? " " + handicap.description(now > 0 ? now : later) : ""));
        }
        sender.sendMessage("Home base (" + BASE + "): " + describeBase(gameManager.getHomeBasePotions()) + " in this run, " + describeBase(gameManager.getHomeBasePotionsForNewRuns()) + " for new runs.");
        sender.sendMessage("Saved resources (" + RESOURCES + "): " + (gameManager.getSavedResources() == 0 ? "off" : gameManager.getSavedResources() + "% of what everyone finds is added to what every next run starts with, "
            + (gameManager.areSavedResourcesLimited() ? "with" : "without") + " a limit on rare things") + ".");
        var players = gameManager.getPlayerHandicaps().values();
        sender.sendMessage("Players with a handicap: " + (players.isEmpty() ? "none" : ""));
        players.forEach(player -> sender.sendMessage("- " + player.name() + ": " + player.describe()));
    }

    private boolean setNights(Handicap handicap, String value) {
        int nights = switch (value.toLowerCase()) {
            case "on" -> Handicap.DEFAULT_NIGHTS;
            case "off" -> 0;
            default -> parse(value, Handicap.MOST_NIGHTS);
        };
        if (nights < 0) return false;

        boolean appliesNow = gameManager.setHandicap(handicap, nights);
        Bukkit.broadcastMessage("Handicap: " + handicap.title() + " is now " + (nights == 0 ? "off" : "on for " + nights(nights)) + (appliesNow ? ". " : ", starting with the next run. ")
            + (nights == 0 ? "" : handicap.description(nights)));
        return true;
    }

    private boolean setHomeBase(CommandSender sender, String value) {
        boolean off = value.equalsIgnoreCase("off");
        int potions = value.equalsIgnoreCase("on") ? HomeBase.DEFAULT_POTIONS : parse(value, HomeBase.MOST_POTIONS);
        if (!off && potions < 0) return false;

        boolean appliesNow = gameManager.setHomeBase(off ? HomeBase.OFF : potions);
        Bukkit.broadcastMessage("Handicap: Home base is now " + describeBase(off ? HomeBase.OFF : potions) + (appliesNow ? "." : ", starting with the next run.")
            + (off ? "" : " There's a house at spawn that can revive dead players, if its dispenser has splash potions of weakness."));
        if (!off && !gameManager.isReviveEnabledForNewRuns()) sender.sendMessage("Reviving is off for new runs, so the reviver won't be of any use. Use /revive on to change that.");
        return true;
    }

    private boolean setResources(String value) {
        int percent = value.equalsIgnoreCase("off") ? 0 : value.equalsIgnoreCase("on") ? DEFAULT_RESOURCES : parse(value.replace("%", ""), 100);
        if (percent < 0) return false;
        gameManager.setSavedResources(percent);
        Bukkit.broadcastMessage("Handicap: Saved resources " + (percent == 0 ? "are now off. What was saved is gone when this run ends." : "are now " + percent + "%. When a run ends, that much of what everyone found in it is added to what every next run starts with: ores, metals, gems, coal, redstone, and rare things like blaze rods and ender pearls."));
        return true;
    }

    private boolean setResourceLimit(String value) {
        boolean on = value.equalsIgnoreCase("on");
        if (!on && !value.equalsIgnoreCase("off")) return false;
        gameManager.setSavedResourcesLimited(on);
        Bukkit.broadcastMessage("Handicap: " + (on ? "There's now a limit to how many blaze rods, ender pearls and other rare things are saved. What's saved already stays."
            : "There's no limit anymore to how many blaze rods, ender pearls and other rare things are saved."));
        return true;
    }

    private static String describeBase(int potions) {
        return potions == HomeBase.OFF ? "off" : "on with " + (potions == 0 ? "no weakness potions" : potions == 1 ? "1 weakness potion" : potions + " weakness potions");
    }

    private void setAlwaysRespawns(CommandSender sender, String typedName, boolean enabled) {
        UUID uuid = change(sender, typedName, handicap -> handicap.withRespawns(enabled));
        if (uuid == null) return;

        String name = nameOf(uuid, typedName);
        Bukkit.broadcastMessage("Handicap: " + name + (enabled ? " now always respawns with their items instead of leaving a zombie." : " no longer always respawns."));
        if (enabled && gameManager.isDead(uuid)) sender.sendMessage(name + " is still dead. Use /revive " + name + " to bring them back.");
    }

    private void setDamageReduction(CommandSender sender, String typedName, int percent) {
        UUID uuid = change(sender, typedName, handicap -> handicap.withDamageReduction(percent));
        if (uuid == null) return;
        Bukkit.broadcastMessage("Handicap: " + nameOf(uuid, typedName) + (percent == 0 ? " takes normal damage again." : " now takes " + percent + "% less damage."));
    }

    /** @return who was changed, or null if nobody has that name */
    private UUID change(CommandSender sender, String typedName, UnaryOperator<PlayerHandicap> change) {
        // Someone who already has one can be found even if the server has forgotten them
        for (var player : gameManager.getPlayerHandicaps().entrySet()) {
            if (!player.getValue().name().equalsIgnoreCase(typedName)) continue;
            gameManager.setPlayerHandicap(player.getKey(), change.apply(player.getValue()));
            return player.getKey();
        }

        OfflinePlayer known = Bukkit.getPlayerExact(typedName);
        if (known == null) known = Bukkit.getOfflinePlayerIfCached(typedName);
        if (known == null || known.getName() == null) {
            sender.sendMessage("There's no handicap or player called " + typedName + ". Players have to join the server once first.");
            return null;
        }
        gameManager.setPlayerHandicap(known.getUniqueId(), change.apply(gameManager.getPlayerHandicap(known)));
        return known.getUniqueId();
    }

    private static String nameOf(UUID uuid, String typedName) {
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name == null ? typedName : name;
    }

    /** A whole number from 0 to the most that's allowed, or -1 if it's something else. */
    private static int parse(String value, int most) {
        return value.matches("\\d{1,3}") && Integer.parseInt(value) <= most ? Integer.parseInt(value) : -1;
    }

    private static String nights(int nights) {
        return nights == 0 ? "off" : nights == 1 ? "1 night" : nights + " nights";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.isOp() || args.length == 0) return List.of();
        boolean isBase = args[0].equalsIgnoreCase(BASE);
        boolean isResources = args[0].equalsIgnoreCase(RESOURCES);
        boolean isPlayer = !isBase && !isResources && Arrays.stream(Handicap.values()).noneMatch(handicap -> handicap.key().equalsIgnoreCase(args[0]));
        Stream<String> options = switch (args.length) {
            case 1 -> Stream.of(Arrays.stream(Handicap.values()).map(Handicap::key), Stream.of(BASE, RESOURCES), Bukkit.getOnlinePlayers().stream().map(Player::getName),
                gameManager.getPlayerHandicaps().values().stream().map(PlayerHandicap::name)).flatMap(names -> names).distinct();
            case 2 -> isResources ? Stream.of("25", "50", "75", "100", "off", LIMIT) : isBase ? Stream.of("on", "off", "1", "3", "5", "10") : isPlayer ? Stream.of("respawn", "damage") : Stream.of("1", "2", "3", "4", "5", "off");
            case 3 -> isResources && args[1].equalsIgnoreCase(LIMIT) ? Stream.of("on", "off") : !isPlayer ? Stream.empty() : args[1].equalsIgnoreCase("damage") ? Stream.of("25", "50", "75", "off") : Stream.of("on", "off");
            default -> Stream.empty();
        };
        return options.filter(option -> option.toLowerCase().startsWith(args[args.length - 1].toLowerCase())).toList();
    }
}
