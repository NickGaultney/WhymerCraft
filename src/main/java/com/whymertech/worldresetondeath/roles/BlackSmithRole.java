package com.whymertech.worldresetondeath.roles;

import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.attribute.Attribute;
import org.bukkit.NamespacedKey;
import org.bukkit.Keyed;
import com.whymertech.worldresetondeath.recipes.BlackSmithRecipes;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import java.util.HashMap;


import com.whymertech.worldresetondeath.GameManager;

import org.bukkit.Bukkit;
import org.bukkit.Location;

public class BlackSmithRole extends GenericRole implements Listener{

    private static final double MACE_BONUS = 8;

    public double health = 30.0;
    private HashMap<Material, Material> upgradeableMaterials = new HashMap<>();
    
    public BlackSmithRole(GameManager gameManager) {
        super(gameManager);

        upgradeableMaterials.put(Material.IRON_AXE, Material.DIAMOND_AXE);
        upgradeableMaterials.put(Material.IRON_SWORD, Material.DIAMOND_SWORD);
        upgradeableMaterials.put(Material.IRON_PICKAXE, Material.DIAMOND_PICKAXE);
        upgradeableMaterials.put(Material.IRON_HOE, Material.DIAMOND_HOE);
        upgradeableMaterials.put(Material.IRON_SHOVEL, Material.DIAMOND_SHOVEL);
        upgradeableMaterials.put(Material.IRON_HELMET, Material.DIAMOND_HELMET);
        upgradeableMaterials.put(Material.IRON_CHESTPLATE, Material.DIAMOND_CHESTPLATE);
        upgradeableMaterials.put(Material.IRON_LEGGINGS, Material.DIAMOND_LEGGINGS);
        upgradeableMaterials.put(Material.IRON_BOOTS, Material.DIAMOND_BOOTS);
    }

    public BlackSmithRole(Player player) {
        super(player);
    }
    
    @Override
    public Location getRoleSpawnLocation() {
        World world = Bukkit.getWorld(GameManager.WORLD_NAME);

        if (world != null) {
            return world.getSpawnLocation();
        }
        
        return null;
    }

    @Override
    public void preparePlayer() {
        giveItems();
        super.setMaxHealth(health);
        addEffects();
    }

    @Override
    public void resetPlayer() {
        super.resetPlayer();
        removeSlowness();
    }

    @Override
    public String name() {
        return "BlackSmith";
    }

    public void reduceBaseSpeed() {

        // Apply Speed I effect
        PotionEffect slowness = new PotionEffect(PotionEffectType.SLOWNESS, PotionEffect.INFINITE_DURATION, 0, false, false);
        super.player.addPotionEffect(slowness);
    }

    public void removeSlowness() {
        player.removePotionEffect(PotionEffectType.SLOWNESS);
    }

    public void giveItems() {
        ItemStack anvil = new ItemStack(Material.ANVIL, 3);
        ItemStack helmet = new ItemStack(Material.LEATHER_HELMET);
        ItemStack chestPlate = new ItemStack(Material.LEATHER_CHESTPLATE);
        ItemStack leggings = new ItemStack(Material.LEATHER_LEGGINGS);
        ItemStack boots = new ItemStack(Material.LEATHER_BOOTS);
        ItemStack mace = new ItemStack(Material.MACE);
        ItemStack smithing = new ItemStack(Material.SMITHING_TABLE);

        // The normal damage and speed have to be added again, because the extra damage would replace them
        mace.editMeta(meta -> {
            Material.MACE.getDefaultAttributeModifiers(EquipmentSlot.HAND).forEach(meta::addAttributeModifier);
            meta.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(new NamespacedKey("worldresetondeath", "heavy_mace"),
                MACE_BONUS, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        });

        super.enchantItem(Enchantment.FIRE_PROTECTION, 5, helmet);
        super.enchantItem(Enchantment.UNBREAKING, 255, helmet);

        super.enchantItem(Enchantment.FIRE_PROTECTION, 5, chestPlate);
        super.enchantItem(Enchantment.UNBREAKING, 255, chestPlate);

        super.enchantItem(Enchantment.FIRE_PROTECTION, 5, leggings);
        super.enchantItem(Enchantment.UNBREAKING, 255, leggings);

        super.enchantItem(Enchantment.FIRE_PROTECTION, 5, boots);
        super.enchantItem(Enchantment.UNBREAKING, 255, boots);

        giveBasePickaxe();
        giveBaseAxe();
        giveBaseShovel();

        super.player.getInventory().addItem(mace, helmet, chestPlate, leggings, boots, anvil, smithing);
    }

    @Override
    public Material favoriteFood() {
        return Material.CACTUS;
    }

    public void addEffects() {
        reduceBaseSpeed();
    }

    @EventHandler
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        Player player = (Player) event.getView().getPlayer();
        if (player != null) {
            Role playerRole = gameManager.getRole(player);

            if (playerRole != null && playerRole instanceof BlackSmithRole) {
                AnvilInventory anvilInventory = event.getInventory();
                
                // Set the repair cost to 0
                // TODO: This is depreciated. Fix it.
                anvilInventory.setRepairCost(0);
            }
        }
    }

