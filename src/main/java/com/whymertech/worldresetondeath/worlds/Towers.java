package com.whymertech.worldresetondeath.worlds;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

/** The obsidian towers in The End, which are at the same ten places in every world. */
public final class Towers {

    public static final int COUNT = 10;
    private static final int DISTANCE = 42;
    private static final int LOWEST_TOP = 70;
    private static final int HIGHEST_TOP = 110;

    private Towers() {}

    /** Where the crystal of a tower belongs, or null if the tower isn't there. Players can't remove the bedrock under it. */
    public static Location top(World end, int tower) {
        double angle = 2 * (-Math.PI + Math.PI / COUNT * tower);
        int x = (int) Math.floor(DISTANCE * Math.cos(angle));
        int z = (int) Math.floor(DISTANCE * Math.sin(angle));
        for (int y = HIGHEST_TOP; y >= LOWEST_TOP; y--) {
            if (end.getBlockAt(x, y, z).getType() == Material.BEDROCK) return new Location(end, x + 0.5, y + 1, z + 0.5);
        }
        return null;
    }
}
