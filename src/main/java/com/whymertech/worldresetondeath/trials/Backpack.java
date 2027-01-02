package com.whymertech.worldresetondeath.trials;

import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import com.whymertech.worldresetondeath.building.LentItems;
import com.whymertech.worldresetondeath.worlds.KeptResources;

/** More slots for whoever has the backpack. What's in it stays in it when someone else takes it over. */
final class Backpack implements Listener {

    private static final int SIZE = 18;

    private record Holder() implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null; // Only used to recognise it
        }
    }

    private final TrialRecord record;
    /** Null until someone needs it in this run. */
    private Inventory inventory;

    Backpack(TrialRecord record) {
        this.record = record;
    }

    private Inventory inventory() {
        if (inventory != null) return inventory;
        inventory = Bukkit.createInventory(new Holder(), SIZE, Component.text("Backpack", NamedTextColor.DARK_AQUA));
        String saved = record.backpack();
        if (saved != null) inventory.setContents(Arrays.copyOf(ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(saved)), SIZE));
        return inventory;
    }

    void open(Player player) {
        player.openInventory(inventory());
        player.playSound(player.getLocation(), Sound.ITEM_BUNDLE_INSERT, 1, 0.8f);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder(false) instanceof Holder) save();
    }

    void save() {
        if (inventory == null || !record.isThisRun()) return;
        LentItems.removeFrom(inventory); // Those belong to a fight
        record.setBackpack(inventory.isEmpty() ? null : Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(inventory.getContents())));
    }

    /** For the next run, which starts with an empty one. */
    void forget() {
        if (inventory != null) List.copyOf(inventory.getViewers()).forEach(HumanEntity::closeInventory);
        inventory = null;
    }

    /** For the handicap that saves some of what players have. */
    void count(Map<Material, Integer> total) {
        if (record.isAvailable() && record.isThisRun()) KeptResources.count(inventory(), total);
    }
}
