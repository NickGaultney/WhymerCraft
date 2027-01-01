package com.whymertech.worldresetondeath.tabCompleters;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import com.whymertech.worldresetondeath.GameManager;

public class RoleTabCompleter implements TabCompleter {

    private final List<String> roles = Stream.concat(Stream.of("Random", "RandomNoRepeats"), GameManager.ROLE_NAMES.stream()).toList();

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) { // If we're completing the first argument
            return getSuggestions(args[0], roles);
        }
        return Collections.emptyList();
    }

    private List<String> getSuggestions(String prefix, List<String> options) {
        List<String> suggestions = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase().startsWith(prefix.toLowerCase())) {
                suggestions.add(option);
            }
        }
        return suggestions;
    }
}
