package com.whymertech.worldresetondeath.worlds;

import java.util.List;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.boss.DragonBattle;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderDragon;

/** Brings the dragon back for every run, with all of its crystals. Killing it gives an egg again, as if it was the first time. */
final class DragonReturn {

    private static final int TOWERS = 10;
    private static final int TOWER_DISTANCE = 42;
    private static final int LOWEST_TOP = 70;
    private static final int HIGHEST_TOP = 110;
    private static final int CHUNKS_AROUND = 3;

    private final WorldKeeper keeper;

    DragonReturn(WorldKeeper keeper) {
        this.keeper = keeper;
    }

    /** Waits until someone is in The End, because the fight doesn't exist until then. */
    void everySecond() {
        World end = keeper.end();
        if (end == null || keeper.info() == null || keeper.info().dragonRun() == keeper.run() || keeper.record(end) == null || end.getPlayers().isEmpty() || !isLoaded(end)) return;
        DragonBattle battle = end.getEnderDragonBattle();
        if (battle == null) return;

        removeEgg(end);
        EnderDragon dragon = battle.getEnderDragon();
        if (dragon != null && dragon.isValid() && !dragon.isDead()) {
            dragon.setHealth(dragon.getAttribute(Attribute.MAX_HEALTH).getValue());
        } else {
            if (!battle.hasBeenPreviouslyKilled()) return; // The server is still about to make the first one
            if (battle.getRespawnPhase() == DragonBattle.RespawnPhase.NONE && !battle.initiateRespawn(List.of())) return;
            // Skips the part that rebuilds the towers, because that destroys everything near them
            battle.setRespawnPhase(DragonBattle.RespawnPhase.END);
            battle.setPreviouslyKilled(false);
        }
        putCrystalsBack(end);
        keeper.info().setDragonRun(keeper.run());
        keeper.saveInfo();
    }

    private static boolean isLoaded(World end) {
        for (int x = -CHUNKS_AROUND; x < CHUNKS_AROUND; x++) {
            for (int z = -CHUNKS_AROUND; z < CHUNKS_AROUND; z++) {
                if (!end.isChunkLoaded(x, z) || !end.getChunkAt(x, z).isEntitiesLoaded()) {
                    end.getChunkAtAsync(x, z);
                    return false;
                }
            }
        }
        return true;
    }

    private static void removeEgg(World end) {
        for (int y = end.getMinHeight(); y < HIGHEST_TOP; y++) {
            Block block = end.getBlockAt(0, y, 0);
            if (block.getType() == Material.DRAGON_EGG) block.setType(Material.AIR, false);
        }
    }

    /** Every tower has bedrock in the middle of its top, which players can't remove. */
    private static void putCrystalsBack(World end) {
        for (int i = 0; i < TOWERS; i++) {
            double angle = 2 * (-Math.PI + Math.PI / TOWERS * i);
            int x = (int) Math.floor(TOWER_DISTANCE * Math.cos(angle));
            int z = (int) Math.floor(TOWER_DISTANCE * Math.sin(angle));
            for (int y = HIGHEST_TOP; y >= LOWEST_TOP; y--) {
                if (end.getBlockAt(x, y, z).getType() != Material.BEDROCK) continue;
                Location top = new Location(end, x + 0.5, y + 1, z + 0.5);
                if (end.getNearbyEntitiesByType(EnderCrystal.class, top, 2).isEmpty()) {
                    end.spawn(top, EnderCrystal.class, crystal -> crystal.setShowingBottom(true));
                }
                break;
            }
        }
    }
}
