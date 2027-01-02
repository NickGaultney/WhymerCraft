package com.whymertech.worldresetondeath.bosses;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.Arenas;

/**
 * What a possessed player does in the meantime: fight the ghost of a head, alone, in a small dark room. Gear hardly
 * matters in there. What counts is how long someone manages to hit it, and how often they let it hit them.
 */
final class Duel {

    enum Result { NONE, WON, LOST }

    private static final double GHOST_HEALTH = 100;
    /** This much hitting beats it, no matter with what. Running and dodging comes on top. */
    private static final double SECONDS_OF_HITTING = 10;
    /** It can't be hurt more often than this anyway. */
    private static final double SHORTEST_SWING = 0.5;
    private static final double SECONDS_PER_SHOT = 1.1;
    private static final double SECONDS_PER_OTHER_HIT = 0.3;
    /** These are shares of the player's health. */
    private static final double HIT = 0.14;
    private static final double SMALL_HIT = 0.06;
    private static final int TICKS_BETWEEN_HITS = 10;
    private static final int TICKS_BETWEEN_SHOTS = 32;
    private static final int TICKS_BETWEEN_THEFTS = 6 * 20;
    private static final int SECONDS_BETWEEN_SKELETONS = 7;

    private final WitherArena.Room room;
    private final Player player;
    private final Head head;
    private final WitherSkeleton ghost;
    private final Graves graves;
    private final BossBar bar;
    private Location lastSeen;
    private Vector movement = new Vector();
    private int tick;
    private int lastHit = -TICKS_BETWEEN_HITS;
    private Result result = Result.NONE;

