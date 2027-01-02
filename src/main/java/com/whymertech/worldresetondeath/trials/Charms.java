package com.whymertech.worldresetondeath.trials;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.building.LentItems;

/** The charms that do something when you right-click with them. */
final class Charms implements Listener {

    private static final NamespacedKey ENDLESS = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "endless_pearl");
    private static final int BLINK_SECONDS = 10;
    private static final int BLINK_SECONDS_IN_TRIAL = 6;
    private static final double BLINK_DISTANCE = 8;
    private static final double BLINK_LEAST = 1;
    private static final int DEEPEST_FALL = 10;
    private static final int PEARL_SECONDS = 15;
    private static final int PEARL_SECONDS_IN_TRIAL = 4;
    private static final int LUNCH_SECONDS = 120;

    private final GameManager gameManager;
    private final Trials trials;
    private final Relics relics;
    private final Backpack backpack;
    private final RaidHorn horn;
    private final Seeker seeker;
    /** The tick in which someone arrived with an endless pearl. */
    private final Map<UUID, Integer> arrived = new HashMap<>();

    Charms(GameManager gameManager, Trials trials, Relics relics, Backpack backpack, RaidHorn horn, Seeker seeker) {
        this.gameManager = gameManager;
        this.trials = trials;
        this.relics = relics;
        this.backpack = backpack;
        this.horn = horn;
        this.seeker = seeker;
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        Relic relic = Relic.of(item);
        if (relic == null || relic.kind() != Relic.Kind.CHARM || !event.getAction().isRightClick()) return;
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.isCancelled()) return; // That click was for something in a trial
        Player player = event.getPlayer();
        // Opening a chest or a door goes first, like with any other item
        boolean opens = event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock().getType().isInteractable() && !player.isSneaking();
        event.setUseItemInHand(Event.Result.DENY);
        if (opens || !gameManager.canUseAbilities(player) || !relics.isUsable(player, item, relic)) return;
        if (!trials.allows(player, relic)) {
            player.sendActionBar(Component.text("That doesn't work here", NamedTextColor.RED));
            return;
        }
        int wait = player.getCooldown(item);
        if (wait > 0) {
            player.sendActionBar(Component.text("Ready in " + (wait + 19) / 20 + "s", NamedTextColor.RED));
            return;
        }

        boolean lent = LentItems.isLent(item);
        int seconds = switch (relic) {
            case BLINK_STONE -> blink(player) ? lent ? BLINK_SECONDS_IN_TRIAL : BLINK_SECONDS : 0;
            case ENDLESS_PEARL -> {
                throwPearl(player);
                yield lent ? PEARL_SECONDS_IN_TRIAL : PEARL_SECONDS;
            }
            case ENDLESS_LUNCHBOX -> eat(player) ? LUNCH_SECONDS : 0;
            case BACKPACK -> {
                if (gameManager.isTraining(player)) player.openInventory(gameManager.getTraining().backpackOf(player));
                else backpack.open(player);
                yield 0;
            }
            case RAID_HORN -> {
                if (gameManager.isTraining(player)) player.sendMessage(Component.text("In a run, this starts a raid right where you are. Only once per run, so warn the others first!", NamedTextColor.YELLOW));
                else horn.blow(player);
                yield 0;
            }
            case SEEKERS_COMPASS -> {
                if (gameManager.isTraining(player)) player.sendMessage(Component.text("There's nothing to find here. In a run, it points to the nearest place that has what you need.", NamedTextColor.YELLOW));
                else seeker.search(player, item);
                yield 1;
            }
            default -> 0;
        };
        if (seconds > 0) player.setCooldown(item, seconds * 20);
    }

    // ---------------------------------------------------------------- Blink

    /** Returns whether there was anywhere to go. */
    private static boolean blink(Player player) {
        Location from = player.getLocation();
        Location to = findBlink(from, player.getBoundingBox());
        if (to == null) {
            player.sendActionBar(Component.text("There's nowhere to go that way", NamedTextColor.RED));
            return false;
        }
        player.leaveVehicle();
        player.setFallDistance(0);
        player.teleport(to);
        World world = from.getWorld();
        world.spawnParticle(Particle.REVERSE_PORTAL, from.clone().add(0, 1, 0), 40, 0.3, 0.6, 0.3, 0.05);
        world.spawnParticle(Particle.REVERSE_PORTAL, to.clone().add(0, 1, 0), 40, 0.3, 0.6, 0.3, 0.05);
        world.playSound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.5f);
        return true;
    }

    /** As far as possible without going through anything, and never somewhere deadly. */
    static Location findBlink(Location from, BoundingBox body) {
        double yaw = Math.toRadians(from.getYaw());
        Vector direction = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        Location best = null;
        for (double distance = 0.25; distance <= BLINK_DISTANCE; distance += 0.25) {
            Vector way = direction.clone().multiply(distance);
            BoundingBox there = body.clone().shift(way).expand(-0.01);
            if (from.getWorld().hasCollisionsIn(there)) break;
            Location spot = from.clone().add(way);
            if (distance >= BLINK_LEAST && isSafe(spot)) best = spot;
        }
        return best;
    }

    private static boolean isSafe(Location spot) {
        Block block = spot.getBlock();
        for (int down = 0; down <= DEEPEST_FALL; down++) {
            Block below = block.getRelative(0, -down, 0);
            if (below.getType() == Material.LAVA) return false;
            if (!below.isPassable() || below.getType() == Material.WATER) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- Pearls

    private static void throwPearl(Player player) {
        player.launchProjectile(EnderPearl.class, null, pearl -> pearl.getPersistentDataContainer().set(ENDLESS, PersistentDataType.BOOLEAN, true));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ENDER_PEARL_THROW, 0.5f, 0.5f);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArrive(ProjectileHitEvent event) {
        if (event.getEntity() instanceof EnderPearl pearl && pearl.getPersistentDataContainer().has(ENDLESS) && pearl.getShooter() instanceof Player player) {
            arrived.put(player.getUniqueId(), Bukkit.getCurrentTick());
        }
    }

    private boolean isArriving(Player player) {
        return arrived.getOrDefault(player.getUniqueId(), -1) == Bukkit.getCurrentTick();
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && event.getDamageSource().getDamageType() == DamageType.ENDER_PEARL && isArriving(player)) event.setCancelled(true);
    }

    /** Ordinary pearls sometimes leave an endermite. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.ENDER_PEARL && event.getEntity().getWorld().getPlayers().stream().anyMatch(this::isArriving)) event.setCancelled(true);
    }

    // ---------------------------------------------------------------- Lunch

    private static boolean eat(Player player) {
        if (player.getFoodLevel() >= 20 && player.getSaturation() >= 10) {
            player.sendActionBar(Component.text("You're not hungry", NamedTextColor.YELLOW));
            return false;
        }
        player.setFoodLevel(20);
        player.setSaturation(20);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_BURP, 0.7f, 1);
        player.sendActionBar(Component.text("That was a full meal", NamedTextColor.GREEN));
        return true;
    }
}
