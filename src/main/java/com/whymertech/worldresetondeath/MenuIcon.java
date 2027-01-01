package com.whymertech.worldresetondeath;

import java.util.List;

import com.google.common.collect.ImmutableMultimap;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

/** An item in a menu that's only there to be looked at or clicked on. */
public class MenuIcon {

    public static ItemStack create(Material icon, String name, List<String> lore) {
        ItemStack item = new ItemStack(icon);
        item.editMeta(meta -> {
            meta.setDisplayName(name);
            meta.setLore(lore);
            // What the icon itself does has nothing to do with the menu
            meta.setAttributeModifiers(ImmutableMultimap.of());
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        });
        return item;
    }
}
