package com.whymertech.worldresetondeath.duelists;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import com.whymertech.worldresetondeath.building.LentItems;
import com.whymertech.worldresetondeath.trials.Relic;

/** What a player can lose in a duel. */
enum Stake {
    IRON("4 iron ingots", Material.IRON_INGOT, 4, Set.of(Material.IRON_INGOT)),
    MEAT("8 cooked meat", Material.COOKED_BEEF, 8,
        Set.of(Material.COOKED_BEEF, Material.COOKED_PORKCHOP, Material.COOKED_MUTTON, Material.COOKED_CHICKEN, Material.COOKED_RABBIT));

    private final String title;
    private final Material icon;
    private final int count;
    private final Set<Material> types;

    Stake(String title, Material icon, int count, Set<Material> types) {
        this.title = title;
        this.icon = icon;
        this.count = count;
        this.types = types;
    }

    String title() {
        return title;
    }

    Material icon() {
        return icon;
    }

    private boolean accepts(ItemStack item) {
        return item != null && !item.isEmpty() && types.contains(item.getType()) && !LentItems.isLent(item) && !Relic.isRelic(item);
    }

    boolean isCarriedBy(PlayerInventory inventory) {
        int found = 0;
        for (ItemStack item : inventory.getContents()) {
            if (accepts(item)) found += item.getAmount();
        }
        return found >= count;
    }

    /** Takes it from someone who {@link #isCarriedBy has enough}, and returns exactly what was taken. */
    List<ItemStack> takeFrom(PlayerInventory inventory) {
        List<ItemStack> taken = new ArrayList<>();
        int left = count;
        for (int slot = 0; slot < inventory.getSize() && left > 0; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (!accepts(item)) continue;
            int amount = Math.min(left, item.getAmount());
            taken.add(item.asQuantity(amount));
            inventory.setItem(slot, amount == item.getAmount() ? null : item.asQuantity(item.getAmount() - amount));
            left -= amount;
        }
        return taken;
    }
}
