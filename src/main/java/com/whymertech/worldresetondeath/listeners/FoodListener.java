package com.whymertech.worldresetondeath.listeners;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.roles.Role;

/** Stops players from eating food that isn't on their role's diet. Potions and milk are always fine. */
public class FoodListener implements Listener {

    private final GameManager gameManager;

    public FoodListener(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onEat(PlayerItemConsumeEvent event) {
        Material food = event.getItem().getType();
        if (food.isEdible() && !canEat(event.getPlayer(), food)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onEatCake(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Material block = event.getClickedBlock().getType();
        if ((block == Material.CAKE || Tag.CANDLE_CAKES.isTagged(block)) && !canEat(event.getPlayer(), Material.CAKE)) {
            event.setCancelled(true);
        }
    }

    private boolean canEat(Player player, Material food) {
        Role role = gameManager.getRole(player);
        if (role == null || role.canEat(food)) return true;

        player.sendActionBar(Component.text("A " + role.name() + " can't eat that", NamedTextColor.RED));
        return false;
    }
}
