package com.whymertech.worldresetondeath.duelists;

import java.util.List;

/** How good a duelist is, and what they want to fight for. */
enum Level {
    ROOKIE("Rookie", 40, 4, List.of(Stake.IRON, Stake.MEAT));

    private final String title;
    private final double health;
    private final double damage;
    private final List<Stake> stakes;

    Level(String title, double health, double damage, List<Stake> stakes) {
        this.title = title;
        this.health = health;
        this.damage = damage;
        this.stakes = stakes;
    }

    String title() {
        return title;
    }

    double health() {
        return health;
    }

    /** Of one hit, up close or from afar. Moves have their own. */
    double damage() {
        return damage;
    }

    /** The player picks one of these. */
    List<Stake> stakes() {
        return stakes;
    }
}
