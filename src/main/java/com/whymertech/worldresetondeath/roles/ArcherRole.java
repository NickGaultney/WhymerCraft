package com.whymertech.worldresetondeath.roles;

import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.projectiles.ProjectileSource;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.Arenas;

public class ArcherRole extends GenericRole implements Listener{
    public double health = 16.0;
    public int speedLevel = 0;

    public ArcherRole(GameManager gameManager) {
        super(gameManager);
    }

    public ArcherRole(Player player) {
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
    }

    @Override
    public String name() {
        return "Archer";
    }

    public void giveItems() {
        ItemStack bow = new ItemStack(Material.BOW);
        ItemStack arrow = new ItemStack(Material.ARROW);
        ItemStack helmet = new ItemStack(Material.LEATHER_HELMET);
        ItemStack chestPlate = new ItemStack(Material.LEATHER_CHESTPLATE);
        ItemStack leggings = new ItemStack(Material.LEATHER_LEGGINGS);
        ItemStack boots = new ItemStack(Material.LEATHER_BOOTS);

        super.enchantItem(Enchantment.INFINITY, 1, bow);
        super.enchantItem(Enchantment.POWER, 5, bow);
        super.enchantItem(Enchantment.UNBREAKING, 255, bow);
        super.enchantItem(Enchantment.MENDING, 1, bow);
        super.enchantItem(Enchantment.FLAME, 1, bow);

        super.enchantItem(Enchantment.FEATHER_FALLING, 8, boots);
        super.enchantItem(Enchantment.UNBREAKING, 255, boots);
        super.enchantItem(Enchantment.MENDING, 1, boots);

        giveBaseAxe();
        giveBasePickaxe();
        giveBaseShovel();
        super.player.getInventory().addItem(bow, helmet, chestPlate, leggings, boots, arrow);
    }

    @Override
    public double meleeDamage() {
        return 0.5;
    }

    @Override
    public Material favoriteFood() {
        return Material.WHEAT;
    }

    public void addEffects() {
        super.addSpeedEffect(speedLevel);
    }

    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Arrow arrow) {
            ProjectileSource shooter = arrow.getShooter();

            // Check if the shooter is a player
            if (!(shooter instanceof Player)) return;
            
            Player player = (Player) shooter;
            Role playerRole = gameManager.getRole(player);

            if (playerRole == null || !(playerRole instanceof ArcherRole)) return;

            if (Arenas.isArenaMob(event.getEntity())) return; // Those don't get stronger either

            // Scale the damage
            event.setDamage(event.getDamage() * gameManager.activeMobMultiplier());

        }
    }

    @Override
    public List<String> summary() {
        return List.of("+ A bow with 4 ways to shoot", "+ Long shots hit harder", "+ A bit faster", "- 8 hearts", "- Weak in melee");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Infinity bow with Power 5 and Flame",
            "Press your swap hands key (F) with the bow to change how it shoots:",
            "  Single Shot: very fast with no need to draw fully, but 25% damage",
            "  Volley: 5 arrows in a row. Spread Shot: 7 arrows at once",
            "  Crossbow Shot: hits 4x harder than normal with big knockback, but takes 5 seconds to reload",
            "Long Shot: arrows do 25% more damage to anything over 25 blocks from where you shot them",
            "A bit faster than normal",
            "Much less fall damage while wearing your boots",
            "Your arrows get stronger along with the mobs");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "8 hearts",
            "Hits 50% weaker in melee",
            "Volley and Spread Shot take 5 seconds to reload");
    }
}
