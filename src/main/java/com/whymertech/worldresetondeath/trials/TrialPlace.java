package com.whymertech.worldresetondeath.trials;

import java.util.List;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.BlockVector;

import com.whymertech.worldresetondeath.challenges.Ground;

/** Where a trial takes place. It can be built again from what's saved about it. */
interface TrialPlace extends Ground {

    /** A part of the world that has to be put back afterwards. */
    record Piece(Location corner, BlockVector size) {}

    List<Piece> land();

    /** @param first whether to also clear away what's there, which is only right the first time */
    void build(boolean first);

    /** Takes away what isn't part of any {@link Piece}. */
    default void clear() {}

    /** What the compass points to. */
    Block entrance();

    /** Starts the trial when someone clicks it. */
    boolean isAltar(Block block);

    /** Keeps everyone in, or lets them out again. */
    default void close() {}

    default void open() {}

    void save(ConfigurationSection section);
}
