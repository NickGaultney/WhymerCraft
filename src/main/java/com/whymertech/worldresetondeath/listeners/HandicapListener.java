package com.whymertech.worldresetondeath.listeners;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;

import com.whymertech.worldresetondeath.GameManager;

/** Some players take less damage. */
public class HandicapListener implements Listener {

    private final GameManager gameManager;

    public HandicapListener(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        // With 100% less damage they would fall through the void forever
        if (event.getCause() == DamageCause.VOID || event.getCause() == DamageCause.KILL) return;
        if (!(event.getEntity() instanceof Player player) || !gameManager.isPlaying(player)) return;

        int reduction = gameManager.getPlayerHandicap(player).damageReduction();
        if (reduction > 0) event.setDamage(event.getDamage() * (100 - reduction) / 100);
    }
}
