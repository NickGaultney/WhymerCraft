package com.whymertech.worldresetondeath.bosses;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Display;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.worlds.Towers;

/** The ten crystals, and what each of them lets the dragon do for as long as it's there. Breaking one makes the rest stronger. */
final class DragonPowers {

    private static final NamespacedKey LABEL = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "crystal_label");
    private static final double STRONGER_PER_CRYSTAL = 0.1;
    private static final double SHIELD = 0.4;
    private static final double HEALTH_PER_SECOND = 2;
    private static final int ARROWS_PER_MIRROR = 4;
    private static final int MOST_ENDERMEN = 2;
    private static final int ENDERMAN_SECONDS = 30;
    /** What happens on a timer, with how many seconds are in between. */
    private static final Map<Power, Integer> SECONDS = Map.of(Power.FIRE_RAIN, 8, Power.LIGHTNING, 6, Power.GUSTS, 16, Power.ENDERMEN, 20, Power.DARKNESS, 26, Power.LIFT, 18);

    private final Plugin plugin;
    private final GameManager gameManager;
    private final BossRecord record;
    /** In the order of the towers. */
    private final List<Power> powers = new ArrayList<>();
    private final Set<Power> broken = EnumSet.noneOf(Power.class);
    private final Map<Power, Double> countdowns = new EnumMap<>(Power.class);
    /** Until when each one stays. */
    private final Map<UUID, Integer> endermen = new HashMap<>();
    private final Map<Power, EnderCrystal> crystals = new EnumMap<>(Power.class);
    private int seconds;
    private int arrows;

    DragonPowers(Plugin plugin, GameManager gameManager, BossRecord record) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.record = record;
        for (String name : record.yaml().getStringList("dragon.powers")) powers.add(Power.valueOf(name));
        for (String name : record.yaml().getStringList("dragon.broken")) broken.add(Power.valueOf(name));
        SECONDS.forEach((power, between) -> countdowns.put(power, (double) between));
    }

    /** Spreads them over the towers. */
    void deal() {
        powers.clear();
        broken.clear();
        powers.addAll(List.of(Power.values()));
        Collections.shuffle(powers);
        record.yaml().set("dragon.powers", powers.stream().map(Power::name).toList());
        record.set("dragon.broken", null);
    }

    boolean has(Power power) {
        return powers.contains(power) && !broken.contains(power);
    }

    List<Power> active() {
        return powers.stream().filter(this::has).toList();
    }

    int left() {
        return powers.size() - broken.size();
    }

    /** How strong each of the ones that are left is now. */
    double strength() {
        return 1 + STRONGER_PER_CRYSTAL * broken.size();
    }

    // ---------------------------------------------------------------- The crystals

    /** Finds out which crystals are gone, and keeps the names on the others. */
    void checkCrystals(World end, EnderDragon dragon) {
        for (int tower = 0; tower < powers.size(); tower++) {
            Power power = powers.get(tower);
            if (broken.contains(power)) continue;
            Location top = Towers.top(end, tower);
            if (top == null || !top.getChunk().isEntitiesLoaded()) continue;
            EnderCrystal crystal = end.getNearbyEntitiesByType(EnderCrystal.class, top, 3).stream().findFirst().orElse(null);
            if (crystal == null) {
                lose(power, top);
                continue;
            }
            crystals.put(power, crystal);
            Location label = top.clone().add(0, 3.2, 0);
            if (end.getNearbyEntitiesByType(TextDisplay.class, label, 1, display -> display.getPersistentDataContainer().has(LABEL)).isEmpty()) {
                end.spawn(label, TextDisplay.class, text -> {
                    text.setPersistent(false);
                    text.getPersistentDataContainer().set(LABEL, PersistentDataType.STRING, power.name());
                    text.text(Component.text(power.title(), power.color()));
                    text.setBillboard(Display.Billboard.CENTER);
                    text.setBrightness(new Display.Brightness(15, 15));
                    text.setViewRange(4);
                    text.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(4), new Quaternionf()));
                });
            }
        }
    }

    void aimBeams(EnderDragon dragon) {
        crystals.forEach((power, crystal) -> {
            if (!crystal.isValid()) return;
            crystal.setBeamTarget(dragon.getLocation());
            // All beams look the same, so the color is next to it
            Location from = crystal.getLocation().add(0, 1, 0);
            Vector way = dragon.getLocation().toVector().subtract(from.toVector()).normalize();
            Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(power.color().value()), 2);
            for (int step = 1; step <= 10; step++) from.getWorld().spawnParticle(Particle.DUST, from.add(way), 1, 0.1, 0.1, 0.1, 0, dust, true);
        });
    }

    void releaseBeams() {
        crystals.values().forEach(crystal -> crystal.setBeamTarget(null));
        crystals.clear();
    }

    private void lose(Power power, Location top) {
        broken.add(power);
        crystals.remove(power);
        record.set("dragon.broken", broken.stream().map(Power::name).toList());
        removeLabels(top.getWorld(), power);
        Component text = Component.text("The dragon has lost ", NamedTextColor.GREEN).append(Component.text(power.title(), power.color())).append(Component.text("! ", NamedTextColor.GREEN));
        if (left() > 0) text = text.append(Component.text("Its other " + (left() == 1 ? "power is" : left() + " powers are") + " stronger now.", NamedTextColor.YELLOW));
        for (Player player : top.getWorld().getPlayers()) {
            player.sendMessage(text);
            player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1, 1.4f);
        }
    }

    /** @param power only the one with this power, or all of them if it's null */
    static void removeLabels(World end, Power power) {
        for (TextDisplay text : end.getEntitiesByClass(TextDisplay.class)) {
            String name = text.getPersistentDataContainer().get(LABEL, PersistentDataType.STRING);
            if (name != null && (power == null || name.equals(power.name()))) text.remove();
        }
    }

    // ---------------------------------------------------------------- What they do

    /** @param healsTo how much of its health it can get back */
    void everySecond(EnderDragon dragon, List<Player> players, double healsTo) {
        seconds++;
        endermen.entrySet().removeIf(entry -> {
            if (!(Bukkit.getEntity(entry.getKey()) instanceof Enderman enderman) || !enderman.isValid()) return true;
            if (entry.getValue() > seconds) return false;
            enderman.remove();
            return true;
        });
        if (has(Power.HEALING)) {
            double most = dragon.getAttribute(Attribute.MAX_HEALTH).getValue() * healsTo;
            if (dragon.getHealth() > 1 && dragon.getHealth() < most) dragon.setHealth(Math.min(most, dragon.getHealth() + HEALTH_PER_SECOND * strength()));
        }
        if (players.isEmpty()) return;
        for (Power power : SECONDS.keySet()) {
            if (!has(power)) continue;
            double left = countdowns.merge(power, -strength(), Double::sum);
            if (left > 0) continue;
            countdowns.put(power, (double) SECONDS.get(power));
            use(power, dragon, players);
        }
    }

    private void use(Power power, EnderDragon dragon, List<Player> players) {
        switch (power) {
            case FIRE_RAIN -> players.forEach(player -> dropFire(dragon, player.getLocation()));
            case LIGHTNING -> strike(dragon, pick(players));
            case GUSTS -> blow(players);
            case ENDERMEN -> sendEnderman(pick(players));
            case DARKNESS -> players.forEach(player -> player.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, (int) (100 * strength()), 0)));
            case LIFT -> lift(pick(players));
            default -> {}
        }
    }

    private static Player pick(List<Player> players) {
        return players.get(ThreadLocalRandom.current().nextInt(players.size()));
    }

    private void later(EnderDragon dragon, int ticks, Runnable action) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (dragon.isValid() && !dragon.isDead()) action.run();
        }, ticks);
    }

    private void dropFire(EnderDragon dragon, Location near) {
        Location spot = ground(near);
        World world = spot.getWorld();
        double radius = 2.5;
        for (int tick = 0; tick < 30; tick += 5) later(dragon, tick, () -> circle(spot, radius, Color.RED));
        world.playSound(spot, Sound.ENTITY_BLAZE_SHOOT, 1, 0.6f);
        for (int tick = 20; tick < 30; tick += 2) {
            double height = (30 - tick) * 1.5;
            later(dragon, tick, () -> world.spawnParticle(Particle.FLAME, spot.clone().add(0, height, 0), 25, 0.4, 0.4, 0.4, 0.02));
        }
        later(dragon, 30, () -> {
            world.spawnParticle(Particle.EXPLOSION_EMITTER, spot, 1);
            world.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 1, 1.2f);
            hurtAround(spot, radius, 6 * strength(), dragon);
            world.getNearbyPlayers(spot, radius).stream().filter(gameManager::isPlaying).forEach(player -> player.setFireTicks(60));
        });
    }

    private void strike(EnderDragon dragon, Player player) {
        Location spot = player.getLocation();
        circle(spot, 2, Color.YELLOW);
        spot.getWorld().playSound(spot, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.5f, 2);
        later(dragon, 20, () -> {
            spot.getWorld().strikeLightningEffect(spot);
            hurtAround(spot, 2, 5 * strength(), dragon);
        });
    }

    private void blow(List<Player> players) {
        for (Player player : players) {
            player.playSound(player.getLocation(), Sound.ENTITY_BREEZE_CHARGE, 1, 0.6f);
            player.sendActionBar(Component.text("The wind is picking up!", Power.GUSTS.color()));
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Player player : players) {
                if (!player.isOnline() || !gameManager.isPlaying(player) || player.getWorld().getEnvironment() != World.Environment.THE_END) continue;
                Vector away = player.getLocation().toVector().setY(0);
                away = away.lengthSquared() < 1 ? new Vector(1, 0, 0) : away.normalize();
                double force = 1.1 * strength() * (player.isSneaking() ? 0.4 : 1);
                player.setVelocity(away.multiply(force).setY(0.35));
                player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation().add(0, 1, 0), 30, 1, 0.5, 1, 0.1);
                player.playSound(player.getLocation(), Sound.ENTITY_BREEZE_WIND_BURST, 1, 0.8f);
            }
        }, 30);
    }

    private void sendEnderman(Player player) {
        for (int i = endermen.size(); i < MOST_ENDERMEN; i++) {
            double angle = ThreadLocalRandom.current().nextDouble(2 * Math.PI);
            Location spot = ground(player.getLocation().add(6 * Math.cos(angle), 8, 6 * Math.sin(angle)));
            if (spot.getBlock().getRelative(0, -1, 0).isEmpty()) continue; // Over the void
            Enderman enderman = player.getWorld().spawn(spot, Enderman.class, mob -> mob.setPersistent(false));
            enderman.setTarget(player);
            endermen.put(enderman.getUniqueId(), seconds + ENDERMAN_SECONDS);
        }
    }

    private void lift(Player player) {
        player.sendActionBar(Component.text("The dragon throws you into the air!", Power.LIFT.color()));
        player.setVelocity(new Vector(0, 1.25 + 0.15 * strength(), 0));
        player.playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1, 0.7f);
    }

    private void hurtAround(Location spot, double radius, double damage, EnderDragon dragon) {
        for (Player player : spot.getWorld().getNearbyPlayers(spot, radius + 1)) {
            if (gameManager.isPlaying(player) && player.getLocation().distance(spot) <= radius + 0.5) player.damage(damage, dragon);
        }
    }

    static void circle(Location spot, double radius, Color color) {
        for (int i = 0; i < 20; i++) {
            double angle = Math.PI * 2 * i / 20;
            spot.getWorld().spawnParticle(Particle.DUST, spot.clone().add(radius * Math.cos(angle), 0.15, radius * Math.sin(angle)), 1, 0, 0, 0, 0, new Particle.DustOptions(color, 1.6f), true);
        }
    }

    /** The floor under this spot, or the spot itself if there's nothing below. */
    static Location ground(Location spot) {
        Location floor = spot.clone();
        for (int down = 0; down < 40 && floor.getY() > floor.getWorld().getMinHeight(); down++) {
            if (!floor.getBlock().getRelative(0, -1, 0).isPassable()) {
                floor.setY(floor.getBlockY());
                return floor;
            }
            floor.subtract(0, 1, 0);
        }
        return spot.clone();
    }

    static Location surface(World world, int x, int z) {
        return new Location(world, x + 0.5, world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1, z + 0.5);
    }

    // ---------------------------------------------------------------- Shield, mirror and breath

    void onHurt(EnderDragon dragon, EntityDamageEvent event) {
        if (has(Power.SHIELD)) event.setDamage(event.getDamage() * (1 - Math.min(0.8, SHIELD * strength())));
        if (!has(Power.MIRROR) || !(event instanceof EntityDamageByEntityEvent hit) || !(hit.getDamager() instanceof AbstractArrow arrow) || !(arrow.getShooter() instanceof Player shooter)) return;
        if (++arrows < Math.max(2, Math.round(ARROWS_PER_MIRROR / strength()))) return;
        arrows = 0;
        event.setCancelled(true);
        Location from = arrow.getLocation();
        arrow.remove();
        Vector way = shooter.getEyeLocation().toVector().subtract(from.toVector());
        from.add(way.clone().normalize().multiply(5)); // Or it would hit the dragon right away
        AbstractArrow back = from.getWorld().spawnArrow(from, way.setY(way.getY() + way.length() * 0.06), 2.4f, 0);
        back.setShooter(dragon);
        back.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        back.setDamage(2);
        back.setPersistent(false);
        from.getWorld().playSound(from, Sound.ITEM_SHIELD_BLOCK, 2, 1.4f);
    }

    /** Called for every cloud that the dragon leaves somewhere. */
    void onBreath(AreaEffectCloud cloud) {
        if (!has(Power.DEEP_BREATH)) return;
        cloud.setRadius((float) (cloud.getRadius() * 2));
        cloud.setRadiusPerTick(cloud.getRadiusPerTick() * 2);
        cloud.setDuration((int) (cloud.getDuration() * 1.5 * strength()));
    }

    void removeEndermen() {
        endermen.keySet().stream().map(Bukkit::getEntity).filter(Objects::nonNull).forEach(Entity::remove);
        endermen.clear();
    }
}
