package com.whymertech.worldresetondeath.roles;

import java.util.List;

import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.inventory.ItemStack;

import com.whymertech.worldresetondeath.GameManager;

/** Hits harder the closer they are to dying or starving. */
public class BarbarianRole extends GenericRole implements Listener {

    private static final String LIFE_DRAIN_SWORD = "life_drain_sword";
    private static final double LIFE_DRAIN = 0.2;

    private static final double DAMAGE_AT_FULL = 0.75;
    private static final double MISSING_HEALTH_BONUS = 1.25;
    private static final double MISSING_HUNGER_BONUS = 1.0;

    public BarbarianRole(GameManager gameManager) {
        super(gameManager);
    }

    public BarbarianRole(Player player) {
        super(player);
    }

    @Override
    public String name() {
        return "Barbarian";
    }

    @Override
    public void preparePlayer() {
        ItemStack sword = createRoleItem(Material.IRON_SWORD, LIFE_DRAIN_SWORD, "Life Drain Sword");
        enchantItem(Enchantment.UNBREAKING, 255, sword);
        enchantItem(Enchantment.MENDING, 1, sword);

        player.getInventory().addItem(sword);
        giveBaseAxe();
        giveBasePickaxe();
        giveBaseShovel();
        player.getInventory().addItem(new ItemStack(Material.ROTTEN_FLESH, 16));
    }

    /** From 0.75 with full health and hunger, up to 3 with nothing left of either. */
    public static double damageMultiplier(Player player) {
        double missingHealth = 1 - player.getHealth() / player.getAttribute(Attribute.MAX_HEALTH).getValue();
        double missingHunger = 1 - player.getFoodLevel() / 20.0;
        return DAMAGE_AT_FULL + missingHealth * MISSING_HEALTH_BONUS + missingHunger * MISSING_HUNGER_BONUS;
    }

    @EventHandler
    public void onAttack(EntityDamageByEntityEvent event) {
        if (isMelee(event) && event.getDamager() instanceof Player player && gameManager.getRole(player) instanceof BarbarianRole) {
            event.setDamage(event.getDamage() * damageMultiplier(player));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrainLife(EntityDamageByEntityEvent event) {
        if (!isMelee(event) || !(event.getDamager() instanceof Player player) || !(event.getEntity() instanceof LivingEntity target)) return;
        if (!isRoleItem(player.getInventory().getItemInMainHand(), LIFE_DRAIN_SWORD)) return;
        if (!(gameManager.getRole(player) instanceof BarbarianRole)) return;

        if (missingHealth(player) > 0) SkillEvent.call(player, SkillEvent.Skill.DRAIN_LIFE);
        heal(player, Math.min(event.getFinalDamage(), target.getHealth()) * LIFE_DRAIN);
    }

    private static boolean isMelee(EntityDamageByEntityEvent event) {
        return event.getCause() == DamageCause.ENTITY_ATTACK || event.getCause() == DamageCause.ENTITY_SWEEP_ATTACK;
    }

    @Override
    public Material favoriteFood() {
        return Material.BEETROOT;
    }

    @Override
    public List<String> summary() {
        return List.of("+ Hits harder when hurt", "+ Sword heals you", "- Weak at full health");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Hits harder the more health and hunger you're missing, up to 3x",
            "Your sword heals you for 20% of the damage it does");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Hits 25% weaker with full health and hunger");
    }
}
