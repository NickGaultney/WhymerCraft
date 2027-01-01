package com.whymertech.worldresetondeath;

import java.util.List;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/** Makes more and faster mobs spawn the longer a run lasts. This is on top of what player deaths do. */
public class DifficultyScaler implements Listener {

    private static final int NIGHTS_PER_LEVEL = 2;
    private static final int MAX_LEVEL = 8;
    private static final double SPAWNS_PER_LEVEL = 0.25;
    private static final double SPEED_PER_LEVEL = 0.06;

    private static final long TICKS_PER_DAY = 24000;
    private static final NamespacedKey SPEED_KEY = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "difficulty_speed");

    private final GameManager gameManager;
    private int level = 0;
    private int announcedGame = -1;

    public DifficultyScaler(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public void start(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, this::update, 1, 20);
    }

    /** Brings the mobs in line with how long the run has lasted, and tells players when it gets harder. */
    public void update() {
        if (!gameManager.isWorldReady()) return;

        int previous = level;
        level = gameManager.isScalingEnabled() ? Math.min(MAX_LEVEL, nightsPassed() / NIGHTS_PER_LEVEL) : 0;

        // New worlds start with the normal limit, so this can't wait for the level to change
        gameWorlds().forEach(this::setSpawnLimit);

        if (level != previous) {
            for (World world : gameWorlds()) {
                world.getEntitiesByClass(Enemy.class).forEach(mob -> setSpeed((LivingEntity) mob));
            }
        }
        if (level > previous && announcedGame == gameManager.getGameNumber()) {
            announce();
        }
        announcedGame = gameManager.getGameNumber(); // Says nothing when a run in progress is loaded
    }

    /** Covers mobs that just spawned and ones loaded along with their chunk. */
    @EventHandler
    public void onMobAdded(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof Enemy && GameManager.isGameWorld(event.getWorld())) {
            setSpeed((LivingEntity) event.getEntity());
        }
    }

    public int getLevel() {
        return level;
    }

    public int nightsPassed() {
        return (int) (Bukkit.getWorld(GameManager.WORLD_NAME).getFullTime() / TICKS_PER_DAY);
    }

    /** What the current level does, in words. */
    public String describe() {
        if (level == 0) return "Mobs are at their normal numbers and speed.";

        // Minecraft applies a mob's speed twice, so this is how much faster they really move
        double speed = 1 + level * SPEED_PER_LEVEL;
        return "Up to " + Math.round(level * SPAWNS_PER_LEVEL * 100) + "% more mobs spawn, and they move "
            + Math.round((speed * speed - 1) * 100) + "% faster" + (level == MAX_LEVEL ? ". This is as hard as it gets." : ".");
    }

    private void announce() {
        Component message = Component.text("Night " + nightsPassed() + " is over, and the world grows more dangerous. ", NamedTextColor.RED)
            .append(Component.text(describe(), NamedTextColor.GRAY));

        for (World world : gameWorlds()) {
            for (Player player : world.getPlayers()) {
                player.sendMessage(message);
                player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.0f);
            }
        }
    }

    private static List<World> gameWorlds() {
        return Bukkit.getWorlds().stream().filter(GameManager::isGameWorld).toList();
    }

    private void setSpawnLimit(World world) {
        world.setSpawnLimit(SpawnCategory.MONSTER, -1); // Back to the server's own limit
        if (level > 0) {
            int normal = world.getSpawnLimit(SpawnCategory.MONSTER);
            world.setSpawnLimit(SpawnCategory.MONSTER, (int) Math.round(normal * (1 + level * SPAWNS_PER_LEVEL)));
        }
    }

    private void setSpeed(LivingEntity mob) {
        AttributeInstance speed = mob.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed == null) return;

        speed.removeModifier(SPEED_KEY);
        if (level > 0) {
            // Transient, so it's never saved with the mob
            speed.addTransientModifier(new AttributeModifier(SPEED_KEY, level * SPEED_PER_LEVEL, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
        }
    }
}
