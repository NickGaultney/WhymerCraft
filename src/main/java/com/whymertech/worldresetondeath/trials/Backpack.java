package com.whymertech.worldresetondeath.trials;

import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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

/** More slots for whoever has the backpack. Everyone's own things stay in theirs, also while they're dead. */
final class Backpack implements Listener {

    private static final int SIZE = 18;

    private record Holder(UUID owner) implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null; // Only used to recognise it
        }
    }

    private final TrialRecord record;
    /** The ones that were needed since the run or the server started. */
    private final Map<UUID, Inventory> inventories = new HashMap<>();

    Backpack(TrialRecord record) {
        this.record = record;
    }

    private Inventory inventoryOf(UUID owner) {
        return inventories.computeIfAbsent(owner, uuid -> {
            Inventory inventory = Bukkit.createInventory(new Holder(uuid), SIZE, Component.text("Backpack", NamedTextColor.DARK_AQUA));
            String saved = record.backpack(uuid);
            if (saved != null) inventory.setContents(Arrays.copyOf(ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(saved)), SIZE));
            return inventory;
        });
    }

    void open(Player player) {
        player.openInventory(inventoryOf(player.getUniqueId()));
        player.playSound(player.getLocation(), Sound.ITEM_BUNDLE_INSERT, 1, 0.8f);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder(false) instanceof Holder(UUID owner)) save(owner);
    }

    void save() {
        inventories.keySet().forEach(this::save);
    }

    private void save(UUID owner) {
        Inventory inventory = inventories.get(owner);
        if (inventory == null || !record.isAvailable() || !record.isThisRun()) return;
        LentItems.removeFrom(inventory); // Those belong to a fight
        record.setBackpack(owner, inventory.isEmpty() ? null : Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(inventory.getContents())));
    }

    /** For the next run, which starts with an empty one. */
    void forget() {
        inventories.values().forEach(inventory -> List.copyOf(inventory.getViewers()).forEach(HumanEntity::closeInventory));
        inventories.clear();
    }

    /** For the handicap that saves some of what players have. */
    void count(Map<Material, Integer> total) {
        if (!record.isAvailable() || !record.isThisRun()) return;
        Set<UUID> owners = new HashSet<>(record.backpackOwners());
        owners.addAll(inventories.keySet());
        for (UUID owner : owners) KeptResources.count(inventoryOf(owner), total);
    }
}
