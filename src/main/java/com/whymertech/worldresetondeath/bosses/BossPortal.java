package com.whymertech.worldresetondeath.bosses;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.whymertech.worldresetondeath.GameManager;

/** A portal to a boss. It isn't made of blocks, so it never replaces anything that players have built. */
final class BossPortal {

    private static final double REACH = 1.2;
    private static final double HEIGHT = 2.6;
    private static final long TICKS_BETWEEN_TRIPS = 60;

    private final GameManager gameManager;
    private final Location location;
    private final Component title;
    private final Consumer<Player> onEnter;
    private final List<Entity> parts = new ArrayList<>();
    private final Map<UUID, Long> lastTrips = new HashMap<>();

    /** @param location the middle of the bottom */
    BossPortal(GameManager gameManager, Location location, Component title, Consumer<Player> onEnter) {
        this.gameManager = gameManager;
        this.location = location;
        this.title = title;
        this.onEnter = onEnter;
    }

    Location location() {
        return location.clone();
    }

    /** Call this every other tick. */
    void update() {
        if (!location.isChunkLoaded()) return;
        if (parts.isEmpty() || parts.stream().anyMatch(part -> !part.isValid())) show();
        location.getWorld().spawnParticle(Particle.PORTAL, location.clone().add(0, 1.2, 0), 6, 0.3, 0.6, 0.3, 0.5);
        long now = location.getWorld().getGameTime();
        for (Player player : location.getWorld().getNearbyPlayers(location, REACH + 1)) {
            Location at = player.getLocation();
            boolean touches = Math.hypot(at.getX() - location.getX(), at.getZ() - location.getZ()) < REACH && at.getY() > location.getY() - 1 && at.getY() < location.getY() + HEIGHT;
            if (!touches || !gameManager.isPlaying(player) || now - lastTrips.getOrDefault(player.getUniqueId(), -TICKS_BETWEEN_TRIPS) < TICKS_BETWEEN_TRIPS) continue;
            lastTrips.put(player.getUniqueId(), now);
            onEnter.accept(player);
            player.setFallDistance(0);
            player.playSound(player.getLocation(), Sound.BLOCK_PORTAL_TRAVEL, 0.3f, 1.2f);
        }
    }

    private void show() {
        remove();
        for (int turn = 0; turn < 2; turn++) {
            Quaternionf rotation = new Quaternionf().rotateY((float) (Math.PI / 2 * turn));
            Vector3f corner = new Vector3f(-0.75f, 0, -0.5f).rotate(rotation);
            parts.add(location.getWorld().spawn(location, BlockDisplay.class, display -> {
                display.setPersistent(false);
                display.setBlock(Material.NETHER_PORTAL.createBlockData());
                display.setTransformation(new Transformation(corner, rotation, new Vector3f(1.5f, (float) HEIGHT, 1), new Quaternionf()));
                display.setBrightness(new Display.Brightness(15, 15));
            }));
        }
        parts.add(location.getWorld().spawn(location.clone().add(0, HEIGHT + 0.3, 0), TextDisplay.class, text -> {
            text.setPersistent(false);
            text.setBillboard(Display.Billboard.CENTER);
            text.text(title.colorIfAbsent(NamedTextColor.LIGHT_PURPLE));
            text.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        }));
    }

    void remove() {
        parts.forEach(Entity::remove);
        parts.clear();
    }
}