    Duel(GameManager gameManager, WitherArena.Room room, Player player, Head head) {
        this.room = room;
        this.player = player;
        this.head = head;
        this.bar = BossBar.bossBar(Component.text(head.title() + "'s ghost", head.color()), 1, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
        player.leaveVehicle();
        player.setFallDistance(0);
        player.setFireTicks(0);
        player.teleport(room.spotAt(-4.5, 0));
        player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
        this.lastSeen = player.getLocation();
        this.ghost = room.middle().getWorld().spawn(room.spotAt(4.5, 0), WitherSkeleton.class, false, made -> {
            made.getPersistentDataContainer().set(Arenas.ARENA_MOB, PersistentDataType.BOOLEAN, true);
            made.getPersistentDataContainer().set(Bosses.BOSS, PersistentDataType.BOOLEAN, true);
            made.setPersistent(false);
            made.setRemoveWhenFarAway(false);
            made.setCanPickupItems(false);
            made.customName(Component.text(head.title() + "'s ghost", head.color()));
            made.setGlowing(true);
            made.getEquipment().clear();
            made.getEquipment().setDropChance(EquipmentSlot.HAND, 0);
            made.getAttribute(Attribute.MAX_HEALTH).setBaseValue(GHOST_HEALTH);
            made.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(head == Head.GUNNER ? 0.2 : 0.26);
            made.setHealth(GHOST_HEALTH);
        });
        ghost.setTarget(player);
        this.graves = new Graves(() -> room.spotAt(ThreadLocalRandom.current().nextInt(-5, 6), ThreadLocalRandom.current().nextInt(-5, 6)), room.middle(), 1, SECONDS_BETWEEN_SKELETONS, 4);
        if (head == Head.GRAVEDIGGER) {
            for (int i = 0; i < 2; i++) graves.add();
        }
        player.showBossBar(bar);
        player.playSound(player.getLocation(), Sound.AMBIENT_SOUL_SAND_VALLEY_MOOD, 1, 0.6f);
    }

    WitherArena.Room room() {
        return room;
    }

    Graves graves() {
        return graves;
    }

    Result result() {
        return result;
    }

    boolean isGhost(Entity entity) {
        return ghost.equals(entity);
    }

    // ---------------------------------------------------------------- The ghost

    void tick() {
        tick++;
        if (result != Result.NONE) return;
        if (!ghost.isValid()) {
            result = Result.WON;
            return;
        }
        // For example with chorus fruit
        if (!room.contains(player.getLocation())) player.teleport(room.spotAt(-4.5, 0));
        if (!room.contains(ghost.getLocation())) ghost.teleport(room.spotAt(4.5, 0));
        Location now = player.getLocation();
        Vector moved = now.toVector().subtract(lastSeen.toVector());
        if (moved.lengthSquared() > 4) moved.zero();
        movement = movement.multiply(0.8).add(moved.multiply(0.2));
        lastSeen = now;
        if (tick % 5 == 0) ghost.getWorld().spawnParticle(Particle.SOUL, ghost.getLocation().add(0, 1.2, 0), 2, 0.3, 0.6, 0.3, 0.02);
        if (head == Head.GUNNER && tick % TICKS_BETWEEN_SHOTS == 0 && ghost.hasLineOfSight(player)) WitherHead.shoot(ghost, player, movement, 1.5f);
        if (head == Head.THIEF && tick % TICKS_BETWEEN_THEFTS == 0) steal();
        if (tick % 20 == 0) {
            if (!player.equals(ghost.getTarget())) ghost.setTarget(player);
            graves.everySecond(List.of(player));
            bar.progress((float) Math.clamp(ghost.getHealth() / GHOST_HEALTH, 0, 1));
        }
    }

    /** Bad effects too. If there's nothing to take, it takes some of their speed. */
    private void steal() {
        List<PotionEffect> effects = player.getActivePotionEffects().stream().filter(effect -> !effect.isInfinite()).toList();
        if (effects.isEmpty()) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 50, 1));
            ghost.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 50, 1));
        }
        for (PotionEffect effect : effects) {
            player.removePotionEffect(effect.getType());
            ghost.addPotionEffect(effect);
        }
        player.sendActionBar(Component.text(effects.isEmpty() ? "It steals your speed!" : "It steals your potion effects!", head.color()));
        player.playSound(player.getLocation(), Sound.ENTITY_WITCH_DRINK, 1, 0.6f);
        ghost.getWorld().spawnParticle(Particle.WITCH, ghost.getLocation().add(0, 1.5, 0), 20, 0.4, 0.6, 0.4, 0.1);
    }

    // ---------------------------------------------------------------- Hits

    void onGhostHurt(EntityDamageEvent event) {
        double seconds = SECONDS_PER_OTHER_HIT;
        switch (event.getCause()) {
            case ENTITY_ATTACK -> {
                if (player.equals(event.getDamageSource().getDirectEntity())) {
                    double swing = Math.max(SHORTEST_SWING, 1 / Math.max(0.1, player.getAttribute(Attribute.ATTACK_SPEED).getValue()));
                    // Less for hitting again too early, and more for a critical hit
                    double strength = event.getDamage() / Math.max(0.1, player.getAttribute(Attribute.ATTACK_DAMAGE).getValue());
                    seconds = swing * Math.clamp(strength, 0.15, 1.5);
                }
            }
            case PROJECTILE -> {
                boolean isWeak = event instanceof EntityDamageByEntityEvent hit && hit.getDamager() instanceof org.bukkit.entity.AbstractArrow arrow && !arrow.isCritical();
                seconds = SECONDS_PER_SHOT * (isWeak ? 0.4 : 1);
            }
            case MAGIC, ENTITY_EXPLOSION, BLOCK_EXPLOSION -> seconds = SECONDS_PER_SHOT;
            case SUFFOCATION, FALL -> {
                event.setCancelled(true);
                return;
            }
            default -> {}
        }
        event.setDamage(GHOST_HEALTH * seconds / SECONDS_OF_HITTING);
    }

    /** Armor doesn't help, and doesn't wear out either. A shield does help. Nobody dies in there. */
    void onPlayerHurt(EntityDamageEvent event) {
        event.setCancelled(true);
        Entity cause = event.getDamageSource().getCausingEntity();
        if (cause == null || cause.equals(player) || tick - lastHit < TICKS_BETWEEN_HITS || result != Result.NONE) return;
        if (isBlocked(event)) {
            player.getWorld().playSound(player.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1);
            return;
        }
        lastHit = tick;
        boolean isSmall = !cause.equals(ghost) || event.getCause() == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION;
        double left = player.getHealth() - (isSmall ? SMALL_HIT : HIT) * player.getAttribute(Attribute.MAX_HEALTH).getValue();
        player.playHurtAnimation(0);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_HURT, 1, 1);
        if (left <= 0) {
            result = Result.LOST;
            return;
        }
        player.setHealth(left);
        Vector away = player.getLocation().toVector().subtract(cause.getLocation().toVector()).setY(0);
        if (away.lengthSquared() > 0.01) player.setVelocity(away.normalize().multiply(0.35).setY(0.3));
    }

    @SuppressWarnings("deprecation") // There's no other way to find out
    private static boolean isBlocked(EntityDamageEvent event) {
        return event.isApplicable(EntityDamageEvent.DamageModifier.BLOCKING) && event.getDamage(EntityDamageEvent.DamageModifier.BLOCKING) < 0;
    }

    // ---------------------------------------------------------------- The end

    /** @param out where things that were dropped in there go */
    void stop(Location out) {
        player.hideBossBar(bar);
        graves.removeAll();
        ghost.remove();
        for (Entity entity : Stream.of(room.middle().getWorld().getNearbyEntities(room.box()).toArray(Entity[]::new)).toList()) {
            if (entity instanceof Item) entity.teleport(out);
            else if (entity instanceof Projectile) entity.remove();
        }
    }

    boolean breakGrave(Block block) {
        return graves.breakAt(block);
    }
}
