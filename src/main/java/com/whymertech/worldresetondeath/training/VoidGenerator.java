package com.whymertech.worldresetondeath.training;

import java.util.List;
import java.util.Random;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

/** Makes a world with nothing in it. */
final class VoidGenerator extends ChunkGenerator {

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo world) {
        return new BiomeProvider() {
            @Override
            public Biome getBiome(WorldInfo world, int x, int y, int z) {
                return Biome.PLAINS; // Where it can rain
            }

            @Override
            public List<Biome> getBiomes(WorldInfo world) {
                return List.of(Biome.PLAINS);
            }
        };
    }

    @Override
    public Location getFixedSpawnLocation(World world, Random random) {
        return new Location(world, 0.5, TrainingRoom.HEIGHT + 1, 0.5); // Looking for a safe place would take forever
    }
}
