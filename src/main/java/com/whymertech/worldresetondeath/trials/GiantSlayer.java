package com.whymertech.worldresetondeath.trials;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;

/** The bigger they are, the harder it hits. */
final class GiantSlayer implements Listener {

    private static final double PART_OF_HEALTH = 0.03;
    private static final double MOST_EXTRA = 8;

    private final Relics relics;
    /** How far the sword of the one who's attacking was charged. By the time something is hurt, that has started over. */
    private float charge;

    GiantSlayer(Relics relics) {
        this.relics = relics;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwing(PrePlayerAttackEntityEvent event) {
        charge = event.getPlayer().getAttackCooldown();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != DamageCause.ENTITY_ATTACK || !(event.getDamager() instanceof Player player)) return;
        if (!(event.getEntity() instanceof LivingEntity victim) || !(victim instanceof Enemy) || !relics.isHolding(player, Relic.GIANT_SLAYER)) return;
        // Clicking fast does as little good as with any other sword
        event.setDamage(event.getDamage() + extraDamage(victim.getAttribute(Attribute.MAX_HEALTH).getValue()) * charge);
    }

    static double extraDamage(double maxHealth) {
        return Math.min(MOST_EXTRA, maxHealth * PART_OF_HEALTH);
    }
}
