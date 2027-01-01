package com.whymertech.worldresetondeath.listeners;

import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.roles.Role;

/** Some roles hit weaker than others. */
public class MeleeDamageListener implements Listener {

    private final GameManager gameManager;

    public MeleeDamageListener(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public static boolean isMelee(EntityDamageByEntityEvent event) {
        if (isMagic(event)) return false;
        return event.getCause() == DamageCause.ENTITY_ATTACK || event.getCause() == DamageCause.ENTITY_SWEEP_ATTACK;
    }

    /** Drinking a Harming potion has the same cause as hitting yourself, so the cause alone isn't enough. */
    public static boolean isMagic(EntityDamageEvent event) {
        DamageType type = event.getDamageSource().getDamageType();
        return type == DamageType.MAGIC || type == DamageType.INDIRECT_MAGIC;
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || !isMelee(event)) return;
        Role role = gameManager.getRole(player);
        if (role != null) event.setDamage(event.getDamage() * role.meleeDamage());
    }
}
