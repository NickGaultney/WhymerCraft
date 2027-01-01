package com.whymertech.worldresetondeath.roles;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.whymertech.worldresetondeath.GameManager;

import org.bukkit.Bukkit;
import org.bukkit.Location;

public class EnchanterRole extends GenericRole {

    public double health = 20.0;

    public EnchanterRole(Player player) {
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
        removeWeakness();
    }

    @Override
    public String name() {
        return "Enchanter";
    }

    public void addWeakness() {

        // Apply Speed I effect
        PotionEffect weakness = new PotionEffect(PotionEffectType.WEAKNESS, PotionEffect.INFINITE_DURATION, 0, false, false);
        super.player.addPotionEffect(weakness);
    }

    public void removeWeakness() {
        player.removePotionEffect(PotionEffectType.WEAKNESS);
    }

    public void giveItems() {
        ItemStack bookShelves = new ItemStack(Material.BOOKSHELF, 15);

        giveBaseSword();
        giveBasePickaxe();
        giveBaseAxe();
        giveBaseShovel();

        super.player.getInventory().addItem(new ItemStack(Material.ENCHANTING_TABLE), bookShelves, new ItemStack(Material.BOOK, 10));
    }

    @Override
    public Material favoriteFood() {
        return Material.COCOA_BEANS;
    }

    public void addEffects() {
        addWeakness();
    }

    @Override
    public List<String> summary() {
        return List.of("+ Enchants without levels", "+ Starts with a full setup", "- Weak in melee");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Enchanting costs no levels",
            "Starts with an enchanting table, 15 bookshelves and 10 books");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Weak in melee");
    }
}
