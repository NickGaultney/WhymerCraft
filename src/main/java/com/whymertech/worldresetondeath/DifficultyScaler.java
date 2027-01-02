package com.whymertech.worldresetondeath;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import com.whymertech.worldresetondeath.challenges.Arenas;

/** Makes more and faster mobs spawn the longer a run lasts. This is on top of what player deaths do. */
public class DifficultyScaler implements Listener {

    public static final int NIGHTS_PER_LEVEL = 2;
    private static final int MAX_LEVEL = 8;
    private static final double SPAWNS_PER_LEVEL = 0.25;
    private static final double SPEED_PER_LEVEL = 0.06;

    private final GameManager gameManager;
    private final Augments augments;
    private int level = 0;
    private int announcedGame = -1;

    public DifficultyScaler(GameManager gameManager, Augments augments) {
        this.gameManager = gameManager;
        this.augments = augments;
    }

    public void start(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, this::update, 1, 20);
    }

    /** Brings the mobs in line with how long the run has lasted, and tells players when it gets harder. */
    public void update() {
        if (!gameManager.isWorldReady()) return;

        int previous = level;
        level = gameManager.isScalingEnabled() ? Math.min(MAX_LEVEL, levelAfter(gameManager.nightsPassed())) : 0;

        // New worlds start with the normal limit, so this can't wait for the level to change
        GameManager.gameWorlds().forEach(this::setSpawnLimit);

        if (level != previous) {
            for (World world : GameManager.gameWorlds()) {
                world.getEntitiesByClass(Enemy.class).forEach(mob -> setSpeed((LivingEntity) mob));
            }
        }
        if (level > previous && announcedGame == gameManager.getGameNumber()) {
            announce();
        }
        announcedGame = gameManager.getGameNumber(); // Says nothing when a run in progress is loaded
    }

    /** A longer calm start puts off every level, so that mobs don't get much stronger all at once when it ends. */
    private int levelAfter(int nights) {
        int calmNights = gameManager.getHandicapNights(Handicap.CALM);
        if (nights < calmNights) return 0;
        int normal = nights / NIGHTS_PER_LEVEL;
        return calmNights == 0 ? normal : Math.min(normal, 1 + (nights - calmNights) / NIGHTS_PER_LEVEL);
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

    /** What the current level does, in words. */
    public String describe() {
        if (level == 0) return "Mobs are at their normal numbers and speed.";

        return "Up to " + Math.round(level * SPAWNS_PER_LEVEL * 100) + "% more mobs spawn, and they move "
            + percentFaster(level) + "% faster" + (level == MAX_LEVEL ? ". This is as hard as it gets." : ".");
    }

    /** Minecraft applies a mob's speed twice, so this is how much faster they really move. */
    public static long percentFaster(int level) {
        double speed = 1 + level * SPEED_PER_LEVEL;
        return Math.round((speed * speed - 1) * 100);
    }

    private void announce() {
        Component message = Component.text("Night " + gameManager.nightsPassed() + " is over, and the world grows more dangerous. ", NamedTextColor.RED)
            .append(Component.text(describe(), NamedTextColor.GRAY));

        for (World world : GameManager.gameWorlds()) {
            for (Player player : world.getPlayers()) {
                player.sendMessage(message);
                player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.0f);
            }
        }
    }

    private void setSpawnLimit(World world) {
        world.setSpawnLimit(SpawnCategory.MONSTER, -1); // Back to the server's own limit

        double multiplier = 1 + level * SPAWNS_PER_LEVEL;
        if (augments.has(Augment.EXTRA_SPAWNS)) multiplier *= 2;
        if (multiplier != 1) {
            world.setSpawnLimit(SpawnCategory.MONSTER, (int) Math.round(world.getSpawnLimit(SpawnCategory.MONSTER) * multiplier));
        }
    }

    private void setSpeed(LivingEntity mob) {
        if (!Arenas.isArenaMob(mob)) setSpeed(mob, level);
    }

    /** What mobs are like after this many nights, without a calm start. */
    public static int normalLevel(int nights) {
        return Math.min(MAX_LEVEL, nights / NIGHTS_PER_LEVEL);
    }

    public static void setSpeed(LivingEntity mob, int level) {
        AugmentEffects.setModifier(mob, Attribute.MOVEMENT_SPEED, "difficulty_speed", level * SPEED_PER_LEVEL, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
    }
}
