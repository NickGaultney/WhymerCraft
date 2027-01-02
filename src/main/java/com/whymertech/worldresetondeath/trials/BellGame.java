package com.whymertech.worldresetondeath.trials;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Raider;
import org.bukkit.entity.Villager;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.BlockVector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Keeping villagers alive while illagers come for them. */
final class BellGame extends WavesGame {

    private static final List<List<EntityType>> WAVES = List.of(
        List.of(EntityType.PILLAGER, EntityType.PILLAGER, EntityType.VINDICATOR),
        List.of(EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.PILLAGER),
        List.of(EntityType.VINDICATOR, EntityType.VINDICATOR, EntityType.WITCH, EntityType.PILLAGER),
        List.of(EntityType.RAVAGER, EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.PILLAGER),
        List.of(EntityType.EVOKER, EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.PILLAGER));
    private static final int[][] SPOTS = {{2, 0}, {-2, 2}, {-2, -2}};
    private static final double VILLAGER_HEALTH = 80;
    private static final double MOST_DAMAGE = 5;
    /** How many of them, out of 1. */
    private static final double AFTER_VILLAGERS = 0.6;
    private static final int SECONDS_DISTRACTED = 3;

    private final List<Villager> villagers = new ArrayList<>();
    private final Set<Mob> afterVillagers = new HashSet<>();
    private int seconds;

    BellGame(Plugin plugin, GameManager gameManager, Trial trial, TrialPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome, WAVES);
    }

    static Map<BlockVector, Material> bell() {
        return Map.of(new BlockVector(0, 1, 2), Material.BELL);
    }

    @Override
    protected void onStart(List<Player> players) {
        villagers.clear();
        afterVillagers.clear();
        for (int[] spot : SPOTS) {
            villagers.add(addGuest(place.center().getLocation().add(spot[0] + 0.5, 1, spot[1] + 0.5), Villager.class, villager -> {
                setBase(villager, Attribute.MAX_HEALTH, VILLAGER_HEALTH);
                villager.setHealth(VILLAGER_HEALTH);
                setBase(villager, Attribute.MOVEMENT_SPEED, 0);
                setBase(villager, Attribute.KNOCKBACK_RESISTANCE, 1);
                villager.setCanPickupItems(false);
            }));
        }
        world().playSound(place.center().getLocation(), Sound.BLOCK_BELL_USE, 2, 1);
        super.onStart(players);
    }

    private List<Villager> alive() {
        return villagers.stream().filter(villager -> villager.isValid() && !villager.isDead()).toList();
    }

    @Override
    protected void onArrival(Mob monster, int wave, boolean isLast) {
        if (monster instanceof Raider raider) raider.setCanJoinRaid(false);
        if (ThreadLocalRandom.current().nextDouble() < AFTER_VILLAGERS) afterVillagers.add(monster);
    }

    /** On their own, they'd always go for the players first. Hitting one distracts it for a moment. */
    private void remindOfVillagers() {
        afterVillagers.removeIf(monster -> !monster.isValid());
        List<Villager> alive = alive();
        if (alive.isEmpty()) return;
        // There's always at least one, or the villagers would be safe
        if (afterVillagers.isEmpty()) monsters.stream().filter(Mob::isValid).findAny().ifPresent(afterVillagers::add);
        for (Mob monster : afterVillagers) {
            if (!(monster.getTarget() instanceof Villager)) sendAfter(monster, alive.get(ThreadLocalRandom.current().nextInt(alive.size())));
        }
    }

    @Override
    protected boolean isGoodTarget(LivingEntity target) {
        return super.isGoodTarget(target) || target instanceof Villager villager && alive().contains(villager);
    }

    @Override
    protected void onSecond() {
        for (Villager villager : alive()) {
            villager.customName(Component.text((int) Math.ceil(villager.getHealth()) + " / " + (int) VILLAGER_HEALTH, NamedTextColor.GREEN));
            villager.setCustomNameVisible(true);
        }
        if (alive().isEmpty()) {
            tellFighters(Component.text("All the villagers are dead.", NamedTextColor.RED));
            lose();
            return;
        }
        if (++seconds % SECONDS_DISTRACTED == 0) remindOfVillagers();
        super.onSecond();
    }

    @Override
    void onGuestHurt(Entity guest, EntityDamageEvent event) {
        if (!(event.getDamageSource().getCausingEntity() instanceof Mob)) event.setCancelled(true);
        else if (event.getDamage() > MOST_DAMAGE) event.setDamage(MOST_DAMAGE); // An axe would only need a few hits
    }

    /** At the walls, so that there is time to stop them. */
    @Override
    protected Location spotFor(EntityType type) {
        List<Location> far = place.spawnSpots().stream().filter(this::fits).filter(spot -> spot.distance(place.center().getLocation()) > 8).toList();
        return far.isEmpty() ? findSpawn() : far.get(ThreadLocalRandom.current().nextInt(far.size()));
    }

    @Override
    void onGuestDeath(Entity guest) {
        tellFighters(Component.text("A villager is dead. " + alive().size() + " left.", NamedTextColor.RED));
    }

    @Override
    protected String status() {
        return ", " + alive().size() + " of " + SPOTS.length + " villagers alive";
    }
}
