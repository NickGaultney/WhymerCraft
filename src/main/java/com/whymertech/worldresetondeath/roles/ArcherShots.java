package com.whymertech.worldresetondeath.roles;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.AbstractArrow.PickupStatus;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.ComplexEntityPart;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;

/** The different ways an Archer can shoot a bow. */
public class ArcherShots implements Listener {

    /**
     * @param damage   for each arrow, compared to a normal one
     * @param cooldown in ticks, before the bow can be drawn again
     */
    public enum Mode {
        SINGLE("Single Shot", 0.25, 3),
        VOLLEY("Volley", 1, 100),
        SPREAD("Spread Shot", 0.7, 100),
        CROSSBOW("Crossbow Shot", 2.7, 100); // Its arrow also flies 1.5x faster, which makes it hit 4x harder in total

        private final String title;
        private final double damage;
        private final int cooldown;

        Mode(String title, double damage, int cooldown) {
            this.title = title;
            this.damage = damage;
            this.cooldown = cooldown;
        }
    }

    private static final double FULL_SPEED = 3.0; // Of an arrow from a fully drawn bow, in blocks per tick
    private static final int VOLLEY_ARROWS = 5;
    private static final int VOLLEY_INTERVAL = 3;
    private static final int SPREAD_ARROWS = 7;
    private static final double SPREAD_ANGLE = 6; // Between two arrows, in degrees
    private static final double LONG_SHOT_DISTANCE = 25;
    private static final double LONG_SHOT_DAMAGE = 1.25;
    private static final double CROSSBOW_SPEED = 1.5;
    private static final double CROSSBOW_KNOCKBACK = 1.2;

    private static final NamespacedKey MODE = new NamespacedKey("worldresetondeath", "archer_shot");

    private final GameManager gameManager;
    private final Map<UUID, Mode> modes = new HashMap<>();

