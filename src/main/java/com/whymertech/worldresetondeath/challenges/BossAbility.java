package com.whymertech.worldresetondeath.challenges;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.util.Vector;

/** What the bosses can do besides hitting you. The dangerous ones give a warning first, so that players can get away. */
public enum BossAbility {

    /** Calls for help, unless there's enough of it already. */
    SUMMON {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_EVOKER_PREPARE_SUMMON, 2.0f, 1.0f);
            fight.summonHelpers();
        }
    },

    /** Hits the ground, which hurts everyone close to the boss. */
    SLAM {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WARDEN_ROAR, 1.5f, 1.3f);
            boss.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, WARNING_TICKS, 9, false, false));
            circle(boss.getLocation(), SLAM_RADIUS, Particle.CRIT);
            fight.duringFight(boss, WARNING_TICKS, () -> {
                circle(boss.getLocation(), SLAM_RADIUS, Particle.EXPLOSION);
                boss.getWorld().playSound(boss.getLocation(), Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 2.0f, 0.8f);
                for (Player player : fight.fightersNear(boss.getLocation(), SLAM_RADIUS)) {
                    player.damage(5, boss);
                    player.setVelocity(away(boss, player).multiply(0.8).setY(0.6));
                }
            });
        }
    },

    LEAP {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_BREEZE_JUMP, 2.0f, 0.8f);
            Vector toTarget = target.getLocation().subtract(boss.getLocation()).toVector();
            boss.setVelocity(toTarget.multiply(0.18).setY(0.55));
        }
    },

    CHARGE {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1.5f, 1.2f);
            boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 3, false, false));
        }
    },

    /** Runs straight ahead, through anything that's only one block thick. */
    SMASH {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            ((Arena) fight).siege().charge(boss, target);
        }
    },

    /** Arrows in every direction. */
    VOLLEY {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            boss.getWorld().playSound(boss.getLocation(), Sound.ITEM_CROSSBOW_LOADING_END, 2.0f, 0.7f);
            circle(boss.getLocation(), 1.5, Particle.CRIT);
            fight.duringFight(boss, WARNING_TICKS, () -> {
                boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_SKELETON_SHOOT, 2.0f, 0.7f);
                for (int i = 0; i < 16; i++) {
                    Vector direction = new Vector(1, 0.05, 0).rotateAroundY(i * Math.PI / 8);
                    Arrow arrow = boss.launchProjectile(Arrow.class, direction.multiply(1.4));
                    arrow.setDamage(3);
                    arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                }
            });
        }
    },

    POTIONS {
        private static final List<PotionType> BREWS = List.of(PotionType.HARMING, PotionType.POISON, PotionType.SLOWNESS, PotionType.WEAKNESS);

        @Override
        public void use(Fight fight, Mob boss, Player target) {
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WITCH_CELEBRATE, 2.0f, 0.8f);
            for (Player player : fight.fightersNear(boss.getLocation(), FAR)) {
                ItemStack potion = new ItemStack(Material.SPLASH_POTION);
                potion.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(BREWS.get(ThreadLocalRandom.current().nextInt(BREWS.size()))));
                Vector toPlayer = player.getLocation().subtract(boss.getEyeLocation()).toVector();
                boss.launchProjectile(ThrownPotion.class, toPlayer.multiply(0.1).setY(0.35)).setItem(potion);
            }
        }
    },

    /** Cobwebs at everyone's feet. They go away by themselves. */
    WEBS {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            for (Player player : fight.fightersNear(boss.getLocation(), FAR)) {
                Block feet = player.getLocation().getBlock();
                feet.getWorld().playSound(feet.getLocation(), Sound.BLOCK_COBWEB_PLACE, 2.0f, 0.7f);
                circle(feet.getLocation().add(0.5, 0, 0.5), 1, Particle.ITEM_COBWEB);
                fight.duringFight(boss, WARNING_TICKS, () -> fight.placeForAWhile(feet, Material.COBWEB, 100));
            }
        }
    },

    /** Disappears and comes back right behind you. */
    VANISH {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            World world = boss.getWorld();
            world.spawnParticle(Particle.PORTAL, boss.getLocation().add(0, 1, 0), 60, 0.4, 0.8, 0.4, 0.5);
            world.playSound(boss.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 2.0f, 0.8f);
            fight.duringFight(boss, WARNING_TICKS / 2, () -> {
                Location behind = target.getLocation().subtract(target.getLocation().getDirection().setY(0).normalize().multiply(2));
                behind.setPitch(0);
                if (!fight.fits(behind)) return;
                boss.teleport(behind);
                world.playSound(behind, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.8f);
            });
        }
    },

    PULL {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            boss.getWorld().playSound(boss.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_3, 2.0f, 0.7f);
            circle(boss.getLocation(), 2, Particle.SPLASH);
            fight.duringFight(boss, WARNING_TICKS, () -> {
                for (Player player : fight.fightersNear(boss.getLocation(), FAR)) {
                    if (boss.hasLineOfSight(player)) player.setVelocity(away(boss, player).multiply(-1.3).setY(0.35)); // Hide behind something
                }
            });
        }
    },

    LAUNCH {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_BREEZE_INHALE, 2.0f, 0.8f);
            circle(boss.getLocation(), LAUNCH_RADIUS, Particle.CLOUD);
            fight.duringFight(boss, WARNING_TICKS, () -> {
                boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_BREEZE_WIND_BURST, 2.0f, 0.8f);
                for (Player player : fight.fightersNear(boss.getLocation(), LAUNCH_RADIUS)) {
                    player.damage(2, boss);
                    player.setVelocity(away(boss, player).multiply(0.5).setY(1.05));
                }
            });
        }
    },

    /** Fire comes out of the floor where you're standing. Keep moving. */
    ERUPT {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            for (Player player : fight.fightersNear(boss.getLocation(), FAR)) {
                Location spot = player.getLocation();
                spot.getWorld().playSound(spot, Sound.ENTITY_BLAZE_BURN, 2.0f, 0.6f);
                circle(spot, ERUPT_RADIUS, Particle.FLAME);
                fight.duringFight(boss, WARNING_TICKS, () -> {
                    spot.getWorld().spawnParticle(Particle.LAVA, spot, 40, 1, 0.5, 1);
                    spot.getWorld().playSound(spot, Sound.ITEM_FIRECHARGE_USE, 2.0f, 0.6f);
                    for (Player burned : fight.fightersNear(spot, ERUPT_RADIUS)) {
                        burned.damage(4, boss);
                        burned.setFireTicks(Math.max(burned.getFireTicks(), 60));
                    }
                });
            }
        }
    },

    /** Takes health from whoever is close, and keeps it. */
    DRAIN {
        @Override
        public void use(Fight fight, Mob boss, Player target) {
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 1.5f, 1.4f);
            circle(boss.getLocation(), DRAIN_RADIUS, Particle.CRIMSON_SPORE);
            fight.duringFight(boss, WARNING_TICKS, () -> {
                for (Player player : fight.fightersNear(boss.getLocation(), DRAIN_RADIUS)) {
                    player.damage(3, boss);
                    boss.heal(10);
                    boss.getWorld().spawnParticle(Particle.DUST, player.getLocation().add(0, 1, 0), 25, 0.4, 0.5, 0.4, new Particle.DustOptions(Color.RED, 1.5f));
                }
            });
        }
    };

    private static final int WARNING_TICKS = 24;
    private static final double SLAM_RADIUS = 5;
    private static final double LAUNCH_RADIUS = 6;
    private static final double ERUPT_RADIUS = 2;
    private static final double DRAIN_RADIUS = 6;
    private static final double FAR = 40; // All of the arena

    public abstract void use(Fight fight, Mob boss, Player target);

    private static void circle(Location center, double radius, Particle particle) {
        int points = (int) (radius * 10);
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            center.getWorld().spawnParticle(particle, center.clone().add(Math.cos(angle) * radius, 0.2, Math.sin(angle) * radius), 1, 0, 0, 0, 0);
        }
    }

    /** One block long and level, or nothing if they're in the same place. */
    private static Vector away(Mob boss, Player player) {
        Vector away = player.getLocation().subtract(boss.getLocation()).toVector().setY(0);
        return away.lengthSquared() < 0.01 ? new Vector() : away.normalize();
    }
}
