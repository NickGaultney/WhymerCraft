package com.whymertech.worldresetondeath.trials;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Lore;
import com.whymertech.worldresetondeath.MenuIcon;
import com.whymertech.worldresetondeath.Stages;

/** Where players look at the trials they can choose from, and vote for one. */
final class TrialBoard implements Listener, TabExecutor {

    private static final int SECONDS_TO_VOTE = 60;
    private static final int ROW = 9;
    private static final int GIVE_UP_SLOT = 15;

    /** @param choices empty if one is already chosen */
    private record Menu(List<Trial> choices, boolean sureToGiveUp) implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null; // Only used to recognise the menu
        }
    }

    private final GameManager gameManager;
    private final Trials trials;
    private final TrialRecord record;
    private final Map<UUID, Trial> votes = new HashMap<>();
    private int secondsLeft;

    TrialBoard(GameManager gameManager, Trials trials, TrialRecord record) {
        this.gameManager = gameManager;
        this.trials = trials;
        this.record = record;
    }

    void clearVotes() {
        votes.clear();
    }

    /** Nothing happens until someone votes. After that, the others have a minute. */
    void everySecond() {
        if (votes.isEmpty()) return;
        if (--secondsLeft <= 0 || everyoneVoted()) countVotes(); // Someone who still had to vote may have logged off
        else if (secondsLeft == 10) Bukkit.broadcast(Component.text("10 seconds left to vote for a trial with /trials", NamedTextColor.GOLD));
    }

    private List<Player> voters() {
        return Bukkit.getOnlinePlayers().stream().filter(gameManager::playerHasJoined).map(Player.class::cast).toList();
    }

    private boolean everyoneVoted() {
        List<Player> voters = voters();
        return !voters.isEmpty() && voters.stream().allMatch(player -> votes.containsKey(player.getUniqueId()));
    }

    private void vote(Player player, Trial trial) {
        if (votes.isEmpty()) secondsLeft = SECONDS_TO_VOTE;
        votes.put(player.getUniqueId(), trial);
        player.closeInventory();
        Bukkit.broadcast(Component.text(player.getName() + " voted for " + trial.title() + " ", NamedTextColor.GOLD)
            .append(Component.text("(" + votes.size() + " of " + voters().size() + " votes)", NamedTextColor.GRAY)));
        if (everyoneVoted()) countVotes();
        else if (votes.size() == 1) Bukkit.broadcast(Component.text("You have a minute to vote too, with /trials.", NamedTextColor.GRAY));
    }

    private void countVotes() {
        List<Trial> choices = record.choices();
        Trial winner = Stages.winner(choices, votes.values());
        boolean tie = choices.stream().anyMatch(other -> other != winner && Collections.frequency(votes.values(), other) == Collections.frequency(votes.values(), winner));
        votes.clear();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) online.closeInventory();
            online.playSound(online.getLocation(), Sound.BLOCK_TRIAL_SPAWNER_OMINOUS_ACTIVATE, 0.7f, 1);
        }
        Bukkit.broadcast(Component.text((tie ? "It's a tie, so it was drawn at random: " : "The vote is in: ") + winner.title() + ".", NamedTextColor.GOLD));
        trials.choose(winner);
    }

    // ---------------------------------------------------------------- The menu

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0) return args[0].equalsIgnoreCase("difficulty") && changeDifficulty(sender, args);
        if (sender instanceof Player player) open(player);
        else sender.sendMessage("Only players can use this command.");
        return true;
    }

    private boolean changeDifficulty(CommandSender sender, String[] args) {
        if (args.length == 1) {
            sender.sendMessage("Trials are set to " + gameManager.getTrialDifficulty().title() + ".");
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }
        for (TrialDifficulty difficulty : TrialDifficulty.values()) {
            if (!difficulty.title().equalsIgnoreCase(args[1])) continue;
            if (trials.isRunning()) {
                sender.sendMessage("You can't change that while a trial is going on.");
                return true;
            }
            gameManager.setTrialDifficulty(difficulty);
            Bukkit.broadcast(Component.text("Trials are " + difficulty.title() + " now.", NamedTextColor.GOLD));
            return true;
        }
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> options = args.length == 1 ? List.of("difficulty")
            : args.length == 2 && args[0].equalsIgnoreCase("difficulty") ? Arrays.stream(TrialDifficulty.values()).map(TrialDifficulty::title).toList() : List.of();
        return options.stream().filter(option -> option.startsWith(args[args.length - 1].toLowerCase())).toList();
    }

    void open(Player player) {
        if (!gameManager.isWorldReady() || !record.isAvailable() || !gameManager.playerHasJoined(player)) {
            player.sendMessage("You have to be in the run for that.");
            return;
        }
        if (trials.chosen() != null) {
            trials.giveCompass(player);
            openChosen(player, false);
            return;
        }
        List<Trial> choices = record.choices();
        if (choices.isEmpty()) {
            player.sendMessage(Component.text(trials.left().isEmpty() ? "You've won every trial in this world!" : gameManager.nightsPassed() < record.nextDay()
                ? "You can choose another trial in the morning." : "There's nothing to choose from yet.", NamedTextColor.YELLOW));
            return;
        }
        Inventory menu = Bukkit.createInventory(new Menu(choices, false), 3 * ROW, Component.text("Choose a trial", NamedTextColor.DARK_PURPLE));
        for (int i = 0; i < choices.size(); i++) {
            List<String> lore = describe(choices.get(i));
            lore.addAll(Lore.wrap(ChatColor.YELLOW, "", "Click to vote for it"));
            menu.setItem(slotOf(i, choices.size()), MenuIcon.create(choices.get(i).prize().material(), ChatColor.GOLD + choices.get(i).title(), lore));
        }
        player.openInventory(menu);
    }

    private static int slotOf(int choice, int count) {
        return ROW + 5 - count + 2 * choice; // Every other slot, around the middle
    }

    private static List<String> describe(Trial trial) {
        List<String> lore = new ArrayList<>(Lore.wrap(ChatColor.DARK_GRAY, "", trial.place().title()));
        lore.addAll(Lore.wrap(ChatColor.GRAY, "", trial.goal()));
        lore.addAll(Lore.wrap(ChatColor.YELLOW, "", "Bring: " + trial.bring()));
        lore.addAll(Lore.wrap(ChatColor.AQUA, "", "Prize: " + trial.prize().title()));
        lore.addAll(Lore.wrap(ChatColor.DARK_AQUA, "", trial.prize().description()));
        return lore;
    }

    private void openChosen(Player player, boolean sure) {
        Trial trial = trials.chosen();
        Inventory menu = Bukkit.createInventory(new Menu(List.of(), sure), 3 * ROW, Component.text("Your trial", NamedTextColor.DARK_PURPLE));
        menu.setItem(ROW + 2, MenuIcon.create(trial.prize().material(), ChatColor.GOLD + trial.title(), describe(trial)));
        menu.setItem(GIVE_UP_SLOT, MenuIcon.create(sure ? Material.RED_DYE : Material.BARRIER, ChatColor.RED + (sure ? "Click again to give up" : "Give up"),
            Lore.wrap(ChatColor.GRAY, "", "It goes away for everyone, and you can choose another one in the morning.")));
        player.openInventory(menu);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Menu(List<Trial> choices, boolean sure))) return;
        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        if (!gameManager.playerHasJoined(player) || !gameManager.isWorldReady()) return;

        if (choices.isEmpty()) {
            if (event.getRawSlot() != GIVE_UP_SLOT || trials.chosen() == null) return;
            if (trials.isRunning()) player.sendMessage(Component.text("It's going on right now.", NamedTextColor.RED));
            else if (sure) {
                player.closeInventory();
                trials.giveUp(player);
            } else openChosen(player, true);
            return;
        }
        for (int i = 0; i < choices.size(); i++) {
            // Someone may have opened it before the last vote was over
            if (event.getRawSlot() == slotOf(i, choices.size()) && choices.equals(record.choices())) vote(player, choices.get(i));
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu) event.setCancelled(true);
    }
}
