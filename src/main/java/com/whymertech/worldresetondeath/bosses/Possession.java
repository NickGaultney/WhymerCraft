package com.whymertech.worldresetondeath.bosses;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.challenges.Arenas;

/**
 * A ghost has someone's body, which fights for the Wither until its owner wins their duel or someone else frees them.
 * The body is only a likeness with copies of what they wear, moved around by a monster that nobody can see.
 */
final class Possession {

    /** The health that someone had before. Stays on them if the server crashes in the middle of this. */
    static final NamespacedKey HEALTH_BEFORE = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "health_before_possession");

    private static final double BODY_HEALTH = 40;
    private static final double SHARE_OF_DAMAGE = 0.5;
    private static final int TICKS_BETWEEN_HITS = 10;
    private static final int SECONDS_UNTIL_NEXT_DUEL = 15;
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private final GameManager gameManager;
    private final WitherArena arena;
    private final WitherArena.Room room;
    private final Player player;
    private final Head head;
    private final double damage;
    private final Zombie mover;
    private final Mannequin body;
    /** Null after they've lost it. */
    private Duel duel;
    private double bodyHealth = BODY_HEALTH;
    private int tick;
    private int lastHit = -TICKS_BETWEEN_HITS;
    private int secondsAlone;
    private boolean isOver;

    Possession(GameManager gameManager, WitherArena arena, WitherArena.Room room, Player player, Head head) {
        this.gameManager = gameManager;
        this.arena = arena;
        this.room = room;
        this.player = player;
        this.head = head;
        this.damage = SHARE_OF_DAMAGE * player.getAttribute(Attribute.ATTACK_DAMAGE).getValue();
        player.getPersistentDataContainer().set(HEALTH_BEFORE, PersistentDataType.DOUBLE, player.getHealth());
        gameManager.setFighting(player, true); // Keeps augments and ambushes away from them
        player.closeInventory();
        Location at = player.getLocation();
        this.mover = at.getWorld().spawn(at, Zombie.class, false, made -> {
            made.getPersistentDataContainer().set(Arenas.ARENA_MOB, PersistentDataType.BOOLEAN, true);
            made.getPersistentDataContainer().set(Bosses.BOSS, PersistentDataType.BOOLEAN, true);
            made.setVisibleByDefault(false);
            made.setSilent(true);
            made.setPersistent(false);
            made.setRemoveWhenFarAway(false);
            made.setCanPickupItems(false);
            made.setAdult();
            made.getEquipment().clear();
            made.customName(Component.text(player.getName() + "'s body")); // For death messages
            made.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(0.3);
            made.getAttribute(Attribute.FOLLOW_RANGE).setBaseValue(60);
        });
        this.body = at.getWorld().spawn(at, Mannequin.class, made -> {
            made.getPersistentDataContainer().set(Bosses.BOSS, PersistentDataType.BOOLEAN, true);
            made.setProfile(ResolvableProfile.resolvableProfile(player.getPlayerProfile()));
            made.setDescription(null);
            made.setPersistent(false);
            made.setCollidable(false);
            made.setGravity(false);
            made.setImmovable(true);
            made.setCustomNameVisible(true);
            for (EquipmentSlot slot : SLOTS) {
                ItemStack item = player.getInventory().getItem(slot);
                made.getEquipment().setItem(slot, item.clone()); // Which it never drops
            }
        });
        showName();
        at.getWorld().spawnParticle(Particle.SCULK_SOUL, at.add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.05);
        at.getWorld().playSound(at, Sound.ENTITY_VEX_CHARGE, 2, 0.5f);
        startDuel("You're possessed");
    }

    private void startDuel(String title) {
        player.setGameMode(GameMode.SURVIVAL);
        secondsAlone = 0;
        duel = new Duel(gameManager, room, player, head);
        player.showTitle(Title.title(Component.text(title, head.color()), Component.text("Beat the ghost to get your body back", NamedTextColor.WHITE),
            Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(3), Duration.ofMillis(500))));
    }

    private void showName() {
        body.customName(Component.text(player.getName(), head.color()).append(Component.text(" ❤ " + (int) Math.ceil(bodyHealth), NamedTextColor.RED)));
    }

    Player player() {
        return player;
    }

    WitherArena.Room room() {
        return room;
    }

    Duel duel() {
        return duel;
    }

    boolean isOver() {
        return isOver;
    }

    boolean isBody(Entity entity) {
        return body.equals(entity) || mover.equals(entity);
    }

    // ---------------------------------------------------------------- All the time

    /** @param others who it can attack, and who could free them */
    void tick(List<Player> others) {
        if (isOver) return;
        tick++;
        if (!body.isValid() || !mover.isValid()) { // Something else removed it
            free(null);
            return;
        }
        if (!arena.isInRoom(mover.getLocation())) mover.teleport(arena.middle());
        body.teleport(mover.getLocation());
        if (tick % 10 == 0) {
            mover.setTarget(others.stream().min(Comparator.comparingDouble(other -> other.getLocation().distanceSquared(mover.getLocation()))).orElse(null));
        }
        if (duel != null) {
            duel.tick();
            if (duel.result() == Duel.Result.WON) free("has won the duel and is back!");
            else if (duel.result() == Duel.Result.LOST) lose();
        } else if (player.getGameMode() != GameMode.SPECTATOR || tick % 10 == 0 && !body.equals(player.getSpectatorTarget())) {
            watch();
        }
    }

    private void lose() {
        endDuel();
        player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
        watch();
        player.showTitle(Title.title(Component.text("The ghost has won", NamedTextColor.RED), Component.text("Someone else has to free you now", NamedTextColor.WHITE)));
        arena.players().forEach(other -> other.sendMessage(Component.text(player.getName() + " has lost the duel. Only you can free them now!", NamedTextColor.RED)));
    }

    private void endDuel() {
        if (duel != null) duel.stop(body.getLocation());
        duel = null;
    }

    private void watch() {
        player.setGameMode(GameMode.SPECTATOR);
        if (player.getLocation().distance(body.getLocation()) > 3) player.teleport(body.getLocation());
        player.setSpectatorTarget(body);
    }

    /**
     * Gives them another duel if nobody can help them.
     *
     * @return whether it did
     */
    boolean everySecond(List<Player> others) {
        if (isOver || duel != null) return false;
        if (!others.isEmpty()) {
            secondsAlone = 0;
            return false;
        }
        player.sendActionBar(Component.text("The next duel starts in " + (SECONDS_UNTIL_NEXT_DUEL - secondsAlone) + " seconds", NamedTextColor.YELLOW));
        if (++secondsAlone <= SECONDS_UNTIL_NEXT_DUEL) return false;
        player.setSpectatorTarget(null);
        startDuel("Another chance");
        return true;
    }

    // ---------------------------------------------------------------- Hits

    /** Nothing that happens to the body hurts its owner. */
    void onBodyHurt(EntityDamageEvent event) {
        event.setCancelled(true);
        if (isOver || !(event.getDamageSource().getCausingEntity() instanceof Player attacker) || attacker.equals(player)) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK || tick - lastHit < TICKS_BETWEEN_HITS) return;
        lastHit = tick;
        bodyHealth -= event.getDamage();
        showName();
        body.playHurtAnimation(0);
        body.getWorld().playSound(body.getLocation(), Sound.ENTITY_PLAYER_HURT, 1, 0.8f);
        Vector away = mover.getLocation().toVector().subtract(attacker.getLocation().toVector()).setY(0);
        if (away.lengthSquared() > 0.01) mover.setVelocity(away.normalize().multiply(0.4).setY(0.3));
        if (bodyHealth <= 0) freeSoon("is free! " + attacker.getName() + " has beaten the ghost out of them.");
    }

    void onWeakness() {
        freeSoon("is free!");
    }

    /** The body can't go while the server is still busy with hitting it. */
    private void freeSoon(String message) {
        Bukkit.getScheduler().runTask(Plugin.getPlugin(Plugin.class), () -> free(message));
    }

    /** About half of what the player would do. */
    void onBodyHits(EntityDamageByEntityEvent event) {
        event.setDamage(damage);
        body.swingMainHand();
    }

    // ---------------------------------------------------------------- The end

    /** Gives them their body back, where it stands. Call this before the run or the server ends, too. */
    void free(String message) {
        if (isOver) return;
        isOver = true;
        endDuel();
        Location at = body.isValid() ? body.getLocation() : arena.middle();
        body.remove();
        mover.remove();
        if (player.getGameMode() == GameMode.SPECTATOR) player.setSpectatorTarget(null);
        player.setGameMode(GameMode.SURVIVAL);
        player.setFallDistance(0);
        player.setFireTicks(0);
        player.teleport(at);
        gameManager.stopFighting(player.getUniqueId());
        giveHealthBack(player);
        if (message == null) return;
        at.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, at.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.3);
        at.getWorld().playSound(at, Sound.BLOCK_BEACON_ACTIVATE, 2, 1.4f);
        arena.players().forEach(other -> other.sendMessage(Component.text(player.getName() + " " + message, NamedTextColor.GREEN)));
    }

    /** Returns whether they were possessed. */
    static boolean giveHealthBack(Player player) {
        Double before = player.getPersistentDataContainer().get(HEALTH_BEFORE, PersistentDataType.DOUBLE);
        if (before == null) return false;
        player.getPersistentDataContainer().remove(HEALTH_BEFORE);
        player.setHealth(Math.clamp(before, 1, player.getAttribute(Attribute.MAX_HEALTH).getValue()));
        return true;
    }
}
