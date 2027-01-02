package com.whymertech.worldresetondeath.trials;

import com.whymertech.worldresetondeath.roles.AbilitiesResetEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** A chestplate that lets others take half of someone's damage. What nobody can take comes a bit later. */
final class BloodBond implements Listener {

    private static final double REACH = 30;
    private static final double LEAST_HEALTH = 4;
    private static final int SECONDS = 5;
    /** The part that comes later can't kill. It would be unclear what did. */
    private static final double LAST_HEALTH = 1;

    private final GameManager gameManager;
    private final Relics relics;
    /** What everyone still has to take, and how much of it every second. */
    private final Map<UUID, double[]> later = new HashMap<>();

    BloodBond(GameManager gameManager, Relics relics) {
        this.gameManager = gameManager;
        this.relics = relics;
    }

    void start(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !relics.isWearing(player, Relic.BLOOD_BOND) || !gameManager.canUseAbilities(player)) return;
        switch (event.getCause()) {
            case VOID, KILL, SUICIDE, WORLD_BORDER -> {
                return;
            }
            default -> {}
        }
        double before = event.getFinalDamage();
        if (before <= 0) return;
        event.setDamage(event.getDamage() / 2);
        double half = Math.max(0, before - event.getFinalDamage());

        List<Player> teammates = player.getWorld().getPlayers().stream().filter(other -> canShare(player, other)).toList();
        double left = half;
        for (Player teammate : teammates) {
            double share = Math.min(half / teammates.size(), Math.max(0, teammate.getHealth() - LEAST_HEALTH));
            if (share <= 0) continue;
            teammate.setHealth(teammate.getHealth() - share);
            teammate.playHurtAnimation(0);
            drawLine(player.getLocation(), teammate.getLocation());
            left -= share;
        }
        if (left < 0.01) return;
        double[] waiting = later.computeIfAbsent(player.getUniqueId(), uuid -> new double[2]);
        waiting[0] += left;
        waiting[1] = waiting[0] / SECONDS;
    }

    /** What's still coming belongs to where they were. */
    @EventHandler
    public void onAbilitiesReset(AbilitiesResetEvent event) {
        later.remove(event.getPlayer().getUniqueId());
    }

    private boolean canShare(Player player, Player other) {
        return !other.equals(player) && gameManager.canUseAbilities(other) && gameManager.isFighting(other) == gameManager.isFighting(player)
            && !gameManager.isDueling(player) && !gameManager.isDueling(other)
            && other.getLocation().distance(player.getLocation()) <= REACH;
    }

    private static void drawLine(Location from, Location to) {
        Vector way = to.clone().subtract(from).toVector();
        for (double at = 0; at <= 1; at += 0.1) {
            from.getWorld().spawnParticle(Particle.DUST, from.clone().add(way.clone().multiply(at)).add(0, 1, 0), 1, 0, 0, 0, 0, new Particle.DustOptions(Color.RED, 1));
        }
    }

    private void everySecond() {
        later.entrySet().removeIf(entry -> {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !gameManager.canUseAbilities(player)) return true;
            double[] waiting = entry.getValue();
            double now = Math.min(waiting[0], waiting[1]);
            player.setHealth(Math.max(Math.min(player.getHealth(), LAST_HEALTH), player.getHealth() - now));
            player.playHurtAnimation(0);
            waiting[0] -= now;
            return waiting[0] < 0.01;
        });
    }
}
