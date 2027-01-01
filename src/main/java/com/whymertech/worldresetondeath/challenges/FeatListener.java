package com.whymertech.worldresetondeath.challenges;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Statistic;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerStatisticIncrementEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionType;

import com.whymertech.worldresetondeath.Plugin;

/** Notices when players do something that counts towards a {@link Feat}. */
public class FeatListener implements Listener {

    private static final NamespacedKey COUNTED = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "counted_as_trapped");
    private static final double TRAP_RANGE = 16;
    private static final double TWO_HEARTS = 4;
    private static final double ONE_HEART = 2;
    private static final int TOP_OF_THE_WORLD = 319;
    private static final double FASTEST = 60; // Blocks a second. Anything more is a teleport
    private static final Set<PotionType> NOT_REALLY_POTIONS = Set.of(PotionType.WATER, PotionType.AWKWARD, PotionType.MUNDANE, PotionType.THICK);

    private final Unlocks unlocks;
    private final Arenas arenas;
    private final Map<UUID, Location> lastLocations = new HashMap<>();
    private final Map<UUID, Double> partOfABlock = new HashMap<>();
    private final Set<UUID> nearlyDead = new HashSet<>();

    public FeatListener(Unlocks unlocks, Arenas arenas) {
        this.unlocks = unlocks;
        this.arenas = arenas;
    }

    public void start(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> Bukkit.getOnlinePlayers().forEach(this::everySecond), 20, 20);
    }

    private void everySecond(Player player) {
        UUID uuid = player.getUniqueId();
        Location now = player.getLocation();
        Location before = lastLocations.put(uuid, now);

        if (unlocks.isWorkingOn(player, Feat.SCOUT) && before != null && now.getWorld().equals(before.getWorld())) {
            double distance = Math.hypot(now.getX() - before.getX(), now.getZ() - before.getZ());
            if (distance <= FASTEST) {
                double total = partOfABlock.getOrDefault(uuid, 0.0) + distance;
                partOfABlock.put(uuid, total % 1);
                if (total >= 1) unlocks.addProgress(player, Feat.SCOUT, (int) total);
            }
        }
        if (unlocks.isWorkingOn(player, Feat.TRAIL_BLAZER)) {
            unlocks.addDifferent(player, Feat.TRAIL_BLAZER, now.getBlock().getBiome().getKey().toString());
        }
        if (now.getY() >= TOP_OF_THE_WORLD) {
            unlocks.addProgress(player, Feat.THE_HAT, 1);
        }
        if (nearlyDead.contains(uuid) && player.getHealth() >= player.getAttribute(Attribute.MAX_HEALTH).getValue()) {
            nearlyDead.remove(uuid);
            unlocks.addProgress(player, Feat.BLOOD_MEDIC, 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        LivingEntity mob = event.getEntity();
        Player killer = mob.getKiller();
        if (!(mob instanceof Enemy) || killer == null || Arenas.isArenaMob(mob)) return;

        if (killer.isSneaking()) unlocks.addProgress(killer, Feat.ROGUE, 1);
        if (killer.isInWater()) unlocks.addProgress(killer, Feat.DROWNED, 1);
        if (Tag.ENTITY_TYPES_UNDEAD.isTagged(mob.getType())) unlocks.addProgress(killer, Feat.UNDEAD, 1);
        if (killer.getHealth() <= TWO_HEARTS) unlocks.addProgress(killer, Feat.BARBARIAN, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(PlayerStatisticIncrementEvent event) {
        if (event.getStatistic() == Statistic.CRAFT_ITEM && isMetalGear(event.getMaterial())) {
            unlocks.addProgress(event.getPlayer(), Feat.BLACKSMITH, event.getNewValue() - event.getPreviousValue());
        }
    }

    private static boolean isMetalGear(Material material) {
        String name = material.name();
        return (name.startsWith("IRON_") || name.startsWith("DIAMOND_")) && material.getMaxDurability() > 0;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        unlocks.addProgress(event.getEnchanter(), Feat.ENCHANTER, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTakePotion(InventoryClickEvent event) {
        if (!(event.getClickedInventory() instanceof BrewerInventory) || event.getSlot() > 2 || event.getCurrentItem() == null) return;
        if (!(event.getCurrentItem().getItemMeta() instanceof PotionMeta potion)) return;
        PotionType type = potion.getBasePotionType();
        if (type == null || NOT_REALLY_POTIONS.contains(type)) return;
        // Longer and stronger ones are still the same potion
        String name = type.name().replace("LONG_", "").replace("STRONG_", "");
        unlocks.addDifferent((Player) event.getWhoClicked(), Feat.MAD_SCIENTIST, name);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !unlocks.isWorkingOn(player, Feat.BLOOD_MEDIC)) return;
        double left = player.getHealth() - event.getFinalDamage();
        if (left > 0 && left <= ONE_HEART) nearlyDead.add(player.getUniqueId());
    }

    /** Being brought back to life isn't the same as recovering. */
    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        nearlyDead.remove(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrap(VehicleEnterEvent event) {
        if (!(event.getVehicle() instanceof Boat || event.getVehicle() instanceof Minecart)) return;
        if (!(event.getEntered() instanceof Mob mob) || mob.getPersistentDataContainer().has(COUNTED)) return;
        mob.getNearbyEntities(TRAP_RANGE, TRAP_RANGE, TRAP_RANGE).stream()
            .filter(Player.class::isInstance).map(Player.class::cast)
            .filter(player -> unlocks.isWorkingOn(player, Feat.TRAPPER))
            .min(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(mob.getLocation())))
            .ifPresent(player -> {
                mob.getPersistentDataContainer().set(COUNTED, PersistentDataType.BOOLEAN, true);
                unlocks.addProgress(player, Feat.TRAPPER, 1);
            });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        if (event.getItem().getType().isEdible()) {
            unlocks.addDifferent(event.getPlayer(), Feat.GLUTTON, event.getItem().getType().name());
        }
    }

    /** Blocks in an arena don't count, because those are borrowed or come right back. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (arenas.isInArena(event.getBlock())) return;
        unlocks.addProgress(event.getPlayer(), Feat.BUILDER, 1);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastLocations.remove(event.getPlayer().getUniqueId());
        nearlyDead.remove(event.getPlayer().getUniqueId());
    }
}
