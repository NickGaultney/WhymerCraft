package com.whymertech.worldresetondeath.roles;

import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * What the team needs each role for.
 *
 * @param job   in a few words
 * @param first what to do at the start of a run
 */
public record RoleCard(String job, List<String> first) {

    private static final Map<String, RoleCard> CARDS = Map.ofEntries(
        card("Adventurer", "Fill whatever gap the team has",
            "Lead the way on day 1", "Bring back iron for everyone", "Protect whoever is weakest"),
        card("Archer", "Kill from far away, before anything gets close",
            "Stay behind the others", "Take out skeletons and creepers first", "Save Crossbow Shot for big monsters"),
        card("Barbarian", "The front line in long fights",
            "Keep your starting sword, because that's the one that heals you", "Fight while hurt, but not below 3 hearts", "Stay near the Blood Medic"),
        card("BlackSmith", "Get everyone into diamond",
            "Get iron and a smithing table", "One diamond turns a piece of iron gear into diamond, so spread them out", "Repair and combine for everyone at your anvil"),
        card("Blood Medic", "Keep everyone alive, from anywhere",
            "Watch the others' health", "Kill easy monsters to get your own back", "Never take off your armor"),
        card("Builder", "Make home safe",
            "Collect lots of one block", "Wall in the base before night 1", "Save good builds as blueprints"),
        card("Drowned", "Everything in and near water",
            "Look for ruins, wrecks and monuments", "Fight in water or rain", "Keep away from lava"),
        card("Enchanter", "Get everyone enchanted",
            "Put the table down at home and share it", "Enchant the fighters' gear first", "Find more lapis"),
        card("Farmer", "Feed the team, and give buffs before a fight",
            "Plant everything at home", "Learn everyone's favorite food", "Cook for the next fight: beetroot soup for Strength, mushroom stew for the Nether"),
        card("Fisherman", "Bring in rare things without a fight",
            "Collect rotten flesh as bait", "Fish for pearls and blaze rods", "Pull friends out of trouble"),
        card("Glutton", "Heal from far away, with food",
            "Find out everyone's favorite", "Collect those", "Eat one when someone gets low"),
        card("Mad Scientist", "Brew for everyone",
            "Brew Swiftness first, so you can sprint", "Make splash Weakness, which saves lives", "Get Fire Resistance ready for the Nether"),
        card("Miner", "Bring home ores and diamonds",
            "Dig to diamonds while the others prepare", "Bring iron first, then diamonds to the Blacksmith", "Eat ores for buffs before a fight"),
        card("Rogue", "Take out dangerous monsters quietly, and scout",
            "Crouch and go first", "Backstab the worst one", "Get away when it goes wrong, because you have 7 hearts"),
        card("Scout", "Find things: villages, strongholds, fortresses",
            "Explore in a circle around spawn", "Share coordinates", "Carry little, because you have half the space"),
        card("TheHat", "Look from above, and bring things quickly",
            "Get your elytra from the second island", "Get some armor from the others", "Look for structures from the air"),
        card("Trail Blazer", "Big digs, and everything in the Nether",
            "Dig out the base and a way down", "Lead the way in the Nether", "Bring food, because digging makes you hungry"),
        card("Trapper", "Turn monsters into helpers",
            "Get iron and string for more traps", "Catch something strong", "Let it out at the start of a big fight. It turns on you after 60 seconds"),
        card("Undead", "Go where nobody else can",
            "Get a better helmet, because the sun wears out your leather one", "Walk past monsters to loot places", "Fight at night"));

    private static Map.Entry<String, RoleCard> card(String role, String job, String... first) {
        return Map.entry(role, new RoleCard(job, List.of(first)));
    }

    /** Returns null for someone without a role. */
    public static RoleCard of(Role role) {
        return CARDS.get(role.name());
    }

    /** For the chat. */
    public Component describe() {
        Component text = Component.text("Your job: ", NamedTextColor.GOLD, TextDecoration.BOLD)
            .append(Component.text(job, NamedTextColor.YELLOW).decoration(TextDecoration.BOLD, false)).appendNewline()
            .append(Component.text("What to do first:", NamedTextColor.GOLD));
        for (int i = 0; i < first.size(); i++) text = text.appendNewline().append(Component.text("  " + (i + 1) + ". " + first.get(i), NamedTextColor.GRAY).decoration(TextDecoration.BOLD, false));
        return Component.empty().append(text);
    }
}
