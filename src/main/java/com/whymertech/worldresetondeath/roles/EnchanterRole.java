package com.whymertech.worldresetondeath.roles;

import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.Listener;
import org.bukkit.event.EventPriority;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Event;
import org.bukkit.Sound;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.Component;
import java.util.concurrent.ThreadLocalRandom;
import java.util.UUID;
import java.util.Map;
import java.util.HashMap;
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

public class EnchanterRole extends GenericRole implements Listener {

    private static final int LEVELS = 10;
    private static final int REROLL_COOLDOWN = 5 * 60 * 20;

    private final Map<UUID, Integer> lastRerolls = new HashMap<>();

    public double health = 20.0;

    public EnchanterRole(GameManager gameManager) {
        super(gameManager);
    }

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
        player.setLevel(LEVELS);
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

    private void removeWeakness() {
        PotionEffect weakness = player.getPotionEffect(PotionEffectType.WEAKNESS);
        if (weakness != null && weakness.isInfinite()) player.removePotionEffect(PotionEffectType.WEAKNESS);
    }

    /** They used to have Weakness instead of hitting weaker, and may still have it from before an update. */
    @Override
    public void everySecond() {
        removeWeakness();
    }

    @Override
    public double meleeDamage() {
        return 0.75;
    }

    /** Sneaking and right-clicking an enchanting table changes what it offers. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onReroll(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock().getType() != Material.ENCHANTING_TABLE) return;
        if (!player.isSneaking() || event.useInteractedBlock() == Event.Result.DENY || !(gameManager.getRole(player) instanceof EnchanterRole)) return;

        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;

        int now = Bukkit.getCurrentTick();
        int left = REROLL_COOLDOWN - (now - lastRerolls.getOrDefault(player.getUniqueId(), now - REROLL_COOLDOWN));
        if (left > 0) {
            int seconds = (left + 19) / 20;
            player.sendActionBar(Component.text(String.format("New enchantments in %d:%02d", seconds / 60, seconds % 60), NamedTextColor.YELLOW));
            return;
        }
        lastRerolls.put(player.getUniqueId(), now);
        player.setEnchantmentSeed(ThreadLocalRandom.current().nextInt());
        player.sendActionBar(Component.text("The table offers new enchantments", NamedTextColor.LIGHT_PURPLE));
        player.getWorld().playSound(event.getClickedBlock().getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1.0f, 1.2f);
    }

    public void giveItems() {
        ItemStack bookShelves = new ItemStack(Material.BOOKSHELF, 15);

        giveBaseSword();
        giveBasePickaxe();
        giveBaseAxe();
        giveBaseShovel();

        super.player.getInventory().addItem(new ItemStack(Material.ENCHANTING_TABLE), bookShelves, new ItemStack(Material.BOOK, 10), new ItemStack(Material.LAPIS_LAZULI, 16));
    }

    @Override
    public Material favoriteFood() {
        return Material.COCOA_BEANS;
    }

    @Override
    public List<String> summary() {
        return List.of("+ Enchants without levels", "+ Starts with a full setup", "+ Can change what it offers", "- Weak in melee");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Enchanting costs no levels",
            "Starts with an enchanting table, 15 bookshelves, 10 books, 16 lapis and 10 levels",
            "Sneak and right-click an enchanting table for new enchantments, once every 5 minutes");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Hits 25% weaker in melee");
    }
}
