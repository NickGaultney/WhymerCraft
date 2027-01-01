package com.whymertech.worldresetondeath.commands;

import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.GameManager.GameRecord;

/** Shows the games played so far and their seeds. */
public class GamesCommand implements CommandExecutor {

    private static final int GAMES_PER_PAGE = 8;

    private final GameManager gameManager;

    public GamesCommand(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        List<GameRecord> history = gameManager.getGameHistory();
        if (history.isEmpty()) {
            sender.sendMessage("No games have been played yet.");
            return true;
        }

        int pages = (history.size() + GAMES_PER_PAGE - 1) / GAMES_PER_PAGE;
        int page = 1;
        if (args.length > 0) {
            try {
                page = Math.clamp(Integer.parseInt(args[0]), 1, pages);
            } catch (NumberFormatException e) {
                return false; // Shows the usage message
            }
        }

        sender.sendMessage(Component.text("Games played (page " + page + " of " + pages + ")", NamedTextColor.YELLOW));
        int first = (page - 1) * GAMES_PER_PAGE;
        for (GameRecord game : history.subList(first, Math.min(first + GAMES_PER_PAGE, history.size()))) {
            sender.sendMessage(describe(game, sender.isOp()));
        }
        return true;
    }

    private Component describe(GameRecord game, boolean isOp) {
        boolean current = game.number() == gameManager.getGameNumber();

        Component seed;
        if (game.seed() == null) {
            seed = Component.text("not recorded", NamedTextColor.GRAY);
        } else if (current && !isOp) {
            seed = Component.text("hidden until the run ends", NamedTextColor.GRAY);
        } else {
            seed = Component.text(game.seed(), NamedTextColor.GREEN).clickEvent(ClickEvent.copyToClipboard(game.seed()));
            if (game.worldType() != null && !game.worldType().equals("NORMAL")) {
                seed = seed.append(Component.text(" (" + game.worldType().toLowerCase() + ")"));
            }
        }

        String details = current ? "in progress" : game.result() == null ? "result not recorded" : game.result();
        if (game.objective() != null) details += ", objective " + game.objective().replace("minecraft:", "");
        if (game.started() != null) details += ", started " + game.started();
        if (!game.players().isEmpty()) details += ", played by " + String.join(", ", game.players());

        return Component.text("#" + game.number() + " ", NamedTextColor.YELLOW)
            .append(Component.text("Seed: ", NamedTextColor.WHITE))
            .append(seed)
            .append(Component.text(" - " + details, NamedTextColor.GRAY));
    }
}
