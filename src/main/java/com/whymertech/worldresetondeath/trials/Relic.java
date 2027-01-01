package com.whymertech.worldresetondeath.trials;

import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.Lore;
import com.whymertech.worldresetondeath.Plugin;

/** The special items that trials give. They belong to one world, and stay there from run to run. */
public enum Relic {
    GIANT_SLAYER("Giant Slayer", Kind.WEAPON, Material.IRON_SWORD,
        "Does extra damage to big enemies: 3% of their full health, up to 8."),
    WIND_BOOTS("Wind Boots", Kind.ARMOR, Material.IRON_BOOTS,
        "Lets you jump again in the air, every 3 seconds.");

    public enum Kind {
        /** As strong as iron, plus a bit for every objective that's cleared in the run. */
        WEAPON,
        /** The same, but worn. */
        ARMOR,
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
            if (kind != Kind.CHARM) lore.addAll(Lore.wrap(ChatColor.DARK_AQUA, "", "Gets stronger with every objective"));
            meta.setLore(lore);
            meta.setUnbreakable(true);
            meta.setMaxStackSize(1);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
            if (kind == Kind.WEAPON && cleared > 0) meta.addEnchant(Enchantment.SHARPNESS, cleared, true);
            if (kind == Kind.ARMOR && cleared > 0) meta.addEnchant(Enchantment.PROTECTION, Math.min(cleared, STRONGEST_ARMOR), true);
            meta.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, name());
            meta.getPersistentDataContainer().set(VERSION, PersistentDataType.INTEGER, cleared);
        });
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
