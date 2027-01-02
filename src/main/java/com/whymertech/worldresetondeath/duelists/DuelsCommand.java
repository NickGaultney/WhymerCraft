package com.whymertech.worldresetondeath.duelists;

import java.util.Arrays;
import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;

/** Shows which duelists are here. Operators can also call one. */
final class DuelsCommand implements TabExecutor {

    private final GameManager gameManager;
    private final Duels duels;

    DuelsCommand(GameManager gameManager, Duels duels) {
        this.gameManager = gameManager;
        this.duels = duels;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            list(sender);
            return true;
        }
        if (!args[0].equalsIgnoreCase("spawn") || args.length < 3) return false; // Shows the usage message
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }
        // Names have spaces, and both ways to write them work
        Duelist duelist = find(Duelist.values(), String.join("_", Arrays.copyOfRange(args, 1, args.length - 1)));
        Level level = find(Level.values(), args[args.length - 1]);
        if (duelist == null || level == null) return false;
        String problem = duels.spawn(player, duelist, level);
        if (problem != null) player.sendMessage(Component.text(problem, NamedTextColor.RED));
        return true;
    }

    private static <E extends Enum<E>> E find(E[] values, String name) {
        return Arrays.stream(values).filter(value -> value.name().equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    private void list(CommandSender sender) {
        if (!gameManager.isWorldReady() || duels.camps().isEmpty()) {
            sender.sendMessage(Component.text("There are no duelists around right now.", NamedTextColor.YELLOW));
            return;
        }
        boolean isThere = sender instanceof Player player && player.getWorld().getName().equals(GameManager.WORLD_NAME);
        Location from = isThere ? ((Player) sender).getLocation() : gameManager.getGameSpawnLocation();
        for (Camp camp : duels.camps()) {
            sender.sendMessage(Component.text(camp.duelist.title() + ", " + camp.level.title(), NamedTextColor.GOLD)
                .append(Component.text(", " + Duels.describeWay(from, camp) + (isThere ? "" : " from spawn"), NamedTextColor.GRAY)));
            sender.sendMessage(Component.text("  The prize: " + camp.duelist.describePrize() + (camp.pot().isEmpty() ? "" : ", and the pot: " + Camp.describe(camp.pot())), NamedTextColor.AQUA));
            if (sender instanceof Player player && camp.hasTried(player)) sender.sendMessage(Component.text("  You've had your try", NamedTextColor.GRAY));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.isOp()) return List.of();
        List<String> options = switch (args.length) {
            case 1 -> List.of("spawn");
            case 2 -> names(Duelist.values());
            case 3 -> names(Level.values());
            default -> List.of();
        };
        return options.stream().filter(option -> option.startsWith(args[args.length - 1].toLowerCase())).toList();
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(value -> value.name().toLowerCase()).toList();
    }
}
