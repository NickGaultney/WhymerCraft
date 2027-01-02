package com.whymertech.worldresetondeath.bosses;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wither;
import org.bukkit.entity.WitherSkull;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.challenges.Arenas;

/** One of the three, and what it can do by now. Everything it shoots is up to this class, because it would be too much otherwise. */
final class WitherHead {

    private static final double SIZE = 0.8;
    private static final double RANGE = 45;
    private static final double SKULL_SPEED = 0.95;
    private static final double FASTER_PER_DEATH = 0.25;
    private static final int LONGEST_STOLEN_TICKS = 60 * 20;
    private static final double STEALING_RANGE = 14;

    private final Head head;
    private final Wither wither;
    /** Until which tick it has the effects it stole. */
    private final Map<PotionEffectType, Integer> stolen = new HashMap<>();
    private int dead;
    private boolean leadsShots;
    private double cooldown;
    private int tick;

    WitherHead(Head head, Location location, double health) {
        this.head = head;
        this.leadsShots = head == Head.GUNNER;
        this.cooldown = head.ticksBetweenShots();
        this.wither = location.getWorld().spawn(location, Wither.class, made -> {
            made.getPersistentDataContainer().set(Arenas.ARENA_MOB, PersistentDataType.BOOLEAN, true);
            made.getPersistentDataContainer().set(Bosses.BOSS, PersistentDataType.BOOLEAN, true);
            made.setPersistent(false);
            made.setRemoveWhenFarAway(false);
            made.customName(Component.text(head.title(), head.color()));
            made.getAttribute(Attribute.SCALE).setBaseValue(SIZE);
            made.getAttribute(Attribute.MAX_HEALTH).setBaseValue(health);
            made.getAttribute(Attribute.FOLLOW_RANGE).setBaseValue(RANGE);
            made.setHealth(health);
            made.setInvulnerabilityTicks(0);
        });
        wither.getBossBar().setColor(head.bar());
    }

    Head head() {
        return head;
    }

    Wither wither() {
        return wither;
    }

