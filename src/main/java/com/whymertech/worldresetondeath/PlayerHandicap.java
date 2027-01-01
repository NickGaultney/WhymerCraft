package com.whymertech.worldresetondeath;

import java.util.ArrayList;
import java.util.List;

/**
 * What makes every run easier for one player.
 *
 * @param damageReduction how much less damage they take, in percent
 */
public record PlayerHandicap(String name, boolean respawns, int damageReduction) {

    public PlayerHandicap withRespawns(boolean respawns) {
        return new PlayerHandicap(name, respawns, damageReduction);
    }

    public PlayerHandicap withDamageReduction(int damageReduction) {
        return new PlayerHandicap(name, respawns, damageReduction);
    }

    public boolean isNone() {
        return !respawns && damageReduction == 0;
    }

    public String describe() {
        List<String> parts = new ArrayList<>();
        if (respawns) parts.add("always respawns");
        if (damageReduction > 0) parts.add("takes " + damageReduction + "% less damage");
        return parts.isEmpty() ? "no handicap" : String.join(", ", parts);
    }
}
