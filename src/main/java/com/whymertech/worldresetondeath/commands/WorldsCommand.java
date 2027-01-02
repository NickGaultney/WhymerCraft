package com.whymertech.worldresetondeath.commands;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.stream.Stream;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.SeedManager;
import com.whymertech.worldresetondeath.SeedManager.SeedChoice;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;
import com.whymertech.worldresetondeath.worlds.WorldStore;

/** Lists every world that has been played in. Operators can choose the next one, start one over, and make and use backups. */
public class WorldsCommand implements TabExecutor {

    private static final String CONFIRM = "confirm";
    private static final List<String> ACTIONS = List.of("play", "reset", "backup", "backups", "restore", "deletebackup");

    private final Plugin plugin;
    private final GameManager gameManager;
    private final WorldKeeper worlds;

    public WorldsCommand(Plugin plugin, GameManager gameManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.worlds = gameManager.getWorlds();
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
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("backups")) {
            listBackups(sender);
            return true;
        }
        if (args.length < 2 || !ACTIONS.contains(action)) return false; // Shows the usage message
        if (gameManager.isResetting()) {
            sender.sendMessage("The worlds are being switched right now. Try again in a moment.");
            return true;
        }

        boolean confirmed = args[args.length - 1].equalsIgnoreCase(CONFIRM);
        String name = String.join(" ", List.of(args).subList(1, confirmed ? args.length - 1 : args.length));
        if (action.equals("restore") || action.equals("deletebackup")) {
            String backup = worlds.backups().stream().filter(name::equalsIgnoreCase).findFirst().orElse(null);
            if (backup == null) sender.sendMessage("There's no backup called " + name + ". See /worlds backups.");
            else if (action.equals("restore")) restore(sender, backup, confirmed);
            else deleteBackup(sender, backup, confirmed);
            return true;
        }

