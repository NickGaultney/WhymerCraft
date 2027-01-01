package com.whymertech.worldresetondeath.roles;

import java.util.List;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.FoodProperties;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier.Operation;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;

import com.whymertech.worldresetondeath.GameManager;

/** Gets around faster than anyone, but can't carry much. */
public class ScoutRole extends GenericRole implements Listener {

    private static final String SPRINT = "scout_sprint";
    /** The game only shows 20 hunger, so the rest is kept as saturation, which gets used up first. */
    private static final float MAX_SATURATION = 40;

    public ScoutRole(GameManager gameManager) {
        super(gameManager);
    }

    public ScoutRole(Player player) {
        super(player);
    }

    @Override
    public String name() {
        return "Scout";
    }

    @Override
    public void preparePlayer() {
        HalfInventory.lock(player);
        giveBaseSword();
        giveBaseAxe();
        giveBasePickaxe();
        giveBaseShovel();
        player.setSaturation(MAX_SATURATION);
        everySecond();
    }

    @Override
    public void everySecond() {
        setSpeedBonus(player, SPRINT, player.isSprinting() ? 1 : 0);
        setRoleBonus(player, Attribute.WATER_MOVEMENT_EFFICIENCY, 1, Operation.ADD_NUMBER);
        setRoleBonus(player, Attribute.FALL_DAMAGE_MULTIPLIER, -0.9, Operation.MULTIPLY_SCALAR_1);
    }

    @EventHandler
    public void onSprint(PlayerToggleSprintEvent event) {
        if (gameManager.getRole(event.getPlayer()) instanceof ScoutRole) {
            setSpeedBonus(event.getPlayer(), SPRINT, event.isSprinting() ? 1 : 0);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExhaustion(EntityExhaustionEvent event) {
        if (event.getEntity() instanceof Player player && gameManager.getRole(player) instanceof ScoutRole) {
            event.setExhaustion(event.getExhaustion() / 2);
        }
    }

    /** Food that wouldn't fit in a normal hunger bar isn't wasted. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        FoodProperties food = event.getItem().getData(DataComponentTypes.FOOD);
        if (food == null || !(gameManager.getRole(player) instanceof ScoutRole)) return;

        float leftOver = Math.max(0, player.getFoodLevel() + food.nutrition() - 20);
        float saturation = Math.min(MAX_SATURATION, player.getSaturation() + food.saturation() + leftOver);
        // Eating limits saturation to the hunger bar, so do this afterwards
        Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("worldresetondeath"), () -> player.setSaturation(saturation));
    }

    @Override
    public boolean canDoubleJump() {
        return true;
    }

    @Override
    public boolean hasHalfInventory() {
        return true;
    }

    @Override
    public Material favoriteFood() {
        return Material.APPLE;
    }

    @Override
    public List<String> summary() {
        return List.of("+ Runs and swims 2x as fast", "+ Hardly any fall damage", "+ Gets hungry half as fast", "- Half the inventory");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Sprints and swims twice as fast, and can double jump",
            "Takes 90% less fall damage",
            "Gets hungry half as fast, and can store an extra hunger bar");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Half the inventory space");
    }
}
