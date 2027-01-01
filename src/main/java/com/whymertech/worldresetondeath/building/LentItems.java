package com.whymertech.worldresetondeath.building;

import org.bukkit.NamespacedKey;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.listeners.CraftingListener;

/** Items that players only get for the length of a fight. They're marked, so that all of them can be taken back. */
public final class LentItems {

    private static final NamespacedKey LENT = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "lent");

    private LentItems() {}

    public static ItemStack mark(ItemStack item) {
        item.editMeta(meta -> meta.getPersistentDataContainer().set(LENT, PersistentDataType.BOOLEAN, true));
        return CraftingListener.setUncraftable(Plugin.getPlugin(Plugin.class), item);
    }

    public static boolean isLent(ItemStack item) {
        return item != null && !item.isEmpty() && item.getPersistentDataContainer().has(LENT);
    }

    public static void takeBack(Player player) {
        player.closeInventory(); // Puts what's on the cursor or in the crafting grid back first
        removeFrom(player.getInventory());
        removeFrom(player.getEnderChest());
    }

    public static void removeFrom(Inventory inventory) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.isEmpty()) continue;
            if (isLent(item)) inventory.setItem(slot, null);
            else if (removeFromInside(item)) inventory.setItem(slot, item);
        }
    }

    /** For shulker boxes and bundles. Returns whether there was anything in it. */
    public static boolean removeFromInside(ItemStack item) {
        if (!item.hasItemMeta()) return false;
        if (item.getItemMeta() instanceof BlockStateMeta meta && meta.hasBlockState() && meta.getBlockState() instanceof Container container) {
            boolean found = false;
            for (ItemStack inside : container.getInventory().getContents()) {
                if (inside != null && (isLent(inside) || removeFromInside(inside.clone()))) found = true;
            }
            if (!found) return false;
            removeFrom(container.getInventory());
            meta.setBlockState(container);
            item.setItemMeta(meta);
            return true;
        }
        if (item.getItemMeta() instanceof BundleMeta meta && meta.getItems().stream().anyMatch(LentItems::isLent)) {
            meta.setItems(meta.getItems().stream().filter(inside -> !isLent(inside)).toList());
            item.setItemMeta(meta);
            return true;
        }
        return false;
    }
}
