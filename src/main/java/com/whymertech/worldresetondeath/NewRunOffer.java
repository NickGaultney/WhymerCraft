package com.whymertech.worldresetondeath;

import java.util.List;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.listeners.DeathListener;

/** Lets a dead player start over if they're the only one online, because nobody is left to revive them. */
public class NewRunOffer implements CommandExecutor {

    /** Long enough for the home base to revive them first. */
    private static final int SECONDS_UNTIL_OFFER = 5;

    private final GameManager gameManager;
    private final DeathListener deaths;
    private UUID stuckPlayer;
    private int secondsStuck;

    public NewRunOffer(GameManager gameManager, DeathListener deaths) {
        this.gameManager = gameManager;
        this.deaths = deaths;
    }

    public void start(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
    }

    /** The player who is dead with nobody else online, or null if that isn't the case. */
    private Player findStuckPlayer() {
        if (!gameManager.isWorldReady()) return null;
        List<Player> online = List.copyOf(Bukkit.getOnlinePlayers());
        return online.size() == 1 && gameManager.isDead(online.getFirst()) ? online.getFirst() : null;
    }

    private void everySecond() {
        Player player = findStuckPlayer();
        if (player == null || !player.getUniqueId().equals(stuckPlayer)) {
            stuckPlayer = player == null ? null : player.getUniqueId();
            secondsStuck = 0;
            return;
        }

        secondsStuck++;
        if (secondsStuck < SECONDS_UNTIL_OFFER) return;
        player.sendActionBar(Component.text("Nobody is left to revive you. Use /newrun to start over", NamedTextColor.YELLOW));
        if (secondsStuck == SECONDS_UNTIL_OFFER) {
            player.sendMessage(Component.text("You're the only one online, so nobody can revive you. ", NamedTextColor.GOLD)
                .append(Component.text("[Start a new run]", NamedTextColor.GREEN, TextDecoration.BOLD).clickEvent(ClickEvent.runCommand("/newrun")))
                .append(Component.text(" or wait for someone to join.", NamedTextColor.GOLD)));
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command. Use /kys to end the run.");
        } else if (!gameManager.isWorldReady()) {
            player.sendMessage("A new world is already being built.");
        } else if (!gameManager.isDead(player)) {
            player.sendMessage("You can only start over when you're dead.");
        } else if (!player.equals(findStuckPlayer())) {
            player.sendMessage("Someone else is online, so they can still revive you.");
        } else {
            Bukkit.broadcastMessage(player.getName() + " gave up. On to the next run!");
            deaths.gameOver(player.getUniqueId(), player.getName());
        }
        return true;
    }
}
