package com.whymertech.worldresetondeath.bosses;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** The dragon flies low across the middle of the island, to knock people off. */
final class Sweep {

    private static final double REACH = 42;
    private static final double SPEED = 1.5;
    private static final double WIDTH = 4.5;
    /** How long the line on the ground is there before it comes. */
    private static final int WARNING_TICKS = 40;
    private static final int TICKS_TO_GET_THERE = 120;
    private static final double DAMAGE = 5;

    private final EnderDragon dragon;
    private final Flight flight;
    private final Location from;
    private final Location to;
    private final Vector way;
    private final Set<UUID> hit = new HashSet<>();
    private boolean there;
    private int ticks;

    /** @param players the ones in the middle. It goes for one of them */
    Sweep(EnderDragon dragon, List<Player> players) {
        this.dragon = dragon;
        this.flight = new Flight(dragon);
        World end = dragon.getWorld();
        Location through = players.isEmpty() ? DragonPowers.surface(end, 6, 6) : players.get(ThreadLocalRandom.current().nextInt(players.size())).getLocation();
        through.setY(DragonPowers.ground(through).getY() + 1.5);
        double angle = ThreadLocalRandom.current().nextDouble(2 * Math.PI);
        this.way = new Vector(Math.cos(angle), 0, Math.sin(angle));
        this.from = through.clone().subtract(way.clone().multiply(REACH));
        this.to = through.clone().add(way.clone().multiply(REACH));
    }

    /** Call this every tick. Returns whether it's over. */
    boolean tick() {
        if (!dragon.isValid() || dragon.isDead() || dragon.getHealth() <= 1) return true;
        if (!there) {
            there = flight.moveTo(from, 2.5) || ++ticks > TICKS_TO_GET_THERE;
            if (there) {
                ticks = 0;
                dragon.getWorld().playSound(from, Sound.ENTITY_ENDER_DRAGON_GROWL, 6, 1.2f);
            }
            return false;
        }
        if (ticks++ < WARNING_TICKS) {
            flight.moveTo(from, SPEED);
            if (ticks % 5 == 0) drawLine();
            return false;
        }
        boolean over = flight.moveTo(to, SPEED);
        if (ticks % 10 == 0) dragon.getWorld().playSound(flight.location(), Sound.ENTITY_ENDER_DRAGON_FLAP, 4, 0.8f);
        for (Player player : dragon.getWorld().getNearbyPlayers(flight.location(), WIDTH)) {
            if (player.getGameMode() != GameMode.SURVIVAL || !hit.add(player.getUniqueId())) continue;
            player.damage(DAMAGE, dragon);
            player.setVelocity(way.clone().multiply(1.3).setY(0.5));
        }
        if (over) dragon.setPhase(EnderDragon.Phase.CIRCLING);
        return over;
    }

    private void drawLine() {
        for (double along = 0; along <= 2 * REACH; along += 1.5) {
            Location spot = from.clone().add(way.clone().multiply(along)).subtract(0, 1, 0);
            if (spot.clone().subtract(0, 1, 0).getBlock().isEmpty()) continue;
            dragon.getWorld().spawnParticle(Particle.DUST, spot, 2, 0.4, 0, 0.4, 0, new Particle.DustOptions(Color.FUCHSIA, 2), true);
        }
    }
}
