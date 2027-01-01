package com.whymertech.worldresetondeath.roles;

import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.entity.Trident;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.whymertech.worldresetondeath.GameManager;

import org.bukkit.Bukkit;
import org.bukkit.Location;

public class DrownedRole extends GenericRole implements Listener {

    private static final double WET_TRIDENT = 1.5;
    private static final double BURNS = 1.5;
    private static final int SECONDS_PER_HEAL = 3;

    private int wetSeconds = 0;

    public double health = 20.0;
    public int speedLevel = 1;

    public DrownedRole(GameManager gameManager) {
        super(gameManager);
    }

    public DrownedRole(Player player) {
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
        addEffects();
    }

    @Override
    public void resetPlayer() {
        super.resetPlayer();
        removeDrownedEffects();
    }

    @Override
    public String name() {
        return "Drowned";
    }

    public void giveItems() {
        ItemStack helmet = new ItemStack(Material.LEATHER_HELMET);
        ItemStack boots = new ItemStack(Material.LEATHER_BOOTS);
        ItemStack trident = new ItemStack(Material.TRIDENT);
        

        super.enchantItem(Enchantment.LOYALTY, 3, trident);
        super.enchantItem(Enchantment.MENDING, 1, trident);
        super.enchantItem(Enchantment.UNBREAKING, 255, trident);

        super.enchantItem(Enchantment.AQUA_AFFINITY, 1, helmet);
        super.enchantItem(Enchantment.MENDING, 1, helmet);
        super.enchantItem(Enchantment.UNBREAKING, 255, helmet);

        super.enchantItem(Enchantment.DEPTH_STRIDER, 1, boots);
        super.enchantItem(Enchantment.MENDING, 1, boots);
        super.enchantItem(Enchantment.UNBREAKING, 255, boots);

        giveBasePickaxe();
        giveBaseAxe();
        giveBaseShovel();

        super.player.getInventory().addItem(trident, helmet, boots);
    }

    public void addBreathingEffect() {

        // Apply Speed I effect
        PotionEffect breathingEffect = new PotionEffect(PotionEffectType.WATER_BREATHING, PotionEffect.INFINITE_DURATION, 1, false, false);
        super.player.addPotionEffect(breathingEffect);
    }

    public void addDolphinsGraceEffect() {

        // Apply Speed I effect
        PotionEffect dolphinsGrace = new PotionEffect(PotionEffectType.DOLPHINS_GRACE, PotionEffect.INFINITE_DURATION, 1, false, false);
        super.player.addPotionEffect(dolphinsGrace);
    }

    public void addNightVision() {

        // Apply Speed I effect
        PotionEffect nightVision = new PotionEffect(PotionEffectType.NIGHT_VISION, PotionEffect.INFINITE_DURATION, 1, false, false);
        super.player.addPotionEffect(nightVision);
    }

    public void removeDrownedEffects() {
        super.player.removePotionEffect(PotionEffectType.WATER_BREATHING);
        super.player.removePotionEffect(PotionEffectType.DOLPHINS_GRACE);
        super.player.removePotionEffect(PotionEffectType.NIGHT_VISION);
    }

    @Override
    public Material favoriteFood() {
        return Material.SEA_PICKLE;
    }

    public void addEffects() {
        addBreathingEffect();
        addDolphinsGraceEffect();
        addNightVision();
    }

    private static boolean isWet(Player player) {
        return player.isInWater() || player.isInRain();
    }

    @Override
    public void everySecond() {
        if (!isWet(player)) {
            wetSeconds = 0;
        } else if (++wetSeconds % SECONDS_PER_HEAL == 0) {
            heal(player, 1);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTridentHit(EntityDamageByEntityEvent event) {
        boolean thrown = event.getDamager() instanceof Trident;
        Object attacker = event.getDamager() instanceof Trident trident ? trident.getShooter() : event.getDamager();
        if (!(attacker instanceof Player player) || !(gameManager.getRole(player) instanceof DrownedRole) || !isWet(player)) return;
        if (!thrown && (event.getCause() != DamageCause.ENTITY_ATTACK || player.getInventory().getItemInMainHand().getType() != Material.TRIDENT)) return;
        event.setDamage(event.getDamage() * WET_TRIDENT);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(EntityDamageEvent event) {
        switch (event.getCause()) {
            case FIRE, FIRE_TICK, LAVA, CAMPFIRE -> {
                if (event.getEntity() instanceof Player player && gameManager.getRole(player) instanceof DrownedRole) event.setDamage(event.getDamage() * BURNS);
            }
            default -> {}
        }
    }

    @Override
    public List<String> summary() {
        return List.of("+ Breathes underwater", "+ Sees in the dark", "+ Trident that returns", "+ Stronger when wet", "- Fire and lava hurt more");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Breathes underwater and swims fast",
            "Permanent night vision",
            "Starts with a trident that quickly returns to you",
            "In water or rain, your trident does 1.5x damage and you heal half a heart every 3 seconds");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Takes 50% more damage from fire and lava");
    }
}
