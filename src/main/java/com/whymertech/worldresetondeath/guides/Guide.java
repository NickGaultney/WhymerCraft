package com.whymertech.worldresetondeath.guides;

import java.util.Arrays;
import java.util.Locale;

import org.bukkit.Color;
import org.bukkit.Material;

/** A character in the lobby that explains one part of the game. */
enum Guide {

    GUIDE("The Guide", "Start here", Color.fromRGB(0xE8B33A), Material.COMPASS, "Hi! I can tell you what this is all about."),
    COACH("The Coach", "Roles", Color.fromRGB(0x3C6EDC), Material.IRON_SWORD, "Everyone is good at something. Let's find out what suits you."),
    UNDERTAKER("The Undertaker", "Death and revival", Color.fromRGB(0x2B2B30), Material.ROTTEN_FLESH, "Sooner or later, everyone has questions for me."),
    CHALLENGER("The Challenger", "Trials and role fights", Color.fromRGB(0xC23030), Material.TRIDENT, "Think you're tough? There's plenty out there to prove it."),
    COLLECTOR("The Collector", "Relics", Color.fromRGB(0x2FB5B0), Material.ECHO_SHARD, "Ah, someone with an eye for rare things!"),
    WATCHMAN("The Watchman", "Nights and monsters", Color.fromRGB(0x6B7480), Material.LANTERN, "Stay in the light, friend. What do you want to know?"),
    SLAYER("The Slayer", "The Ender Dragon and the Wither", Color.fromRGB(0x5B2A86), Material.DRAGON_HEAD, "I've fought things that you wouldn't believe. Ask away!");

    private final String title;
    private final String topic;
    private final Color color;
    private final Material item;
    private final String greeting;

    Guide(String title, String topic, Color color, Material item, String greeting) {
        this.title = title;
        this.topic = topic;
        this.color = color;
        this.item = item;
        this.greeting = greeting;
    }

    String title() {
        return title;
    }

    String topic() {
        return topic;
    }

    /** What they wear. */
    Color color() {
        return color;
    }

    /** What they have in their hand. */
    Material item() {
        return item;
    }

    String greeting() {
        return greeting;
    }

    /** What it's called in commands and in the file. */
    String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Returns null if there's no guide with that name. */
    static Guide find(String key) {
        return Arrays.stream(values()).filter(guide -> guide.key().equalsIgnoreCase(key)).findFirst().orElse(null);
    }
}
