package com.whymertech.worldresetondeath.challenges;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Remembers where players have built in the overworld, so that no arena ever ends up on top of it. */
public class BuiltChunks implements Listener {

    /** A few torches or a pillar of dirt isn't a base. */
    private static final int ENOUGH_TO_MATTER = 16;
    private static final int SAVE_SECONDS = 60;

    private final Plugin plugin;
    private final GameManager gameManager;
    private final File file;
    private final Map<Long, Integer> blocks = new HashMap<>();
    private int gameNumber;
    private boolean changed = false;

    public BuiltChunks(Plugin plugin, GameManager gameManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.file = new File(plugin.getDataFolder(), "built_chunks.yml");
        this.gameNumber = gameManager.getGameNumber();

        YamlConfiguration saved = YamlConfiguration.loadConfiguration(file);
        var chunks = saved.getConfigurationSection("chunks");
        if (saved.getInt("game") == gameNumber && chunks != null) {
            chunks.getKeys(false).forEach(key -> blocks.put(Long.parseLong(key), chunks.getInt(key)));
        }
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::save, SAVE_SECONDS * 20, SAVE_SECONDS * 20);
    }

    public void save() {
        if (!changed) return;
        YamlConfiguration saved = new YamlConfiguration();
        saved.set("game", gameNumber);
        blocks.forEach((chunk, count) -> saved.set("chunks." + chunk, count));
        try {
            saved.save(file);
            changed = false;
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save built_chunks.yml: " + e.getMessage());
        }
    }

    private void forgetOldRun() {
        if (gameNumber == gameManager.getGameNumber()) return;
        gameNumber = gameManager.getGameNumber();
        blocks.clear();
        changed = true;
    }

    /** Runs last, so that it doesn't count blocks in an arena or ones that couldn't be placed. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Block block = event.getBlock();
        if (!block.getWorld().getName().equals(GameManager.WORLD_NAME) || !gameManager.playerHasJoined(event.getPlayer())) return;
        forgetOldRun();
        blocks.merge(block.getChunk().getChunkKey(), isPartOfAHome(block) ? ENOUGH_TO_MATTER : 1, Integer::sum);
        changed = true;
    }

    private static boolean isPartOfAHome(Block block) {
        Material type = block.getType();
        return Tag.BEDS.isTagged(type) || Tag.DOORS.isTagged(type) || type == Material.CRAFTING_TABLE || block.getState(false) instanceof TileState;
    }

    public boolean isBuiltUp(int chunkX, int chunkZ) {
        forgetOldRun();
        return blocks.getOrDefault(org.bukkit.Chunk.getChunkKey(chunkX, chunkZ), 0) >= ENOUGH_TO_MATTER;
    }
}
