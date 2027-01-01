package com.whymertech.worldresetondeath.challenges;

/** What a player has to do before they can fight for a role. Progress carries over from one run to the next. */
public enum Feat {

    ROGUE("Rogue", 10, "Kill 10 monsters while sneaking"),
    DROWNED("Drowned", 10, "Kill 10 monsters while you're in water"),
    BLACKSMITH("Blacksmith", 10, "Craft 10 iron or diamond tools, weapons or pieces of armor"),
    ENCHANTER("Enchanter", 5, "Enchant 5 items at an enchanting table"),
    THE_HAT("The Hat", 1, "Climb to the top of the world, at height 319"),
    UNDEAD("Undead", 50, "Kill 50 undead monsters"),
    BARBARIAN("Barbarian", 5, "Kill 5 monsters while you have 2 hearts or less"),
    MAD_SCIENTIST("Mad Scientist", 5, "Brew 5 different potions"),
    BLOOD_MEDIC("Blood Medic", 3, "Go from 1 heart or less back to full health, 3 times"),
    SCOUT("Scout", 5000, "Travel 5,000 blocks"),
    TRAIL_BLAZER("Trail Blazer", 10, "Visit 10 different biomes"),
    TRAPPER("Trapper", 5, "Trap 5 mobs in a boat or minecart"),
    GLUTTON("Glutton", 10, "Eat 10 different foods"),
    BUILDER("Builder", 1000, "Place 1,000 blocks");

    private final String role;
    private final int goal;
    private final String description;

    Feat(String role, int goal, String description) {
        this.role = role;
        this.goal = goal;
        this.description = description;
    }

    public String role() {
        return role;
    }

    public int goal() {
        return goal;
    }

    public String description() {
        return description;
    }

    /** Ignores capitals and spaces, because roles are spelled in a few different ways. Null for roles everyone has. */
    public static Feat forRole(String role) {
        for (Feat feat : values()) {
            if (simplify(feat.role).equals(simplify(role))) return feat;
        }
        return null;
    }

    private static String simplify(String role) {
        return role.toLowerCase().replace(" ", "");
    }
}
