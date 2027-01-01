package com.whymertech.worldresetondeath.building;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import com.whymertech.worldresetondeath.Plugin;

/** One row with a slot for each blueprint: click an empty one to save, a full one to build it. */
class SavedBuildMenu implements Listener {

    private static final int MOST_LINES = 18;
    private static final long CONFIRM_MILLIS = 5000;

    private static class Menu implements InventoryHolder {
        private final Inventory inventory = Bukkit.createInventory(this, SavedBuilds.SLOTS, Component.text("Blueprints"));
        private int deleting = -1;
        private long deletingUntil;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final Plugin plugin;
    private final BuildingWand wand;
    private final SavedBuilds builds;

    SavedBuildMenu(Plugin plugin, BuildingWand wand, SavedBuilds builds) {
        this.plugin = plugin;
        this.wand = wand;
        this.builds = builds;
    }

    void open(Player player) {
        Menu menu = new Menu();
        fill(player, menu);
        player.openInventory(menu.inventory);
    }

    private void fill(Player player, Menu menu) {
        Map<Material, Integer> have = Supplies.count(player);
        for (int slot = 0; slot < SavedBuilds.SLOTS; slot++) {
            SavedBuild build = builds.of(player)[slot];
            menu.inventory.setItem(slot, build == null
                ? icon(Material.LIGHT_BLUE_STAINED_GLASS_PANE, "Empty", List.of(line("Mark two corners around a build,", NamedTextColor.GRAY), line("then click here to save it", NamedTextColor.GRAY)))
                : icon(Material.FILLED_MAP, build.name(), describe(build, slot, have)));
        }
    }

    private static List<Component> describe(SavedBuild build, int slot, Map<Material, Integer> have) {
        List<Component> lines = new ArrayList<>();
        lines.add(line(build.width() + " x " + build.depth() + ", " + build.height() + " high", NamedTextColor.GRAY));
        // What's missing comes first, because there may be too many to show them all
        List<Map.Entry<Material, Integer>> needed = build.cost().entrySet().stream()
            .sorted(Comparator.comparing((Map.Entry<Material, Integer> entry) -> have.getOrDefault(entry.getKey(), 0) >= entry.getValue())
                .thenComparing(Map.Entry.comparingByValue(Comparator.reverseOrder()))).toList();
        for (Map.Entry<Material, Integer> entry : needed.subList(0, Math.min(MOST_LINES, needed.size()))) {
            int has = have.getOrDefault(entry.getKey(), 0);
            lines.add(line(BuildBlocks.nameOf(entry.getKey()) + ": " + has + " / " + entry.getValue(), has >= entry.getValue() ? NamedTextColor.GREEN : NamedTextColor.RED));
        }
        if (needed.size() > MOST_LINES) lines.add(line("and " + (needed.size() - MOST_LINES) + " more kinds", NamedTextColor.GRAY));
        lines.add(line("Click to build it", NamedTextColor.YELLOW));
        lines.add(line("Shift-click to delete it", NamedTextColor.DARK_GRAY));
        lines.add(line("/blueprint rename " + (slot + 1) + " <name>", NamedTextColor.DARK_GRAY));
        return lines;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack icon(Material material, String name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(line(name, NamedTextColor.GOLD));
            meta.lore(lore);
        });
        return item;
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder(false) instanceof Menu) event.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof Menu menu)) return;
        event.setCancelled(true);
        if (!menu.inventory.equals(event.getClickedInventory()) || !(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getSlot();
        SavedBuild build = builds.of(player)[slot];

        if (build == null) {
            wand.save(player, slot);
            fill(player, menu);
        } else if (event.isShiftClick()) {
            if (menu.deleting == slot && System.currentTimeMillis() < menu.deletingUntil) {
                menu.deleting = -1;
                if (builds.set(player, slot, null)) wand.onDeleted(player, slot);
                fill(player, menu);
            } else {
                menu.deleting = slot;
                menu.deletingUntil = System.currentTimeMillis() + CONFIRM_MILLIS;
                fill(player, menu);
                menu.inventory.setItem(slot, icon(Material.BARRIER, build.name(), List.of(line("Shift-click again to delete it for good", NamedTextColor.RED))));
            }
        } else {
            wand.pick(player, slot);
            Bukkit.getScheduler().runTask(plugin, () -> player.closeInventory()); // Not allowed during the click itself
        }
    }
}
