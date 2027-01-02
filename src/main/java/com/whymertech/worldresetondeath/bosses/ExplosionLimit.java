package com.whymertech.worldresetondeath.bosses;

import org.bukkit.Bukkit;
import org.bukkit.damage.DamageType;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.tag.DamageTypeTags;

/**
 * Keeps beds, respawn anchors and TNT from skipping a fight. A dragon is hit once for every part of it that's near an
 * explosion, so all of that counts together.
 */
final class ExplosionLimit {

    /** How much of a boss's health a single one can take. */
    private static final double MOST = 0.05;

    private int tick = -1;
    private double taken;

    void apply(EntityDamageEvent event, double maxHealth) {
        DamageType type = event.getDamageSource().getDamageType();
        if (!DamageTypeTags.IS_EXPLOSION.isTagged(type) || type == DamageType.FIREWORKS) return;
        if (tick != Bukkit.getCurrentTick()) taken = 0;
        tick = Bukkit.getCurrentTick();
        double left = maxHealth * MOST - taken;
        if (left <= 0) {
            event.setCancelled(true);
            return;
        }
        if (event.getFinalDamage() > left) event.setDamage(event.getDamage() * left / event.getFinalDamage());
        taken += event.getFinalDamage();
    }
}
