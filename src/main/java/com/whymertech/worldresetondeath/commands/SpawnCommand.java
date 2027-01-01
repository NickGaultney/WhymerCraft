package com.whymertech.worldresetondeath.commands;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Tells players where the run's spawn is, and points the way for a while. */
public class SpawnCommand implements CommandExecutor {

    private static final int ARROW_SECONDS = 30;
    private static final int UPDATE_TICKS = 4;
    private static final double NETHER_SCALE = 8;

    /** Clockwise from straight ahead: up, up-right, right, down-right, down, down-left, left, up-left. */
    private static final String ARROWS = "\u2191\u2197\u2192\u2198\u2193\u2199\u2190\u2196";

    private final Plugin plugin;
    private final GameManager gameManager;
    private final Map<UUID, BukkitRunnable> activeArrows = new HashMap<>();

    public SpawnCommand(Plugin plugin, GameManager gameManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!gameManager.isWorldReady()) {
            sender.sendMessage("There's no world right now.");
            return true;
        }

        Location spawn = gameManager.getGameSpawnLocation();
        sender.sendMessage(Component.text("Spawn is at ", NamedTextColor.YELLOW).append(coordinates(spawn.getBlockX(), spawn.getBlockY(), spawn.getBlockZ())));

        if (!(sender instanceof Player player)) return true;
        if (player.getWorld().getEnvironment() == World.Environment.NETHER) {
            sender.sendMessage(Component.text("From the Nether, build a portal near x ", NamedTextColor.YELLOW)
                .append(Component.text((int) Math.floor(spawn.getX() / NETHER_SCALE), NamedTextColor.AQUA))
                .append(Component.text(", z "))
                .append(Component.text((int) Math.floor(spawn.getZ() / NETHER_SCALE), NamedTextColor.AQUA)));
        }
        showArrow(player);
        return true;
    }

    private static Component coordinates(int x, int y, int z) {
        return Component.text(x + " " + y + " " + z, NamedTextColor.AQUA);
    }

    private void showArrow(Player player) {
        BukkitRunnable previous = activeArrows.remove(player.getUniqueId());
        if (previous != null) previous.cancel();

        BukkitRunnable arrow = new BukkitRunnable() {
            private int updatesLeft = ARROW_SECONDS * 20 / UPDATE_TICKS;

            @Override
            public void run() {
                if (updatesLeft-- <= 0 || !player.isOnline() || !gameManager.isWorldReady() || !canPointFrom(player.getWorld())) {
                    cancel();
                    activeArrows.remove(player.getUniqueId(), this);
                    return;
                }
                player.sendActionBar(directions(player));
            }
        };
        activeArrows.put(player.getUniqueId(), arrow);
        arrow.runTaskTimer(plugin, 0, UPDATE_TICKS);
    }

    /** Directions only mean something in the overworld, and in the Nether because its portals line up with it. */
    private static boolean canPointFrom(World world) {
        return GameManager.isGameWorld(world) && world.getEnvironment() != World.Environment.THE_END;
    }

    private Component directions(Player player) {
        Location spawn = gameManager.getGameSpawnLocation();
        Location from = player.getLocation();
        double scale = player.getWorld().getEnvironment() == World.Environment.NETHER ? NETHER_SCALE : 1;
        double x = spawn.getX() / scale - from.getX();
        double z = spawn.getZ() / scale - from.getZ();

        return Component.text(arrowTowards(x, z, from.getYaw()) + " Spawn: " + Math.round(Math.hypot(x, z)) + " blocks", NamedTextColor.AQUA);
    }

    /**
     * Picks the arrow for something this far away on the x and z axes, for a player looking in this direction.
     * A yaw of 0 is south (positive z) and it goes up clockwise.
     */
    public static char arrowTowards(double x, double z, float yaw) {
        double angle = Math.toDegrees(Math.atan2(-x, z)) - yaw;
        return ARROWS.charAt(Math.floorMod(Math.round(angle / 45), ARROWS.length()));
    }
}
