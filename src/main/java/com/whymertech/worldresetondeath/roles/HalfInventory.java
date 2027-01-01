package com.whymertech.worldresetondeath.roles;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/** Takes up the bottom two rows of a player's inventory with items that can't be moved. */
public class HalfInventory implements Listener {

    private static final String LOCKED = "locked_slot";
    private static final int FIRST_LOCKED_SLOT = 18;
    private static final int LAST_LOCKED_SLOT = 35;

    public static void lock(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = FIRST_LOCKED_SLOT; slot <= LAST_LOCKED_SLOT; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.isEmpty()) {
                inventory.setItem(slot, GenericRole.createRoleItem(Material.BARRIER, LOCKED, "Locked"));
            }
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (GenericRole.isRoleItem(event.getCurrentItem(), LOCKED) || GenericRole.isRoleItem(event.getCursor(), LOCKED)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (GenericRole.isRoleItem(event.getItemDrop().getItemStack(), LOCKED)) {
            event.setCancelled(true);
        }
    }
}
