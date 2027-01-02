package com.whymertech.worldresetondeath.listeners;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.CaveSpider;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Spider;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.entity.Projectile;
import org.joml.Random;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.Arenas;
import com.whymertech.worldresetondeath.roles.TrapperRole;

public class MobDamageListener implements Listener {

    private GameManager gameManager;

    public MobDamageListener(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @EventHandler
    public void onExplosionPrime(ExplosionPrimeEvent event) {

        if (event.getEntity() instanceof Enemy && !Arenas.isArenaMob(event.getEntity()) && GameManager.isGameWorld(event.getEntity().getWorld())) {
            event.setRadius(event.getRadius() * (float) gameManager.activeMobMultiplier());
        }
    }

    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (gameManager.activeMobMultiplier() == 1.0 || !GameManager.isGameWorld(event.getEntity().getWorld())) return;
        
        Entity damager = event.getDamager();
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) {
            damager = shooter; // Arrows, fireballs and so on count as the mob that fired them
        }

        // Trials also have golems, which aren't enemies, and fangs, which nobody shoots
        Entity cause = event.getDamageSource().getCausingEntity();
        boolean isFromTrial = cause != null && Arenas.isArenaMob(cause) && Arenas.getsStronger(cause);
        if (isFromTrial || damager instanceof Enemy && !Arenas.isArenaMob(damager)) {
            event.setDamage(event.getDamage() * gameManager.activeMobMultiplier());
        }
    }

    @EventHandler
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (gameManager.activeMobMultiplier() == 1.0 || !GameManager.isGameWorld(event.getEntity().getWorld()) || event.getEntity().getPersistentDataContainer().has(TrapperRole.TRAPPED) || Arenas.isArenaMob(event.getEntity())) return;

        int deathCount = (int) (gameManager.activeMobMultiplier() / 0.25) - 4;

        // Check if the entity is a hostile mob
        if (event.getEntity() instanceof Enemy) {
            LivingEntity mob = event.getEntity();

            if (mob instanceof Creeper) {
                Creeper creeper = (Creeper) event.getEntity();

                // Explosion radius increase moved to the onExplosionPrime event
                //creeper.setExplosionRadius((int) (creeper.getExplosionRadius() * gameManager.activeMobMultiplier()));

                if (gameManager.activeMobMultiplier() <= 4.0) {
                    double tickReduction = deathCount * 2;    // This should come out to 2 ticks less per death. Creepers normally have 30 ticks
                    creeper.setMaxFuseTicks( (int) (creeper.getMaxFuseTicks() - tickReduction));
                } else {
                    creeper.setMaxFuseTicks((creeper.getMaxFuseTicks() - 24));
                }

                if (gameManager.activeMobMultiplier() >= 4.5) {
                    creeper.setPowered(true);
                }

                return;
            }

            if (mob instanceof Zombie || mob instanceof Spider || mob instanceof CaveSpider) {
                AttributeInstance speedAttribute = mob.getAttribute(Attribute.MOVEMENT_SPEED);

                if (speedAttribute != null) {
                    double speedIncrease = (deathCount * 2) / 100.0; // This should come out to an increase of 0.02 per player death
                    // Add to the mob's own speed. Zombies start at 0.23 and spiders at 0.3
                    speedAttribute.setBaseValue(speedAttribute.getBaseValue() + speedIncrease);
                }
            }

            if (mob instanceof Spider) {
                chanceSpawnMob(mob, EntityType.CAVE_SPIDER, deathCount * 2);
            }

            if (mob instanceof Enderman) {
                if (mob.getWorld().getEnvironment() == World.Environment.NETHER) {
                    chanceSpawnMob(mob, EntityType.CREEPER, 100);
                } else {
                    chanceSpawnMob(mob, EntityType.CREEPER, deathCount * 2);
                }
            }

            // Increase health by the multiplier
            AttributeInstance healthAttribute = mob.getAttribute(Attribute.MAX_HEALTH);
            if (healthAttribute != null) {
                healthAttribute.setBaseValue(healthAttribute.getBaseValue() * gameManager.activeMobMultiplier());
                mob.setHealth(healthAttribute.getBaseValue()); // Set current health to new max health
            }
        }
    }

    private void chanceSpawnMob(Entity originalMob, EntityType additionalMob, int chance) {
        Random randomObject = new Random();
        int randomNumber = randomObject.nextInt(100);

        if (chance <= 0) return;

        if (randomNumber < chance) {
            Location mobLocation = originalMob.getLocation();

            originalMob.getWorld().spawnEntity(mobLocation, additionalMob);
        }
    }
}
