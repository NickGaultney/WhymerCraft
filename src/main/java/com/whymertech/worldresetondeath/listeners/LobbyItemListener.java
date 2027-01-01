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

import com.google.common.collect.ImmutableMultimap;
import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Lore;
import com.whymertech.worldresetondeath.challenges.Feat;
import com.whymertech.worldresetondeath.challenges.Unlocks;
import com.whymertech.worldresetondeath.roles.GenericRole;
import com.whymertech.worldresetondeath.roles.Role;

public class LobbyItemListener implements Listener {

    private final GameManager gameManager;
    private final Unlocks unlocks;

    public LobbyItemListener(GameManager gameManager, Unlocks unlocks) {
        this.gameManager = gameManager;
        this.unlocks = unlocks;
    }

    private record MenuRole(Material icon, ChatColor color, String name) {}

    /** What the menu shows, in order. */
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
        new MenuRole(Material.PUMPKIN_PIE, ChatColor.GREEN, "Glutton"),
        new MenuRole(Material.BRICKS, ChatColor.BLUE, "Builder"));
    private static final MenuRole RANDOM = new MenuRole(Material.NETHER_STAR, ChatColor.LIGHT_PURPLE, "Random");
    private static final MenuRole RANDOM_NO_REPEATS = new MenuRole(Material.END_CRYSTAL, ChatColor.LIGHT_PURPLE, "Random No Repeats");

    private static final int RANDOM_SLOT = 49;
    private static final int RANDOM_NO_REPEATS_SLOT = 50;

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
            menu.setItem(slotOf(i), createRoleItem(player, MENU_ROLES.get(i)));
        }
        menu.setItem(45, switchButton);
        if (title.equals(SELECTOR_TITLE)) {
            menu.setItem(RANDOM_SLOT, createRandomItem(RANDOM, "Any role."));
            menu.setItem(RANDOM_NO_REPEATS_SLOT, createRandomItem(RANDOM_NO_REPEATS, "A role that nobody else has in this run."));
        }
        player.openInventory(menu);
    }

    /** Rows of 7, with a border. */
    private static int slotOf(int index) {
        return 10 + index / 7 * 9 + index % 7;
    }

    /** The role that was clicked, or null if it was something else. */
    private static MenuRole roleAt(int slot) {
        if (slot == RANDOM_SLOT) return RANDOM;
        if (slot == RANDOM_NO_REPEATS_SLOT) return RANDOM_NO_REPEATS;
        for (int i = 0; i < MENU_ROLES.size(); i++) {
            if (slotOf(i) == slot) return MENU_ROLES.get(i);
        }
        return null;
    }

    private ItemStack createRandomItem(MenuRole random, String description) {
        ItemStack item = createMenuItem(random.icon(), random.color() + random.name());
        String text = gameManager.areUnlocksEnabled() ? description + " You can even get a locked one. Survive 3 nights with it and it's yours to keep." : description;
        item.editMeta(meta -> meta.setLore(Lore.wrap(ChatColor.GRAY, "", text)));
        return item;
    }

    /** A role's icon, which explains the role when the player points at it. */
    private ItemStack createRoleItem(Player player, MenuRole menuRole) {
        Role role = gameManager.getRoleFromName(player, menuRole.name());
        List<String> lore = new ArrayList<>();
        Feat locked = unlocks.lockedBy(player, role.name());
        if (locked != null) {
            lore.addAll(unlocks.isReady(player.getUniqueId(), locked)
                ? Lore.wrap(ChatColor.YELLOW, "", "Locked. Use /challenge " + locked.role() + " during a run and win the fight.")
                : Lore.wrap(ChatColor.GRAY, "", "Locked. " + locked.description() + " (" + unlocks.getProgress(player.getUniqueId(), locked) + "/" + locked.goal() + "), then win a fight."));
        }
        role.pros().forEach(pro -> lore.addAll(Lore.wrap(ChatColor.GREEN, "+ ", pro)));
        role.cons().forEach(con -> lore.addAll(Lore.wrap(ChatColor.RED, "- ", con)));

        ItemStack item = locked != null ? createMenuItem(Material.GRAY_STAINED_GLASS_PANE, ChatColor.DARK_GRAY + menuRole.name())
            : createMenuItem(menuRole.icon(), menuRole.color() + menuRole.name());
        item.editMeta(meta -> {
            meta.setLore(lore);
            // The icon's own damage and armor numbers have nothing to do with the role
            meta.setAttributeModifiers(ImmutableMultimap.of());
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        });
        return item;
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
        MenuRole clicked = roleAt(event.getSlot());

        switch (clickedItem.getType()) {
            case AIR -> {}
            case LECTERN -> openRoleInfoMenu(player);
            case ENDER_PEARL -> openRoleSelectorMenu(player);
            default -> {
                if (event.getView().getTitle().equals(INFO_TITLE)) {
                    // Only reading about it, so this doesn't pick the role
                    if (clicked != null) GenericRole.describe(gameManager.getRoleFromName(player, clicked.name()), player, "");
                    return;
                }
                if (clicked != null) {
                    player.performCommand("role " + clicked.name()); // Explains how to get it if it's locked
                    if (clicked != RANDOM && clicked != RANDOM_NO_REPEATS && unlocks.lockedBy(player, clicked.name()) != null) return;
                    player.performCommand("join");
                }
                player.closeInventory(); // Close the menu after selection
            }
        }
    }
}
