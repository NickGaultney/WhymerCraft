package com.whymertech.worldresetondeath.trials;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Everyone has the same health, all the time. Someone who's alone shares it with a golem. */
final class ChainedGame extends WavesGame {

    private static final List<List<EntityType>> WAVES = List.of(
        List.of(EntityType.ZOMBIE, EntityType.ZOMBIE, EntityType.ZOMBIE),
        List.of(EntityType.HUSK, EntityType.SPIDER, EntityType.HUSK, EntityType.SPIDER),
        List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.HUSK, EntityType.SKELETON),
        List.of(EntityType.VINDICATOR, EntityType.STRAY, EntityType.HUSK, EntityType.HUSK, EntityType.SPIDER));
    private static final double CHAIN = 7;

    /** What's left of the health they share, from 0 to 1. */
    private double health;
    /** What everyone had after the last time that it was made equal. */
    private final Map<UUID, Double> last = new HashMap<>();
    private final Map<UUID, Double> healthBefore = new HashMap<>();
    private IronGolem golem;
    private boolean broken;

    ChainedGame(Plugin plugin, GameManager gameManager, Trial trial, TrialPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome, WAVES);
    }

    private static double max(LivingEntity entity) {
        return entity.getAttribute(Attribute.MAX_HEALTH).getValue();
    }

    @Override
    protected void onStart(List<Player> players) {
        last.clear();
        broken = false;
        golem = null;
        healthBefore.clear();
        players.forEach(player -> healthBefore.put(player.getUniqueId(), player.getHealth()));
        health = players.stream().mapToDouble(player -> player.getHealth() / max(player)).average().orElse(1);
        if (players.size() == 1) {
            Player alone = players.getFirst();
            golem = addGuest(alone.getLocation(), IronGolem.class, entity -> {
                entity.setPlayerCreated(true);
                entity.customName(Component.text("Your other half", NamedTextColor.GOLD));
            });
            alone.sendMessage(Component.text("You're chained to this golem. It fights along, but what hurts it also hurts you.", NamedTextColor.GOLD));
        }
        makeEqual(players);
        super.onStart(players);
    }

    private void makeEqual(List<Player> players) {
        for (Player player : players) setHealth(player);
        if (golem != null && golem.isValid()) setHealth(golem);
    }

    private void setHealth(LivingEntity entity) {
        // Nobody dies from this. Only a real hit ends it
        entity.setHealth(Math.clamp(health * max(entity), 1, max(entity)));
        last.put(entity.getUniqueId(), entity.getHealth());
    }

    /** With more players there's more to share, but also more that can go wrong. */
    private double change(LivingEntity entity) {
        return (entity.getHealth() - last.getOrDefault(entity.getUniqueId(), entity.getHealth())) / max(entity) / playerFactor();
    }

    @Override
    void onTick() {
        if (!isFighting()) return;
        List<Player> players = onlineFighters().stream().filter(gameManager::canUseAbilities).toList();
        double change = players.stream().mapToDouble(this::change).sum();
        if (golem != null && golem.isValid()) {
            change += change(golem);
            pull(players);
        }
        if (Math.abs(change) < 0.0001) return;
        health = Math.clamp(health + change, 0, 1);
        if (health <= 0) breakChain("You've run out of health together.");
        else makeEqual(players);
    }

    private void pull(List<Player> players) {
        if (players.isEmpty()) return;
        Player player = players.getFirst();
        Location from = player.getLocation().add(0, 1, 0);
        Vector chain = golem.getLocation().add(0, 1.3, 0).subtract(from).toVector();
        for (double at = 0.1; at < 1 && golem.getTicksLived() % 4 == 0; at += 0.1) {
            world().spawnParticle(Particle.CRIT, from.clone().add(chain.clone().multiply(at)), 1, 0, 0, 0, 0);
        }
        if (chain.length() > 2 * CHAIN) golem.teleport(player.getLocation());
        else if (chain.length() > CHAIN) golem.setVelocity(chain.normalize().multiply(-0.5).setY(0.1));
    }

    private void breakChain(String why) {
        if (broken) return;
        broken = true;
        tellFighters(Component.text("The chain is broken. " + why, NamedTextColor.RED));
        // Like after dying. They'd be back outside with almost nothing left
        for (Player player : onlineFighters()) {
            player.setHealth(Math.clamp(healthBefore.getOrDefault(player.getUniqueId(), 0.0), player.getHealth(), max(player)));
        }
        lose();
    }

    /** One of them is enough to lose it for everyone. */
    @Override
    public double defeat(Player player) {
        double left = super.defeat(player);
        if (isFighting()) breakChain(player.getName() + " was defeated.");
        return left;
    }

    /** The golem would have it too easy otherwise. */
    @Override
    protected LivingEntity pickTarget() {
        return golem != null && golem.isValid() && ThreadLocalRandom.current().nextInt(3) == 0 ? golem : pickFighter();
    }

    @Override
    protected boolean isGoodTarget(LivingEntity target) {
        return super.isGoodTarget(target) || target != null && target.equals(golem);
    }

    @Override
    void onGuestHurt(Entity guest, EntityDamageEvent event) {
        if (event.getDamageSource().getCausingEntity() instanceof Player) event.setCancelled(true);
    }

    @Override
    void onGuestDeath(Entity guest) {
        if (isFighting()) breakChain("Your golem was defeated.");
    }

    @Override
    protected String status() {
        return ", " + Math.round(health * 100) + "% health";
    }
}
