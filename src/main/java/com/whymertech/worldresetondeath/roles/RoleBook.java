package com.whymertech.worldresetondeath.roles;

import java.util.ArrayList;
import java.util.List;

import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;

/** A book that explains everything about one role. */
public class RoleBook {

    /** About how much fits on a page. Going over it would hide the end of the page. */
    private static final int LINES = 13;
    private static final int LINE_LENGTH = 18;

    /** @param inLobby whether they can still pick a role, and go back to the menu from the book */
    public static void open(Player player, Role role, boolean inLobby) {
        player.openBook(Book.book(Component.text(role.name()), Component.text("WhymerCraft"), pages(role, inLobby)));
    }

    /** What it can do, and then what the team needs it for. */
    public static List<Component> pages(Role role, boolean inLobby) {
        List<Component> parts = new ArrayList<>();
        List<Integer> heights = new ArrayList<>();
        addPart(parts, heights, role.name(), NamedTextColor.DARK_BLUE, TextDecoration.BOLD);
        // Lines that start with a space belong to the one before them
        role.pros().forEach(pro -> addPart(parts, heights, pro.startsWith(" ") ? pro.strip() : "+ " + pro, NamedTextColor.DARK_GREEN, null));
        role.cons().forEach(con -> addPart(parts, heights, con.startsWith(" ") ? con.strip() : "- " + con, NamedTextColor.DARK_RED, null));
        List<Component> pages = new ArrayList<>();
        RoleCard card = RoleCard.of(role);
        if (card == null && inLobby) addMenuLink(parts, heights);
        addPages(pages, parts, heights);
        if (card == null) return pages;

        parts.clear();
        heights.clear();
        addPart(parts, heights, "Your job", NamedTextColor.DARK_BLUE, TextDecoration.BOLD);
        addPart(parts, heights, card.job(), NamedTextColor.BLACK, null);
        addPart(parts, heights, "What to do first", NamedTextColor.DARK_BLUE, TextDecoration.BOLD);
        for (int i = 0; i < card.first().size(); i++) addPart(parts, heights, i + 1 + ". " + card.first().get(i), NamedTextColor.BLACK, null);
        if (inLobby) addMenuLink(parts, heights);
        addPages(pages, parts, heights);
        return pages;
    }

    private static void addMenuLink(List<Component> parts, List<Integer> heights) {
        parts.add(Component.text("[All roles]", NamedTextColor.BLUE, TextDecoration.UNDERLINED).clickEvent(ClickEvent.runCommand("/role")));
        heights.add(1);
    }

    private static void addPages(List<Component> pages, List<Component> parts, List<Integer> heights) {
        Component page = Component.empty();
        int used = 0;
        for (int i = 0; i < parts.size(); i++) {
            if (used > 0 && used + heights.get(i) > LINES) {
                pages.add(page);
                page = Component.empty();
                used = 0;
            }
            page = page.append(parts.get(i)).append(Component.newline());
            used += heights.get(i);
        }
        pages.add(page);
    }

    private static void addPart(List<Component> parts, List<Integer> heights, String text, NamedTextColor color, TextDecoration decoration) {
        parts.add(decoration == null ? Component.text(text, color) : Component.text(text, color, decoration));
        int lines = 1;
        int length = 0;
        for (String word : text.split(" ")) {
            if (length > 0 && length + 1 + word.length() > LINE_LENGTH) {
                lines++;
                length = word.length();
            } else {
                length += (length > 0 ? 1 : 0) + word.length();
            }
        }
        heights.add(lines);
    }
}
