package com.whymertech.worldresetondeath.roles;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;

import com.whymertech.worldresetondeath.GameManager;

/** Heals other players by eating what they like. */
public class GluttonRole extends GenericRole implements Listener {

    private static final double HEALS = 8;
    private static final int FILLS = 4;
    private static final double HEALS_SELF = 2;
    /** Between any two favorite foods. */
    private static final int FAVORITE_TICKS = 60;

    public GluttonRole(GameManager gameManager) {
        super(gameManager);
    }

    public GluttonRole(Player player) {
        super(player);
    }

    @Override
    public String name() {
        return "Glutton";
    }

    @Override
    public void preparePlayer() {
        giveBaseSword();
        giveBaseAxe();
        giveBasePickaxe();
        giveBaseShovel();
        player.getInventory().addItem(new ItemStack(Material.ROTTEN_FLESH, 10));
    }

    /** Most favorite foods can't normally be eaten, and the others only when hungry, so this does it instead. */
    @EventHandler
    public void onUseFavorite(PlayerInteractEvent event) {
        Player glutton = event.getPlayer();
        ItemStack item = event.getItem();
        if (event.getAction() != Action.RIGHT_CLICK_AIR || item == null) return; // On a block it might be meant to be placed
        if (!(gameManager.getRole(glutton) instanceof GluttonRole) || !gameManager.canUseAbilities(glutton)) return;

        Material food = item.getType();
        if (fans(glutton, food).isEmpty()) return;

        event.setCancelled(true);
        if (glutton.hasCooldown(food)) return;

        item.subtract();
        glutton.setFoodLevel(Math.min(20, glutton.getFoodLevel() + FILLS));
        glutton.setSaturation(Math.min(glutton.getFoodLevel(), glutton.getSaturation() + FILLS));
        glutton.getWorld().playSound(glutton.getLocation(), Sound.ENTITY_GENERIC_EAT, 1.0f, 1.0f);
        heal(glutton, HEALS_SELF);
        healFans(glutton, food);
    }

    /** Eating something normally counts too. If nobody likes it, this tells them what somebody does like. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        Player glutton = event.getPlayer();
        if (!event.getItem().getType().isEdible() || !(gameManager.getRole(glutton) instanceof GluttonRole)) return;
        heal(glutton, HEALS_SELF);
        if (healFans(glutton, event.getItem().getType())) return;

        List<Player> teammates = gameManager.getTeammates(glutton);
        if (teammates.isEmpty()) return;
        Player teammate = teammates.get(ThreadLocalRandom.current().nextInt(teammates.size()));
        glutton.sendActionBar(Component.text(teammate.getName() + "'s favorite food: ", NamedTextColor.YELLOW)
            .append(Component.translatable(gameManager.getRole(teammate).favoriteFood().translationKey(), NamedTextColor.GOLD)));
    }

    /** Teammates whose favorite food this is. */
    private List<Player> fans(Player glutton, Material food) {
        return gameManager.getTeammates(glutton).stream()
            .filter(player -> gameManager.getRole(player).favoriteFood() == food).toList();
    }

    private boolean healFans(Player glutton, Material food) {
        List<Player> fans = fans(glutton, food);
        for (Player fan : fans) {
            heal(fan, HEALS);
            fan.getWorld().spawnParticle(Particle.HEART, fan.getEyeLocation(), 6, 0.5, 0.3, 0.5);
            fan.playSound(fan.getLocation(), Sound.ENTITY_PLAYER_BURP, 1.0f, 1.0f);
            fan.sendActionBar(Component.text(glutton.getName() + " ate your favorite food and healed you", NamedTextColor.GREEN));
            glutton.sendActionBar(Component.text("You healed " + fan.getName(), NamedTextColor.GREEN));
        }
        if (fans.isEmpty()) return false;

        for (Player teammate : gameManager.getTeammates(glutton)) {
            glutton.setCooldown(gameManager.getRole(teammate).favoriteFood(), FAVORITE_TICKS);
        }
        return true;
    }

    @EventHandler(ignoreCancelled = true)
    public void onExhaustion(EntityExhaustionEvent event) {
        if (event.getEntity() instanceof Player player && gameManager.getRole(player) instanceof GluttonRole) {
            event.setExhaustion(event.getExhaustion() * 2);
        }
    }

    @Override
    public Material favoriteFood() {
        return Material.PUMPKIN_PIE;
    }

    @Override
    public List<String> summary() {
        return List.of("+ Heals others by eating", "+ No matter how far away", "+ Meals heal you 1 heart too", "- Gets hungry twice as fast");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Right-click the air with another player's favorite food to eat it and heal them 4 hearts, no matter how far away",
            "Eating anything else tells you what someone's favorite is",
            "You can eat favorites even if they aren't really food",
            "Every meal heals you 1 heart too");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Gets hungry twice as fast",
            "Has to wait 3 seconds between favorite foods");
    }
}
