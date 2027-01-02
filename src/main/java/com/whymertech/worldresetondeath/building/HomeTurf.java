package com.whymertech.worldresetondeath.building;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Everyone is safer near what a Builder has built. The blocks are remembered in their chunk, so they go when the world goes. */
public class HomeTurf implements Listener {

    private static final NamespacedKey WAND_BLOCKS = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "wand_blocks");
    private static final int RANGE = 8;
    private static final int BLOCKS_NEEDED = 30;
    private static final double DAMAGE = 0.8;
    private static final int LOWEST = 2048; // Makes every height positive

    private final GameManager gameManager;

    public HomeTurf(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    static void remember(List<Block> blocks) {
        Map<Chunk, IntStream.Builder> perChunk = new HashMap<>();
        for (Block block : blocks) {
            perChunk.computeIfAbsent(block.getChunk(), chunk -> IntStream.builder()).add(block.getX() & 15 | (block.getZ() & 15) << 4 | block.getY() + LOWEST << 8);
        }
        perChunk.forEach((chunk, added) -> {
            int[] before = chunk.getPersistentDataContainer().getOrDefault(WAND_BLOCKS, PersistentDataType.INTEGER_ARRAY, new int[0]);
            chunk.getPersistentDataContainer().set(WAND_BLOCKS, PersistentDataType.INTEGER_ARRAY, IntStream.concat(IntStream.of(before), added.build()).distinct().toArray());
        });
    }

    static boolean isAt(Location location) {
        World world = location.getWorld();
        int found = 0;
        for (int x = location.getBlockX() - RANGE >> 4; x <= location.getBlockX() + RANGE >> 4; x++) {
            for (int z = location.getBlockZ() - RANGE >> 4; z <= location.getBlockZ() + RANGE >> 4; z++) {
                if (!world.isChunkLoaded(x, z)) continue;
                int[] blocks = world.getChunkAt(x, z).getPersistentDataContainer().get(WAND_BLOCKS, PersistentDataType.INTEGER_ARRAY);
                if (blocks == null) continue;
                for (int packed : blocks) {
                    Block block = world.getBlockAt((x << 4) + (packed & 15), (packed >> 8) - LOWEST, (z << 4) + (packed >> 4 & 15));
                    if (block.getLocation().add(0.5, 0.5, 0.5).distanceSquared(location) > RANGE * RANGE || block.isEmpty()) continue;
                    if (++found == BLOCKS_NEEDED) return true;
                }
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !gameManager.canUseAbilities(player) || gameManager.isFighting(player)) return;
        switch (event.getCause()) {
            case VOID, KILL, SUICIDE, STARVATION, WORLD_BORDER -> {}
            default -> {
                if (isAt(player.getLocation())) event.setDamage(event.getDamage() * DAMAGE);
            }
        }
    }
}
