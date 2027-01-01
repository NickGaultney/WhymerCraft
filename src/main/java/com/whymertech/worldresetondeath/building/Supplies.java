package com.whymertech.worldresetondeath.building;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BlockStateMeta;

/** Finds blocks for the wand: in the player's inventory, in shulker boxes they carry, and in ones nearby. */
public final class Supplies {

    private static final int RANGE = 16;

    private Supplies() {}

    /** Renamed items and so on are special to someone, so those are never used. */
    private static boolean isUsable(ItemStack item) {
        return item != null && !item.isEmpty() && item.getType().isItem() && (!item.hasItemMeta() || LentItems.isLent(item));
    }

    private static List<Integer> slots(PlayerInventory inventory) {
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < inventory.getStorageContents().length; slot++) slots.add(slot);
        slots.add(40); // The other hand
        return slots;
    }

    private static boolean isShulkerBox(ItemStack item) {
        return item != null && item.getAmount() == 1 && Tag.SHULKER_BOXES.isTagged(item.getType());
    }

    /** Leaves out boxes someone is looking into, because changing those under their hands could duplicate items. */
    private static List<Inventory> nearbyBoxes(Player player) {
        List<Inventory> boxes = new ArrayList<>();
        Location here = player.getLocation();
        World world = here.getWorld();
        for (int x = here.getBlockX() - RANGE >> 4; x <= here.getBlockX() + RANGE >> 4; x++) {
            for (int z = here.getBlockZ() - RANGE >> 4; z <= here.getBlockZ() + RANGE >> 4; z++) {
                if (!world.isChunkLoaded(x, z)) continue;
                for (BlockState state : world.getChunkAt(x, z).getTileEntities(block -> Tag.SHULKER_BOXES.isTagged(block.getType()), false)) {
                    if (state instanceof ShulkerBox box && state.getLocation().add(0.5, 0.5, 0.5).distanceSquared(here) <= RANGE * RANGE && box.getInventory().getViewers().isEmpty()) {
                        boxes.add(box.getInventory());
                    }
                }
            }
        }
        return boxes;
    }

    /** Everything the wand could use right now. */
    public static Map<Material, Integer> count(Player player) {
        Map<Material, Integer> counts = new HashMap<>();
        PlayerInventory inventory = player.getInventory();
        for (int slot : slots(inventory)) {
            ItemStack item = inventory.getItem(slot);
            if (isShulkerBox(item) && item.getItemMeta() instanceof BlockStateMeta meta && meta.getBlockState() instanceof ShulkerBox box) count(box.getInventory().getContents(), counts);
            else if (isUsable(item)) counts.merge(item.getType(), item.getAmount(), Integer::sum);
        }
        nearbyBoxes(player).forEach(box -> count(box.getContents(), counts));
        return counts;
    }

    private static void count(ItemStack[] items, Map<Material, Integer> counts) {
        for (ItemStack item : items) {
            if (isUsable(item)) counts.merge(item.getType(), item.getAmount(), Integer::sum);
        }
    }

    /**
     * Takes items out. If there are too few, it leaves all of them.
     *
     * @return what was taken, marked as lent if it was, or null if there isn't enough
     */
    public static ItemStack take(Player player, Material type, int amount) {
        if (amount > 1 && count(player).getOrDefault(type, 0) < amount) return null;
        int left = amount - take(player, type, amount, true); // Nobody has to use their own blocks first
        boolean lent = left < amount;
        if (left > 0) left -= take(player, type, left, false);
        if (left > 0) return null; // Only possible for a single item, so nothing was taken
        ItemStack taken = new ItemStack(type, Math.min(amount, 99));
        return lent ? LentItems.mark(taken) : taken;
    }

    /** Returns how many it found. */
    private static int take(Player player, Material type, int amount, boolean lent) {
        PlayerInventory inventory = player.getInventory();
        int left = amount;
        for (int slot : slots(inventory)) {
            if (left == 0) return amount;
            left -= takeFrom(inventory, slot, type, left, lent);
        }
        for (int slot : slots(inventory)) {
            if (left == 0) return amount;
            ItemStack item = inventory.getItem(slot);
            if (!isShulkerBox(item) || !(item.getItemMeta() instanceof BlockStateMeta meta) || !(meta.getBlockState() instanceof ShulkerBox box)) continue;
            int taken = takeFrom(box.getInventory(), type, left, lent);
            if (taken == 0) continue;
            left -= taken;
            meta.setBlockState(box);
            item.setItemMeta(meta);
            inventory.setItem(slot, item);
        }
        if (left == 0) return amount;
        for (Inventory box : nearbyBoxes(player)) left -= takeFrom(box, type, left, lent);
        return amount - left;
    }

    private static int takeFrom(Inventory inventory, Material type, int most, boolean lent) {
        int taken = 0;
        for (int slot = 0; slot < inventory.getSize() && taken < most; slot++) taken += takeFrom(inventory, slot, type, most - taken, lent);
        return taken;
    }

    private static int takeFrom(Inventory inventory, int slot, Material type, int most, boolean lent) {
        ItemStack item = inventory.getItem(slot);
        if (!isUsable(item) || item.getType() != type || LentItems.isLent(item) != lent) return 0;
        int taken = Math.min(most, item.getAmount());
        inventory.setItem(slot, item.getAmount() == taken ? null : item.asQuantity(item.getAmount() - taken));
        return taken;
    }

    public static void give(Player player, Material type, int amount, boolean lent) {
        while (amount > 0) {
            ItemStack stack = new ItemStack(type, Math.min(amount, type.getMaxStackSize()));
            amount -= stack.getAmount();
            if (lent) LentItems.mark(stack);
            player.getInventory().addItem(stack).values().forEach(rest -> player.getWorld().dropItem(player.getLocation(), rest));
        }
    }
}
