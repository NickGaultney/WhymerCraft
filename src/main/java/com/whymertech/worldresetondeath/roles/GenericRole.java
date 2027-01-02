package com.whymertech.worldresetondeath.roles;

import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.NamespacedKey;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.listeners.CraftingListener;

public class GenericRole implements Role {

    private static final NamespacedKey ROLE_ITEM = new NamespacedKey("worldresetondeath", "role_item");
    private static final NamespacedKey ROLE_BONUS = new NamespacedKey("worldresetondeath", "role_bonus");
    private static final List<Attribute> ROLE_ATTRIBUTES = List.of(Attribute.WATER_MOVEMENT_EFFICIENCY, Attribute.FALL_DAMAGE_MULTIPLIER,
        Attribute.BLOCK_BREAK_SPEED, Attribute.SAFE_FALL_DISTANCE, Attribute.OXYGEN_BONUS);

    public Player player;
    public GameManager gameManager;

    public GenericRole(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public GenericRole(Player player) {
        this.player = player;
    }

    @Override
    public Location getRoleSpawnLocation() { 
        return null;
    }

    @Override
    public void preparePlayer() {
    }

    @Override
    public void resetPlayer() {
        resetMaxHealth();
        resetSpeed();
    }

    @Override
    public String name() {
        return "Generic";
    }

    @Override
    public Material favoriteFood() {
        return Material.RED_MUSHROOM;
    }

    public void giveBaseAxe() {
        giveBaseTool(Material.IRON_AXE);
    }

    public void giveBaseSword() {
        player.getInventory().addItem(new ItemStack(Material.STONE_SWORD));
    }

    public void giveBasePickaxe() {
        giveBaseTool(Material.DIAMOND_PICKAXE);
    }

    public void giveBaseShovel() {
        giveBaseTool(Material.IRON_SHOVEL);
    }

    private void giveBaseTool(Material type) {
        player.getInventory().addItem(createBaseTool(type));
    }

    /** These last forever, but only roles that are about digging get faster ones. */
    protected static ItemStack createBaseTool(Material type) {
        ItemStack tool = new ItemStack(type);
        tool.addUnsafeEnchantment(Enchantment.UNBREAKING, 255);
        return tool;
    }

    // Method to set a player's max health
    public void setMaxHealth(double health) {
        AttributeInstance healthAttribute = player.getAttribute(Attribute.MAX_HEALTH);

        if (healthAttribute != null) {
            // Remove existing modifiers to avoid stacking effects
            for (AttributeModifier modifier : healthAttribute.getModifiers()) {
                healthAttribute.removeModifier(modifier);
            }

            // Set the new max health
            healthAttribute.setBaseValue(health);
        }
    }

    public void addSpeedEffect(int speedModifier) {
        // Apply Speed I effect
        PotionEffect speedEffect = new PotionEffect(PotionEffectType.SPEED, PotionEffect.INFINITE_DURATION, speedModifier, false, false);
        player.addPotionEffect(speedEffect);
    }
    

    // Method to reset a player's max health to default
    public void resetMaxHealth() {
        AttributeInstance healthAttribute = player.getAttribute(Attribute.MAX_HEALTH);

        if (healthAttribute != null) {
            // Remove existing modifiers to reset the health to its base value
            for (AttributeModifier modifier : healthAttribute.getModifiers()) {
                healthAttribute.removeModifier(modifier);
            }

            // Optionally, set the base value to default (20.0 is the default max health in Minecraft)
            healthAttribute.setBaseValue(20.0);
        }
    }

    // Method to reset a player's max health to default
    public void resetSpeed() {
        player.removePotionEffect(PotionEffectType.SPEED);
    }

    @Override
    public boolean canDoubleJump() {
        return false;
    }

    public void enchantItem(Enchantment enchantment, int level, ItemStack item) {
        ItemMeta itemMeta = item.getItemMeta();

        if (itemMeta != null) {
            itemMeta.addEnchant(enchantment, level, true);
        }

        item.setItemMeta(itemMeta);
    }

    public ItemStack enchantBook(Enchantment enchantment, int level, ItemStack books) {
        // Create an ItemStack of type ENCHANTED_BOOK
        ItemStack enchantedBook = books;

        // Get the meta of the enchanted book
        EnchantmentStorageMeta bookMeta = (EnchantmentStorageMeta) enchantedBook.getItemMeta();
        
        // Add the enchantment to the book
        if (bookMeta != null) {
            bookMeta.addStoredEnchant(enchantment, level, true);
            enchantedBook.setItemMeta(bookMeta);
        }
        
        return enchantedBook;
    }

    public void addEffects() {
        
    }

    @Override
    public List<String> summary() {
        return List.of();
    }

    @Override
    public List<String> pros() {
        return List.of();
    }

    @Override
    public List<String> cons() {
        return List.of();
    }

    /** Tells the player in short what their role does. */
    public static void describe(Role role, Player player) {
        player.sendMessage(Component.text("Your role: " + role.name(), NamedTextColor.GOLD, TextDecoration.BOLD));
        role.summary().forEach(line -> player.sendMessage(Component.text(" " + line, line.startsWith("-") ? NamedTextColor.RED : NamedTextColor.GREEN)));
        player.sendMessage(Component.text("[click here or use /roleinfo for the details]", NamedTextColor.YELLOW).clickEvent(ClickEvent.runCommand("/roleinfo")));
    }

    /** Undoes everything roles change that isn't an item, a potion effect or max health. */
    public static void removeAbilities(Player player) {
        player.setSilent(false);

        AttributeInstance speed = player.getAttribute(Attribute.MOVEMENT_SPEED);
        for (AttributeModifier modifier : speed.getModifiers()) {
            if (modifier.getKey().getNamespace().equals("worldresetondeath")) {
                speed.removeModifier(modifier);
            }
        }
        for (Attribute attribute : ROLE_ATTRIBUTES) {
            setRoleBonus(player, attribute, 0, AttributeModifier.Operation.ADD_NUMBER);
        }
    }

    /** Changes one of the ROLE_ATTRIBUTES, or puts it back to normal if the amount is 0. It's never saved with the player. */
    protected static void setRoleBonus(Player player, Attribute attribute, double amount, AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        AttributeModifier current = instance.getModifier(ROLE_BONUS);
        if ((current == null ? 0 : current.getAmount()) == amount) return;

        instance.removeModifier(ROLE_BONUS);
        if (amount != 0) {
            instance.addTransientModifier(new AttributeModifier(ROLE_BONUS, amount, operation, EquipmentSlotGroup.ANY));
        }
    }

    protected static double missingHealth(LivingEntity entity) {
        return entity.getAttribute(Attribute.MAX_HEALTH).getValue() - entity.getHealth();
    }

    protected static void heal(LivingEntity entity, double amount) {
        entity.setHealth(entity.getHealth() + Math.min(amount, missingHealth(entity)));
    }

    protected static String nameOf(LivingEntity teammate) {
        return teammate instanceof Player ? teammate.getName() : "your teammate";
    }

    /** Creates an item that does something special for a role. It can't be used in crafting. */
    protected static ItemStack createRoleItem(Material material, String id, String name) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(Component.text(name, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
            meta.getPersistentDataContainer().set(ROLE_ITEM, PersistentDataType.STRING, id);
        });
        return CraftingListener.setUncraftable(Plugin.getPlugin(Plugin.class), item);
    }

    protected static boolean isRoleItem(ItemStack item, String id) {
        return item != null && id.equals(item.getPersistentDataContainer().get(ROLE_ITEM, PersistentDataType.STRING));
    }

    /**
     * Makes a player faster or slower on top of their other effects.
     *
     * @param name  what the change is for, so that each one is only applied once
     * @param bonus 1 for double speed, negative to slow down, 0 to remove the change
     */
    protected static void setSpeedBonus(Player player, String name, double bonus) {
        AttributeInstance speed = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed == null) return;

        NamespacedKey key = new NamespacedKey("worldresetondeath", name);
        AttributeModifier current = speed.getModifier(key);
        if ((current == null ? 0 : current.getAmount()) == bonus) return;

        if (current != null) {
            speed.removeModifier(key);
        }
        if (bonus != 0) {
            // Transient, so it's never saved with the player
            speed.addTransientModifier(new AttributeModifier(key, bonus, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        }
    }
}
