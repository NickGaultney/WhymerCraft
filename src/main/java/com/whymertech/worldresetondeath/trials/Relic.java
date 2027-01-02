package com.whymertech.worldresetondeath.trials;

import java.util.List;
import java.util.Locale;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.components.UseCooldownComponent;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.Lore;
import com.whymertech.worldresetondeath.Plugin;

/** The special items that trials give. They belong to one world, and stay there from run to run. */
public enum Relic {
    GIANT_SLAYER("Giant Slayer", Kind.WEAPON, Material.IRON_SWORD,
        "Does extra damage to big enemies: 3% of their full health, up to 8."),
    WIND_BOOTS("Wind Boots", Kind.ARMOR, Material.IRON_BOOTS,
        "Lets you jump again in the air, every 3 seconds."),
    ENDLESS_BOW("Endless Bow", Kind.WEAPON, Material.BOW,
        "Never runs out of arrows."),
    BLOOD_BOND("Blood Bond", Kind.ARMOR, Material.IRON_CHESTPLATE,
        "Teammates within 30 blocks take half of your damage, but it never brings them below 2 hearts. Alone, that half comes slowly, over 5 seconds."),
    RAID_HORN("Raid Horn", Kind.CHARM, Material.GOAT_HORN,
        "Once per run for the whole team, right-click to start a raid right where you are. The evoker in the last wave drops a totem."),
    BLINK_STONE("Blink Stone", Kind.CHARM, Material.ECHO_SHARD,
        "Right-click to jump 8 blocks forward in an instant, straight through monsters. Every 10 seconds."),
    ENDLESS_PEARL("Endless Pearl", Kind.CHARM, Material.ENDER_PEARL,
        "An ender pearl that never runs out and doesn't hurt. Every 15 seconds."),
    ELYTRA("Elytra", Kind.WINGS, Material.ELYTRA,
        "Never breaks. You have to craft your own rockets. The Hat learns to hover instead: sneak while gliding."),
    BACKPACK("Backpack", Kind.CHARM, Material.LEATHER,
        "Right-click for 18 more slots. What's in it is gone when the run ends."),
    ENDLESS_LUNCHBOX("Endless Lunchbox", Kind.CHARM, Material.COOKED_BEEF,
        "Right-click for a full meal, whatever your role eats. Every 2 minutes."),
    SEEKERS_COMPASS("Seeker's Compass", Kind.CHARM, Material.COMPASS,
        "Right-click to find the nearest place that has what this run's objective needs.");

    public enum Kind {
        /** As strong as iron, plus a bit for every objective that's cleared in the run. */
        WEAPON,
        /** The same, but worn. */
        ARMOR,
        /** Also worn, but it stays how it is. */
        WINGS,
        /** Goes in the pouch. */
        CHARM
    }

    static final NamespacedKey KEY = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "relic");
    private static final NamespacedKey VERSION = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "relic_version");
    private static final int STRONGEST_ARMOR = 4;

    private final String title;
    private final Kind kind;
    private final Material material;
    private final String description;

    Relic(String title, Kind kind, Material material, String description) {
        this.title = title;
        this.kind = kind;
        this.material = material;
        this.description = description;
    }

    public String title() {
        return title;
    }

    public Kind kind() {
        return kind;
    }

    public Material material() {
        return material;
    }

    public String description() {
        return description;
    }

    /** @param cleared how many objectives are cleared in the run */
    ItemStack create(int cleared) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(Component.text(title, NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
            List<String> lore = Lore.wrap(ChatColor.GRAY, "", description);
            if (kind == Kind.WEAPON || kind == Kind.ARMOR) lore.addAll(Lore.wrap(ChatColor.DARK_AQUA, "", "Gets stronger with every objective"));
            meta.setLore(lore);
            meta.setUnbreakable(true);
            meta.setMaxStackSize(1);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
            if (this == ENDLESS_BOW) {
                meta.addEnchant(Enchantment.INFINITY, 1, true);
                meta.addEnchant(Enchantment.POWER, 1 + cleared, true);
            } else if (kind == Kind.WEAPON && cleared > 0) meta.addEnchant(Enchantment.SHARPNESS, cleared, true);
            if (kind == Kind.ARMOR && cleared > 0) meta.addEnchant(Enchantment.PROTECTION, Math.min(cleared, STRONGEST_ARMOR), true);
            if (kind == Kind.CHARM) {
                // Waiting for it shouldn't also make them wait for ordinary pearls and so on
                UseCooldownComponent cooldown = meta.getUseCooldown();
                cooldown.setCooldownSeconds(1);
                cooldown.setCooldownGroup(new NamespacedKey(Plugin.PLUGIN_NAMESPACE, name().toLowerCase(Locale.ROOT)));
                meta.setUseCooldown(cooldown);
            }
            meta.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, name());
            meta.getPersistentDataContainer().set(VERSION, PersistentDataType.INTEGER, cleared);
        });
        if (this == ENDLESS_LUNCHBOX) {
            item.unsetData(DataComponentTypes.CONSUMABLE); // Or the player would start chewing on it
            item.unsetData(DataComponentTypes.FOOD);
        }
        return item;
    }

    /** The relic that this item is, or null. */
    public static Relic of(ItemStack item) {
        if (item == null || item.isEmpty()) return null;
        String name = item.getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
        for (Relic relic : values()) {
            if (relic.name().equals(name)) return relic;
        }
        return null;
    }

    /** Whether this item is a relic, or one from a version of the game that had others. */
    public static boolean isRelic(ItemStack item) {
        return item != null && !item.isEmpty() && item.getPersistentDataContainer().has(KEY);
    }

    static boolean isUpToDate(ItemStack item, int cleared) {
        return item.getPersistentDataContainer().getOrDefault(VERSION, PersistentDataType.INTEGER, -1) == cleared;
    }
}
