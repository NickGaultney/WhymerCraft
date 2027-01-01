package com.whymertech.worldresetondeath.listeners;

import org.bukkit.event.Listener;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.google.common.collect.ImmutableMultimap;
import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.roles.GenericRole;
import com.whymertech.worldresetondeath.roles.Role;

public class LobbyItemListener implements Listener {

    private static final int LORE_WIDTH = 45;

    private final GameManager gameManager;

    public LobbyItemListener(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    private record MenuRole(Material icon, ChatColor color, String name) {}

    /** What the menu shows, in order. Every icon is different, because that's how a click is recognised. */
    private static final List<MenuRole> MENU_ROLES = List.of(
        new MenuRole(Material.WOODEN_SWORD, ChatColor.RED, "Rogue"),
        new MenuRole(Material.DIAMOND_PICKAXE, ChatColor.GREEN, "Miner"),
        new MenuRole(Material.IRON_CHESTPLATE, ChatColor.BLUE, "Adventurer"),
        new MenuRole(Material.DIAMOND_HOE, ChatColor.GOLD, "Farmer"),
        new MenuRole(Material.BOW, ChatColor.RED, "Archer"),
        new MenuRole(Material.TRIDENT, ChatColor.GREEN, "Drowned"),
        new MenuRole(Material.ANVIL, ChatColor.BLUE, "Blacksmith"),
        new MenuRole(Material.ENCHANTING_TABLE, ChatColor.GOLD, "Enchanter"),
        new MenuRole(Material.ELYTRA, ChatColor.RED, "The Hat"),
        new MenuRole(Material.ZOMBIE_HEAD, ChatColor.GREEN, "Undead"),
        new MenuRole(Material.FISHING_ROD, ChatColor.BLUE, "Fisherman"),
        new MenuRole(Material.IRON_SWORD, ChatColor.GOLD, "Barbarian"),
        new MenuRole(Material.BREWING_STAND, ChatColor.RED, "Mad Scientist"),
        new MenuRole(Material.BLAZE_ROD, ChatColor.GREEN, "Blood Medic"),
        new MenuRole(Material.FEATHER, ChatColor.BLUE, "Scout"),
        new MenuRole(Material.DIAMOND_AXE, ChatColor.GOLD, "Trail Blazer"),
        new MenuRole(Material.EGG, ChatColor.RED, "Trapper"),
        new MenuRole(Material.PUMPKIN_PIE, ChatColor.GREEN, "Glutton"));
    private static final MenuRole RANDOM = new MenuRole(Material.NETHER_STAR, ChatColor.LIGHT_PURPLE, "Random");

    private static final String SELECTOR_TITLE = ChatColor.DARK_PURPLE + "Select Your Role";
    private static final String INFO_TITLE = ChatColor.DARK_PURPLE + "Role Info";

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = event.getView().getTitle();
        if (title.equals(SELECTOR_TITLE) || title.equals(INFO_TITLE)) {
            handleMenuClick(event);
        }
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItem();

        if (item != null && item.getType() == Material.ENDER_EYE) {
            ItemMeta meta = item.getItemMeta();

            if (meta != null) {
                NamespacedKey key = new NamespacedKey("worldresetondeath", "unique_eye");

                // Check if the item has the unique key
                if (meta.getPersistentDataContainer().has(key, PersistentDataType.STRING)) {
                    // Open the menu if the Eye of Ender is the unique one
                    openRoleSelectorMenu(player);
                    event.setCancelled(true);
                }
            }
        }
    }

    public void openRoleSelectorMenu(Player player) {
        openMenu(player, SELECTOR_TITLE, createMenuItem(Material.LECTERN, ChatColor.WHITE + "Role Info"));
    }

    public void openRoleInfoMenu(Player player) {
        openMenu(player, INFO_TITLE, createMenuItem(Material.ENDER_PEARL, ChatColor.WHITE + "Role Selector"));
    }

    private void openMenu(Player player, String title, ItemStack switchButton) {
        Inventory menu = Bukkit.createInventory(null, 54, title);
        for (int i = 0; i < MENU_ROLES.size(); i++) {
            menu.setItem(10 + i / 7 * 9 + i % 7, createRoleItem(player, MENU_ROLES.get(i))); // Rows of 7, with a border
        }
        menu.setItem(45, switchButton);
        if (title.equals(SELECTOR_TITLE)) {
            menu.setItem(49, createMenuItem(RANDOM.icon(), RANDOM.color() + RANDOM.name()));
        }
        player.openInventory(menu);
    }

    /** A role's icon, which explains the role when the player points at it. */
    private ItemStack createRoleItem(Player player, MenuRole menuRole) {
        Role role = gameManager.getRoleFromName(player, menuRole.name());
        List<String> lore = new ArrayList<>();
        role.pros().forEach(pro -> wrap(ChatColor.GREEN, "+ ", pro, lore));
        role.cons().forEach(con -> wrap(ChatColor.RED, "- ", con, lore));

        ItemStack item = createMenuItem(menuRole.icon(), menuRole.color() + menuRole.name());
        item.editMeta(meta -> {
            meta.setLore(lore);
            // The icon's own damage and armor numbers have nothing to do with the role
            meta.setAttributeModifiers(ImmutableMultimap.of());
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        });
        return item;
    }

    /** The game doesn't wrap long lines on items. */
    private static void wrap(ChatColor color, String bullet, String text, List<String> lines) {
        StringBuilder line = new StringBuilder(bullet);
        for (String word : text.strip().split(" ")) {
            if (line.length() + word.length() > LORE_WIDTH) {
                lines.add(color + line.toString());
                line = new StringBuilder("  ");
            }
            line.append(word).append(' ');
        }
        lines.add(color + line.toString());
    }

    private ItemStack createMenuItem(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            item.setItemMeta(meta);
        }
        return item;
    }

    private void handleMenuClick(InventoryClickEvent event) {
        event.setCancelled(true); // Prevent taking the item
        if (!event.getView().getTopInventory().equals(event.getClickedInventory())) return;

        Player player = (Player) event.getWhoClicked();
        ItemStack clickedItem = event.getCurrentItem();
        if (clickedItem == null) return;

        switch (clickedItem.getType()) {
            case AIR -> {}
            case LECTERN -> openRoleInfoMenu(player);
            case ENDER_PEARL -> openRoleSelectorMenu(player);
            default -> {
                if (event.getView().getTitle().equals(INFO_TITLE)) {
                    // Only reading about it, so this doesn't pick the role
                    MENU_ROLES.stream().filter(role -> role.icon() == clickedItem.getType()).findFirst()
                        .ifPresent(role -> GenericRole.describe(gameManager.getRoleFromName(player, role.name()), player, ""));
                    return;
                }
                Stream.concat(MENU_ROLES.stream(), Stream.of(RANDOM))
                    .filter(role -> role.icon() == clickedItem.getType())
                    .findFirst().ifPresent(role -> {
                        player.performCommand("role " + role.name());
                        player.performCommand("join");
                    });
                player.closeInventory(); // Close the menu after selection
            }
        }
    }
}