    public ArcherShots(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public Mode getMode(Player player) {
        return modes.getOrDefault(player.getUniqueId(), Mode.SINGLE);
    }

    private boolean isArcher(Player player) {
        return gameManager.getRole(player) instanceof ArcherRole;
    }

    // ---------------------------------------------------------------- Switching

    @EventHandler(ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (player.getInventory().getItemInMainHand().getType() != Material.BOW || !isArcher(player)) return;

        event.setCancelled(true);
        Mode[] all = Mode.values();
        int step = player.isSneaking() ? all.length - 1 : 1;
        modes.put(player.getUniqueId(), all[(getMode(player).ordinal() + step) % all.length]);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.5f);
        showMode(player);
        SkillEvent.call(player, SkillEvent.Skill.SWITCH_SHOT);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHoldBow(PlayerItemHeldEvent event) {
        ItemStack item = event.getPlayer().getInventory().getItem(event.getNewSlot());
        if (item != null && item.getType() == Material.BOW && isArcher(event.getPlayer())) {
            showMode(event.getPlayer());
        }
    }

    private void showMode(Player player) {
        player.sendActionBar(Component.text(getMode(player).title, NamedTextColor.GOLD)
            .append(Component.text("  (", NamedTextColor.GRAY))
            .append(Component.keybind("key.swapOffhand", NamedTextColor.GRAY))
            .append(Component.text(" to switch)", NamedTextColor.GRAY)));
    }

    // ---------------------------------------------------------------- Shooting

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player) || !(event.getProjectile() instanceof AbstractArrow arrow)) return;
        ItemStack bow = event.getBow();
        if (bow == null || bow.getType() != Material.BOW || !isArcher(player)) return;

        Mode mode = getMode(player);
        double speed = event.getForce() * FULL_SPEED;
        boolean critical = arrow.isCritical();
        mark(arrow, mode);

        switch (mode) {
            case SINGLE -> {
                // Always at full power, so there's no need to draw the bow all the way
                arrow.setVelocity(direction(player, 0).multiply(FULL_SPEED));
                arrow.setCritical(true);
            }
            case VOLLEY -> {
                ItemStack usedBow = bow.clone();
                for (int i = 1; i < VOLLEY_ARROWS; i++) {
                    Bukkit.getScheduler().runTaskLater(Bukkit.getPluginManager().getPlugin("worldresetondeath"), () -> {
                        if (!player.isOnline() || !gameManager.canUseAbilities(player)) return;
                        shootExtra(player, usedBow, mode, direction(player, 0).multiply(speed), critical);
                        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.8f, 1.2f);
                    }, (long) i * VOLLEY_INTERVAL);
                }
            }
            case SPREAD -> {
                for (int i = 1; i <= SPREAD_ARROWS / 2; i++) {
                    shootExtra(player, bow, mode, direction(player, i * SPREAD_ANGLE).multiply(speed), critical);
                    shootExtra(player, bow, mode, direction(player, -i * SPREAD_ANGLE).multiply(speed), critical);
                }
            }
            case CROSSBOW -> {
                arrow.setVelocity(arrow.getVelocity().multiply(CROSSBOW_SPEED));
                player.getWorld().playSound(player.getLocation(), Sound.ITEM_CROSSBOW_SHOOT, 1.0f, 0.7f);
                Bukkit.getScheduler().runTaskLater(Bukkit.getPluginManager().getPlugin("worldresetondeath"), () ->
                    player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_END, 1.0f, 1.0f), mode.cooldown);
            }
        }
        player.setCooldown(Material.BOW, mode.cooldown);
    }

    /** Where the player is looking, turned to the side by some degrees. */
    private static Vector direction(Player player, double degrees) {
        Location eyes = player.getEyeLocation();
        Vector direction = eyes.getDirection();
        eyes.setPitch(eyes.getPitch() - 90); // Straight up from their point of view, even when aiming at the ground
        return direction.rotateAroundAxis(eyes.getDirection(), Math.toRadians(degrees));
    }

    private static void shootExtra(Player player, ItemStack bow, Mode mode, Vector velocity, boolean critical) {
        player.getWorld().spawn(player.getEyeLocation().subtract(0, 0.1, 0), Arrow.class, arrow -> {
            arrow.setShooter(player);
            arrow.setWeapon(bow); // So that Power and Punch count
            arrow.setVelocity(velocity);
            arrow.setCritical(critical);
            arrow.setPickupStatus(PickupStatus.CREATIVE_ONLY);
            if (bow.containsEnchantment(Enchantment.FLAME)) arrow.setFireTicks(2000);
            mark(arrow, mode);
        });
    }

    private static void mark(AbstractArrow arrow, Mode mode) {
        arrow.getPersistentDataContainer().set(MODE, PersistentDataType.STRING, mode.name());
    }

    /** Returns null if it wasn't shot by an Archer. */
    private static Mode modeOf(Entity arrow) {
        String mode = arrow.getPersistentDataContainer().get(MODE, PersistentDataType.STRING);
        return mode == null ? null : Mode.valueOf(mode);
    }

    // ---------------------------------------------------------------- Hitting

    /** Mobs can normally only be hurt twice a second, so most of these arrows would bounce off. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow) || modeOf(arrow) == null) return;

        Entity target = event.getHitEntity() instanceof ComplexEntityPart part ? part.getParent() : event.getHitEntity();
        if (target instanceof LivingEntity living && !(target instanceof Player)) {
            living.setNoDamageTicks(0);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof AbstractArrow arrow)) return;
        Mode mode = modeOf(arrow);
        if (mode == null) return;

        Location from = arrow.getOrigin();
        Location to = event.getEntity().getLocation();
        boolean isLongShot = from != null && from.getWorld() == to.getWorld() && from.distance(to) > LONG_SHOT_DISTANCE;
        event.setDamage(event.getDamage() * mode.damage * (isLongShot ? LONG_SHOT_DAMAGE : 1));
        if (mode == Mode.CROSSBOW && event.getEntity() instanceof LivingEntity target) {
            Vector direction = arrow.getVelocity();
            // After the hit, because the normal knockback would replace it
            Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("worldresetondeath"), () -> {
                if (target.isValid()) target.knockback(CROSSBOW_KNOCKBACK, -direction.getX(), -direction.getZ());
            });
        }
    }
}
