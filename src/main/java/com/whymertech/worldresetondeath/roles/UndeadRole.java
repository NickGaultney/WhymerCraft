package com.whymertech.worldresetondeath.roles;

import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.EventPriority;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.damage.DamageType;
import org.bukkit.damage.DamageSource;
import com.whymertech.worldresetondeath.listeners.MeleeDamageListener;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.Arenas;

import org.bukkit.Bukkit;
import org.bukkit.Location;

public class UndeadRole extends GenericRole implements Listener {

    public double health = 20.0;

    private static final double NIGHT_DAMAGE = 2;
    private static final int SUNSET = 12300;
    /** A new leather helmet lasts about 9 minutes in the sun, which is nearly a whole day. */
    private static final int SECONDS_PER_HELMET_DAMAGE = 10;

    private int sunSeconds = 0;
    private boolean turningPotion = false;

    public UndeadRole(GameManager gameManager) {
        super(gameManager);
    }

    public UndeadRole(Player player) {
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
    }

    @Override
    public void resetPlayer() {
        super.resetPlayer();
    }

    @Override
    public String name() {
        return "Undead";
    }

    public void giveItems() {
        ItemStack rottenFlesh = new ItemStack(Material.ROTTEN_FLESH, 32);

        giveBasePickaxe();
        giveBaseAxe();
        giveBaseShovel();

        super.player.getInventory().addItem(rottenFlesh);
        super.player.getInventory().setHelmet(new ItemStack(Material.LEATHER_HELMET)); // On their head right away, because runs start in daylight
    }

    @EventHandler
    public void onEntityTarget(EntityTargetLivingEntityEvent event) {
        if (event.getTarget() instanceof Player) {
            Player player = (Player) event.getTarget();
            Role playerRole = gameManager.getRole(player);

            if (playerRole != null && playerRole instanceof UndeadRole) {
                if (event.getEntity().hasMetadata("attackUndead") || Arenas.isArenaMob(event.getEntity())) return;

                if (event.getEntity() instanceof Enemy) {
                    event.setCancelled(true);
                }
            }
        }
    }
    
    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        // Check if the damager is a player
        if (event.getDamager() instanceof Player) {
            Player player = (Player) event.getDamager();
            Role playerRole = gameManager.getRole(player);

            if (playerRole == null) return;

            // Check if the player has the "undead" role
            if (playerRole instanceof UndeadRole) {
                // Get nearby entities within a certain radius
                double radius = 20.0; // Adjust the radius as needed
                for (Entity entity : player.getNearbyEntities(radius, radius, radius)) {
                    // Check if the entity is a mob and not already targeting the player
                    if (entity instanceof Mob) {
                        Mob mob = (Mob) entity;
                        if (mob.getTarget() != player) {
                            mob.setTarget(player); // Make the mob hostile towards the player
                            mob.setMetadata("attackUndead", new FixedMetadataValue(Bukkit.getPluginManager().getPlugin("worldresetondeath"), true));
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    public void onPlayerConsume(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        Role playerRole = gameManager.getRole(player);

        if (playerRole == null) return;

        // Check if the player has the Undead role
        if (playerRole instanceof UndeadRole) {
            Material food = event.getItem().getType();

            if (food == Material.ROTTEN_FLESH) {
                // If the player is eating Rotten Flesh, remove any hunger debuff
                new BukkitRunnable() {
                    @Override
                    public void run() {
                        player.removePotionEffect(PotionEffectType.HUNGER);
                        player.setSaturation((player.getSaturation() + 12));
                        player.setFoodLevel(player.getFoodLevel() + 4);
                    }
                }.runTaskLater(Bukkit.getPluginManager().getPlugin("worldresetondeath"), 1L); // Delay to give time for hunger effect to be fully processed
                
            } else {
                // Apply the hunger debuff for any other food
                player.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, 600, 4));
            }
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Role playerRole = gameManager.getRole(player);

        if (playerRole == null) return;
        
        // Assuming you have a method to check if a player has the undead role
        if (playerRole instanceof UndeadRole) {
            if (isInSun(player) && !isProtected(player)) {
                // The player should burn in the sunlight
                player.setFireTicks(20 * 3); // Burn the player for 5 seconds
            }
        }
    }

    private static boolean isInSun(Player player) {
        boolean isDaytime = Bukkit.getWorld(GameManager.WORLD_NAME).getTime() < SUNSET;
        return isDaytime && player.getLocation().getBlock().getLightFromSky() >= 15;
    }

    /** Only by something that can wear out, so not by a pumpkin. */
    private static boolean isProtected(Player player) {
        ItemStack helmet = player.getInventory().getHelmet();
        return helmet != null && helmet.getType().getMaxDurability() > 0;
    }

    @Override
    public void everySecond() {
        if (isInSun(player) && isProtected(player) && ++sunSeconds % SECONDS_PER_HELMET_DAMAGE == 0) {
            player.damageItemStack(EquipmentSlot.HEAD, 1);
        }
    }

    /** Only in the overworld, because the other worlds have no night. Arena monsters have their own difficulty. */
    @EventHandler(ignoreCancelled = true)
    public void onNightHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || !MeleeDamageListener.isMelee(event)) return;
        if (!(gameManager.getRole(player) instanceof UndeadRole) || Arenas.isArenaMob(event.getEntity())) return;
        if (player.getWorld().getName().equals(GameManager.WORLD_NAME) && player.getWorld().getTime() >= SUNSET) {
            event.setDamage(event.getDamage() * NIGHT_DAMAGE);
        }
    }

    /** Healing potions heal 4 where Harming potions do 6 damage, just like for other undead mobs. */
    @EventHandler(ignoreCancelled = true)
    public void onHealingPotion(EntityRegainHealthEvent event) {
        if (event.getRegainReason() != EntityRegainHealthEvent.RegainReason.MAGIC) return;
        if (!(event.getEntity() instanceof Player player) || !(gameManager.getRole(player) instanceof UndeadRole)) return;

        event.setCancelled(true);
        turningPotion = true;
        try {
            player.damage(event.getAmount() * 1.5, DamageSource.builder(DamageType.MAGIC).build());
        } finally {
            turningPotion = false;
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHarmingPotion(EntityDamageEvent event) {
        if (turningPotion || !MeleeDamageListener.isMagic(event) || !(event.getEntity() instanceof Player player)) return;
        if (!(gameManager.getRole(player) instanceof UndeadRole)) return;

        // Evokers and guardians do magic damage too
        Entity source = event.getDamageSource().getDirectEntity();
        if (source != null && !source.equals(player) && !(source instanceof ThrownPotion) && !(source instanceof AreaEffectCloud) && !(source instanceof AbstractArrow)) return;
        event.setCancelled(true);
        heal(player, event.getDamage() / 1.5);
    }

    @Override
    public Material favoriteFood() {
        return Material.NETHER_WART;
    }

    @Override
    public List<String> summary() {
        return List.of("+ Mobs leave you alone", "+ Eats rotten flesh", "+ Hits twice as hard at night", "- Burns without a helmet", "- Other food is bad for you");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Hostile mobs ignore you until you attack something",
            "Rotten flesh is a good meal, with no hunger effect",
            "Hits twice as hard at night in the overworld, except in arenas",
            "Harming potions heal you");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Burns in daylight, unless you wear a helmet. The sun slowly wears it out",
            "Healing potions hurt you, but Regeneration still works",
            "Any other food makes you hungrier");
    }
}
