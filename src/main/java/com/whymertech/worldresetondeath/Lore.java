package com.whymertech.worldresetondeath;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.ChatColor;

/** Text for when a player points at an item. The game doesn't wrap long lines there. */
public class Lore {

    /** With a large GUI scale, the game breaks up lines that are longer than about this. */
    private static final int WIDTH = 30;

    /** Splits a text over several lines. The bullet goes in front of the first one. */
    public static List<String> wrap(ChatColor color, String bullet, String text) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder(bullet);
        for (String word : text.strip().split(" ")) {
            if (line.length() + word.length() > WIDTH) {
                lines.add(color + line.toString());
                line = new StringBuilder(" ".repeat(bullet.length()));
            }
            line.append(word).append(' ');
        }
        lines.add(color + line.toString());
        return lines;
    }
}
