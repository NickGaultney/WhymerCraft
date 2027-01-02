package com.whymertech.worldresetondeath.challenges;

import java.io.File;
import java.io.IOException;
import java.util.Random;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.structure.Structure;
import org.bukkit.util.BlockVector;

/** Remembers what a part of the world was like, and puts it back later. */
public final class Land {

    private Land() {}

    public static void save(File file, Location corner, BlockVector size) throws IOException {
        Structure land = Bukkit.getStructureManager().createStructure();
        land.fill(corner, size, false);
        Bukkit.getStructureManager().saveStructure(file, land);
    }

    public static void putBack(File file, Location corner) throws IOException {
        Bukkit.getStructureManager().loadStructure(file).place(corner, false, StructureRotation.NONE, Mirror.NONE, 0, 1, new Random());
    }
}