    /** Call this when another one died. */
    void getAngrier() {
        dead++;
        wither.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, wither.getLocation().add(0, 2.5, 0), 15, 0.8, 0.5, 0.8);
    }

    void learnToLead() {
        leadsShots = true;
    }

    private double speed() {
        double speed = 1 + FASTER_PER_DEATH * dead;
        if (has(PotionEffectType.SPEED)) speed += 0.25;
        if (has(PotionEffectType.SLOWNESS)) speed -= 0.3;
        return speed;
    }

    void heal(double share) {
        double most = wither.getAttribute(Attribute.MAX_HEALTH).getValue();
        if (!wither.isDead()) wither.setHealth(Math.clamp(wither.getHealth() + share * most, 1, most));
    }

    // ---------------------------------------------------------------- Shooting

    void tick(Map<Player, Vector> players) {
        tick++;
        if (players.isEmpty() || !wither.isValid()) return;
        if (tick % 20 == 0) everySecond();
        push();
        cooldown -= speed();
        if (cooldown > 0) return;
        Player target = nearest(players);
        wither.setTarget(target); // It comes closer if it can't see anyone
        if (!wither.hasLineOfSight(target)) {
            cooldown = 5;
            return;
        }
        cooldown = head.ticksBetweenShots();
        shoot(wither, target, leadsShots ? players.get(target) : new Vector(), head == Head.GUNNER ? 1.4f : 1);
    }

    /** They fly by themselves, and nothing but this makes that faster or slower. */
    private void push() {
        double more = speed() - 1;
        if (more == 0 || !(wither.getTarget() instanceof LivingEntity target)) return;
        Vector way = target.getLocation().toVector().subtract(wither.getLocation().toVector()).setY(0);
        if (way.lengthSquared() > 16) wither.setVelocity(wither.getVelocity().add(way.normalize().multiply(0.3 * more)));
    }

    /** Rather one that it can see. */
    private Player nearest(Map<Player, Vector> players) {
        Player best = null;
        double least = Double.MAX_VALUE;
        for (Player player : players.keySet()) {
            double distance = player.getLocation().distance(wither.getLocation()) + (wither.hasLineOfSight(player) ? 0 : 1000);
            if (distance >= least) continue;
            least = distance;
            best = player;
        }
        return best;
    }

    /** @param movement how far the target moves each tick, to aim at where it's going to be */
    static void shoot(Mob shooter, Player target, Vector movement, float pitch) {
        Location from = shooter.getEyeLocation();
        Vector goal = target.getLocation().add(0, 1, 0).toVector();
        double ticks = goal.distance(from.toVector()) / SKULL_SPEED;
        goal.add(movement.clone().setY(0).multiply(ticks));
        Vector way = goal.subtract(from.toVector()).normalize();
        from.add(way.clone().multiply(1.2));
        from.getWorld().spawn(from, WitherSkull.class, skull -> {
            skull.setShooter(shooter);
            skull.setPersistent(false);
            skull.getPersistentDataContainer().set(Bosses.BOSS, PersistentDataType.BOOLEAN, true);
            skull.setAcceleration(way.clone().multiply(0.05)); // Which keeps it at the same speed
            skull.setVelocity(way.clone().multiply(SKULL_SPEED));
        });
        from.getWorld().playSound(from, Sound.ENTITY_WITHER_SHOOT, 1.5f, pitch);
    }

    double damageFactor() {
        return (has(PotionEffectType.STRENGTH) ? 1.3 : 1) * (has(PotionEffectType.WEAKNESS) ? 0.6 : 1);
    }

    double toughness() {
        return has(PotionEffectType.RESISTANCE) ? 0.75 : 1;
    }

    // ---------------------------------------------------------------- Stealing

    private boolean has(PotionEffectType type) {
        return stolen.getOrDefault(type, 0) > tick;
    }

    private void everySecond() {
        double share = (has(PotionEffectType.REGENERATION) ? 0.01 : 0) - (has(PotionEffectType.POISON) ? 0.015 : 0) - (has(PotionEffectType.WITHER) ? 0.01 : 0);
        if (share != 0) heal(share);
        if (stolen.values().stream().anyMatch(until -> until > tick)) {
            wither.getWorld().spawnParticle(Particle.WITCH, wither.getLocation().add(0, 2, 0), 12, 0.6, 0.8, 0.6, 0.1);
        }
    }

    /**
     * Takes potion effects from whoever is near. The ones that belong to a role stay.
     *
     * @param most how many at a time
     */
    void steal(List<Player> players, int most) {
        for (Player player : players) {
            if (player.getLocation().distance(wither.getLocation()) > STEALING_RANGE) continue;
            List<PotionEffect> effects = player.getActivePotionEffects().stream().filter(effect -> !effect.isInfinite() && !effect.getType().equals(PotionEffectType.WITHER)).limit(most).toList();
            if (effects.isEmpty()) continue;
            for (PotionEffect effect : effects) {
                player.removePotionEffect(effect.getType());
                stolen.merge(effect.getType(), tick + Math.min(LONGEST_STOLEN_TICKS, effect.getDuration()), Math::max);
            }
            Component names = Component.join(net.kyori.adventure.text.JoinConfiguration.commas(true), effects.stream().map(effect -> Component.translatable(effect.getType())).toList());
            player.sendMessage(Component.text(head.title() + " has stolen your ", head.color()).append(names).append(Component.text("!")));
            player.playSound(player.getLocation(), Sound.ENTITY_WITCH_DRINK, 1, 0.6f);
            for (double along = 0; along < 1; along += 0.05) {
                Vector way = wither.getEyeLocation().toVector().subtract(player.getEyeLocation().toVector());
                player.getWorld().spawnParticle(Particle.WITCH, player.getEyeLocation().add(way.multiply(along)), 2, 0.1, 0.1, 0.1, 0);
            }
            return;
        }
    }
}