        SeedChoice choice = findWorld(name);
        if (choice == null) {
            sender.sendMessage("There's no world called " + name + ". See /worlds, or use /nextseed for a new one.");
            return true;
        }
        switch (action) {
            case "play" -> {
                gameManager.getSeedManager().selectNextSeed(choice);
                sender.sendMessage("The next run will be in " + nameOf(choice) + ".");
            }
            case "reset" -> reset(sender, choice, confirmed);
            default -> backUp(sender, choice);
        }
        return true;
    }

    // ---------------------------------------------------------------- Lists

    /** By id. The one that's being played in comes first. */
    private Map<String, SeedChoice> allWorlds() {
        Map<String, SeedChoice> all = new LinkedHashMap<>();
        if (worlds.info() != null) all.put(worlds.idOf(worlds.info().choice()), worlds.info().choice());
        for (WorldStore.Saved saved : worlds.savedWorlds()) all.putIfAbsent(saved.id(), saved.info().choice());
        return all;
    }

    private SeedChoice findWorld(String name) {
        Map<String, SeedChoice> all = allWorlds();
        SeedChoice byId = all.get(name.toLowerCase(Locale.ROOT));
        return byId != null ? byId : all.values().stream().filter(choice -> nameOf(choice).equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    /** What the seed is called in the pool, or else the seed. */
    private String nameOf(SeedChoice choice) {
        String name = gameManager.getSeedManager().getName(choice);
        return name == null ? worlds.idOf(choice) : name;
    }

    private int countRelics(SeedChoice choice) {
        if (isCurrent(choice)) return worlds.info().countRelics();
        return worlds.savedWorlds().stream().filter(saved -> saved.info().choice().equals(choice)).mapToInt(saved -> saved.info().countRelics()).findFirst().orElse(0);
    }

    private static String describeRelics(int relics) {
        return relics == 1 ? "1 relic" : relics + " relics";
    }

    private boolean isCurrent(SeedChoice choice) {
        return worlds.info() != null && worlds.info().choice().equals(choice);
    }

    private void list(CommandSender sender) {
        Map<String, SeedChoice> all = allWorlds();
        if (all.isEmpty()) {
            sender.sendMessage("No worlds yet.");
            return;
        }
        sender.sendMessage(Component.text("Worlds (" + all.size() + "):", NamedTextColor.GOLD));
        List<GameManager.GameRecord> history = gameManager.getGameHistory();
        all.forEach((id, choice) -> {
            List<GameManager.GameRecord> runs = history.stream().filter(run -> Long.toString(choice.seed()).equals(run.seed())
                && SeedManager.worldTypeFromName(run.worldType() == null ? "" : run.worldType()) == choice.worldType()).toList();
            String details = (nameOf(choice).equals(id) ? "" : " (" + id + ")") + ": " + runs.size() + (runs.size() == 1 ? " run" : " runs") + ", " + describeRelics(countRelics(choice))
                + (isCurrent(choice) ? ", being played now" : runs.isEmpty() || runs.getFirst().started() == null ? "" : ", last played " + runs.getFirst().started());
            Component line = Component.text("- ").append(Component.text(nameOf(choice), isCurrent(choice) ? NamedTextColor.GREEN : NamedTextColor.WHITE)).append(Component.text(details, NamedTextColor.GRAY));
            if (sender.isOp()) line = line.append(button("Play next", "play " + id, NamedTextColor.GREEN)).append(button("Back up", "backup " + id, NamedTextColor.AQUA)).append(button("Reset", "reset " + id, NamedTextColor.RED));
            sender.sendMessage(line);
        });
        if (sender.isOp()) sender.sendMessage(Component.text(gameManager.getSeedManager().describeNextSeed(), NamedTextColor.YELLOW).append(button("Backups", "backups", NamedTextColor.AQUA)));
    }

    private void listBackups(CommandSender sender) {
        List<String> backups = worlds.backups();
        sender.sendMessage(Component.text(backups.isEmpty() ? "No backups yet. Resetting a world makes one." : "Backups (" + backups.size() + "):", NamedTextColor.GOLD));
        for (String backup : backups) {
            String size = String.format(Locale.ROOT, " %.1f MB", worlds.backupSize(backup) / 1024.0 / 1024.0);
            sender.sendMessage(Component.text("- " + backup).append(Component.text(size, NamedTextColor.GRAY))
                .append(button("Restore", "restore " + backup, NamedTextColor.GREEN)).append(button("Delete", "deletebackup " + backup, NamedTextColor.RED)));
        }
    }

    private static Component button(String text, String arguments, NamedTextColor color) {
        return Component.text(" [" + text + "]", color).clickEvent(ClickEvent.runCommand("/worlds " + arguments)).hoverEvent(HoverEvent.showText(Component.text("/worlds " + arguments)));
    }

    private static void askToConfirm(CommandSender sender, String warning, String arguments) {
        sender.sendMessage(Component.text(warning, NamedTextColor.RED).append(button("Yes, do it", arguments + " " + CONFIRM, NamedTextColor.YELLOW)));
        sender.sendMessage(Component.text("Or type /worlds " + arguments + " " + CONFIRM, NamedTextColor.GRAY));
    }

    // ---------------------------------------------------------------- Actions

    private void reset(CommandSender sender, SeedChoice choice, boolean confirmed) {
        boolean current = isCurrent(choice);
        if (!confirmed) {
            int relics = countRelics(choice);
            askToConfirm(sender, "This removes everything that was built in " + nameOf(choice) + (relics == 0 ? "" : ", and the " + describeRelics(relics) + " you won there") + ", and makes a backup of it first."
                + (current ? " It's being played now, so the run ends, and the next one starts in a fresh copy." : ""), "reset " + worlds.idOf(choice));
            return;
        }
        try {
            worlds.startOver(worlds.idOf(choice), made -> tellBackups(sender, made));
        } catch (IOException e) {
            fail(sender, "Couldn't reset that world", e);
            return;
        }
        if (current) {
            gameManager.getSeedManager().selectNextSeed(choice);
            Bukkit.broadcastMessage(sender.getName() + " is resetting the world, so the run is over.");
            gameManager.resetGame("Abandoned");
        } else {
            sender.sendMessage(nameOf(choice) + " starts fresh the next time it's played.");
        }
    }

    private void backUp(CommandSender sender, SeedChoice choice) {
        sender.sendMessage("Making a backup of " + nameOf(choice) + "...");
        try {
            worlds.backUp(worlds.idOf(choice), made -> tellBackups(sender, made));
        } catch (IOException e) {
            fail(sender, "Couldn't make a backup", e);
        }
    }

    private void restore(CommandSender sender, String backup, boolean confirmed) {
        if (!confirmed) {
            askToConfirm(sender, "This replaces that world with how it was in " + backup + ". How it is now becomes a backup too.", "restore " + backup);
            return;
        }
        sender.sendMessage("Unpacking " + backup + "...");
        worlds.restore(backup, problem -> sender.sendMessage(problem != null ? "That didn't work: " + problem
            : "Done. The world is how it was in " + backup + " the next time a run starts in it."));
    }

    private void deleteBackup(CommandSender sender, String backup, boolean confirmed) {
        if (!confirmed) {
            askToConfirm(sender, "This deletes the backup " + backup + " for good.", "deletebackup " + backup);
            return;
        }
        try {
            worlds.deleteBackup(backup);
            sender.sendMessage("Deleted " + backup + ".");
        } catch (IOException e) {
            fail(sender, "Couldn't delete it", e);
        }
    }

    private static void tellBackups(CommandSender sender, List<String> made) {
        sender.sendMessage(made.isEmpty() ? "Something went wrong making the backup. The server's log says more." : "Backup ready: " + String.join(", ", made));
    }

    private void fail(CommandSender sender, String what, IOException e) {
        plugin.getLogger().log(Level.SEVERE, what, e);
        sender.sendMessage(what + ": " + e.getMessage());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.isOp()) return List.of();
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        Stream<String> options = Stream.empty();
        if (args.length == 1) options = ACTIONS.stream();
        else if (args.length == 2) {
            options = switch (args[0].toLowerCase(Locale.ROOT)) {
                case "play", "reset", "backup" -> new ArrayList<>(allWorlds().keySet()).stream();
                case "restore", "deletebackup" -> worlds.backups().stream();
                default -> Stream.empty();
            };
        }
        return options.filter(option -> option.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