    @EventHandler
    public void onPrepareSmithing(PrepareSmithingEvent event) {
        // Check if a player is interacting with the Smithing Table
        if (!(event.getView().getPlayer() instanceof Player player)) return;
        if (!(gameManager.getRole(player) instanceof BlackSmithRole)) {
            // Only they can do without a template
            if (event.getInventory().getRecipe() instanceof Keyed recipe && BlackSmithRecipes.needsBlacksmith(recipe.getKey())) event.setResult(null);
            return;
        }

        // If using a smithing template, proceed with vanilla functionality
        ItemStack template = event.getInventory().getItem(0);
        if (template != null && !template.isEmpty()) return;

        // Get the input items from the Smithing Table slots
        ItemStack baseItem = event.getInventory().getItem(1);
        ItemStack additionItem = event.getInventory().getItem(2);

        // Check if the items are valid for an upgrade
        if (baseItem == null || additionItem == null) return;

        if (canUpgrade(baseItem, additionItem)) {
            // Create the upgraded item (e.g., Diamond Armor)
            ItemStack upgradedItem = getUpgradedItem(baseItem);

            // Set the result of the Smithing Table to the upgraded item
            event.setResult(upgradedItem);
        }
    }

    private boolean canUpgrade(ItemStack baseItem, ItemStack additionItem) {
        // Example: Upgrade Iron Armor/Tools to Diamond with a Diamond
        return (upgradeableMaterials.containsKey(baseItem.getType()) && additionItem.getType() == Material.DIAMOND);
    }

    private ItemStack getUpgradedItem(ItemStack baseItem) {
        // Create the upgraded item based on the base item type
        Material upgradedMaterial = upgradeableMaterials.get(baseItem.getType());
    
        if (upgradedMaterial == null) return null;
    
        // Create the new upgraded item
        ItemStack upgradedItem = new ItemStack(upgradedMaterial);
        ItemMeta baseMeta = baseItem.getItemMeta();
        ItemMeta upgradedMeta = upgradedItem.getItemMeta();
    
        if (baseMeta != null && upgradedMeta != null) {
            // Copy display name from base item
            upgradedMeta.setDisplayName(baseMeta.getDisplayName());
    
            // Transfer all enchantments from base item to upgraded item
            baseMeta.getEnchants().forEach((enchantment, level) -> {
                upgradedMeta.addEnchant(enchantment, level, true);
            });
    
            // Set the updated meta to the upgraded item
            upgradedItem.setItemMeta(upgradedMeta);
        }
    
        return upgradedItem;
    
    }

    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player) {
            Player player = (Player) event.getDamager();
            ItemStack item = player.getInventory().getItemInMainHand();

            // Check if the player has the "blacksmith" role
            Role playerRole = gameManager.getRole(player);
            if (playerRole != null && playerRole instanceof BlackSmithRole) {
                // Check if the item is a sword
                if (item != null && item.getType().toString().endsWith("_SWORD")) {
                    // Cancel the event to prevent the sword attack
                    event.setCancelled(true);
                    player.sendMessage("The nimble sword fumbles in your beefy grip");
                }
            }
        }
    }

    @EventHandler
    public void onPlayerUseItem(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();

        // Check if the player has the "blacksmith" role
        Role playerRole = gameManager.getRole(player);
        if (playerRole != null && playerRole instanceof BlackSmithRole) {
            // Check if the item is a sword
            if (item != null && item.getType().toString().endsWith("_SWORD")) {
                // Cancel the event to prevent the use of the sword
                event.setCancelled(true);
                player.sendMessage("Blacksmiths can't use swords...better try something else.");
            }
        }
    }

    @Override
    public List<String> summary() {
        return List.of("+ 15 hearts and a mace", "+ Anvils cost no levels", "+ Cheap diamond gear", "- Slow, and no swords");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "15 hearts, and starts with a mace that does 8 more damage and 3 anvils",
            "Anvils cost no levels",
            "Turns iron gear into diamond at a smithing table, with one diamond and no template");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Slow",
            "Can't use swords");
    }
}
