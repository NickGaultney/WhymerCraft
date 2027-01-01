package com.whymertech.worldresetondeath.roles;

import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.event.player.PlayerExpChangeEvent;
import java.util.List;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.FoodProperties;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier.Operation;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.inventory.ItemStack;

import com.whymertech.worldresetondeath.GameManager;

import org.bukkit.Bukkit;
import org.bukkit.Location;

/** Has no special trick, and instead does everything about 1.25 times as well as a normal player. */
public class AdventurerRole extends GenericRole implements Listener {

    private static final double BETTER = 1.25;

    public double health = 20.0 * BETTER;
    public int speedLevel = 0;

    public AdventurerRole(GameManager gameManager) {
        super(gameManager);
    }

    public AdventurerRole(Player player) {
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
        everySecond();
    }

    @Override
    public void everySecond() {
        setRoleBonus(player, Attribute.BLOCK_BREAK_SPEED, BETTER - 1, Operation.MULTIPLY_SCALAR_1);
        setRoleBonus(player, Attribute.SAFE_FALL_DISTANCE, BETTER - 1, Operation.MULTIPLY_SCALAR_1);
        setRoleBonus(player, Attribute.OXYGEN_BONUS, BETTER - 1, Operation.ADD_NUMBER);
    }

    private boolean isAdventurer(Object entity) {
        return entity instanceof Player player && gameManager.getRole(player) instanceof AdventurerRole;
    }

    @EventHandler(ignoreCancelled = true)
    public void onDealDamage(EntityDamageByEntityEvent event) {
        DamageCause cause = event.getCause();
        if (cause != DamageCause.ENTITY_ATTACK && cause != DamageCause.ENTITY_SWEEP_ATTACK && cause != DamageCause.PROJECTILE) return;

        Object attacker = event.getDamager() instanceof Projectile projectile ? projectile.getShooter() : event.getDamager();
        if (isAdventurer(attacker)) event.setDamage(event.getDamage() * BETTER);
    }

    /** Only the healing that comes from not being hungry. */
    @EventHandler(ignoreCancelled = true)
    public void onHeal(EntityRegainHealthEvent event) {
        if (event.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED && isAdventurer(event.getEntity())) {
            event.setAmount(event.getAmount() * BETTER);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExhaustion(EntityExhaustionEvent event) {
        if (isAdventurer(event.getEntity())) event.setExhaustion((float) (event.getExhaustion() / BETTER));
    }

    /** The game adds the food's own saturation right after this, and limits the total to the hunger bar. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(FoodLevelChangeEvent event) {
        if (event.getItem() == null || !isAdventurer(event.getEntity())) return;

        FoodProperties food = event.getItem().getData(DataComponentTypes.FOOD);
        if (food != null) {
            Player eater = (Player) event.getEntity();
            eater.setSaturation((float) (eater.getSaturation() + food.saturation() * (BETTER - 1)));
        }
    }

    @Override
    public void resetPlayer() {
        super.resetPlayer();
    }

    @Override
    public String name() {
        return "Adventurer";
    }

    public void giveItems() {
        ItemStack sword = new ItemStack(Material.IRON_SWORD);
        ItemStack shield = new ItemStack(Material.SHIELD);
        ItemStack bow = new ItemStack(Material.BOW);
        ItemStack arrows = new ItemStack(Material.ARROW, 64);
        
        super.enchantItem(Enchantment.MENDING, 1, sword);
        super.enchantItem(Enchantment.UNBREAKING, 255, sword);
        super.enchantItem(Enchantment.SWEEPING_EDGE, 5, sword);

        super.enchantItem(Enchantment.MENDING, 1, shield);
        super.enchantItem(Enchantment.UNBREAKING, 255, shield);

        super.enchantItem(Enchantment.MENDING, 1, bow);
        super.enchantItem(Enchantment.UNBREAKING, 255, bow);

        giveBasePickaxe();
        giveBaseAxe();
        giveBaseShovel();

        super.player.getInventory().addItem(sword, shield, bow, arrows);
    }

    /** Odd amounts are rounded up or down at random, because most of it comes one point at a time. */
    @EventHandler
    public void onExperience(PlayerExpChangeEvent event) {
        if (event.getAmount() > 0 && isAdventurer(event.getPlayer())) {
            event.setAmount((event.getAmount() + ThreadLocalRandom.current().nextInt(2)) / 2);
        }
    }

    @Override
    public Material favoriteFood() {
        return Material.BROWN_MUSHROOM;
    }

    public void addEffects() {
        super.addSpeedEffect(speedLevel);
    }

    @Override
    public List<String> summary() {
        return List.of("+ 1.25x better at everything", "+ 12.5 hearts", "+ A bit faster", "- Half the experience");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Does nearly everything about 1.25x as well as a normal player",
            "12.5 hearts, and heals 1.25x as much when not hungry",
            "1.25x damage with any weapon, and mines 1.25x as fast",
            "Gets hungry slower, and gets 1.25x the saturation from food",
            "Holds their breath longer, and can fall a bit further safely",
            "A bit faster than normal",
            "Starts with an iron sword, shield, bow and arrows");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Gets half as much experience");
    }
}
