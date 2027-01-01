package com.whymertech.worldresetondeath.roles;

import org.bukkit.event.vehicle.VehicleUpdateEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.entity.Boat;
import org.bukkit.GameMode;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import com.whymertech.worldresetondeath.GameManager;

import org.bukkit.Bukkit;
import org.bukkit.Location;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public class FisherManRole extends GenericRole implements Listener {

    /**
     * Something a Fisherman can catch instead of the normal loot.
     *
     * @param chance    how many catches out of 1000 give this
     * @param maxAmount the stack size is random, from 1 up to this
     */
    private record Drop(int chance, Material material, int maxAmount, Map<Enchantment, Integer> enchantments) {
        Drop(int chance, Material material, int maxAmount) {
            this(chance, material, maxAmount, Map.of());
        }
    }

    /** Both the fishing and the /fishing list use this, so they always match. */
    private static final List<Drop> DROPS = List.of(
        new Drop(10, Material.BLAZE_ROD, 8),
        new Drop(10, Material.ENDER_PEARL, 8),
        new Drop(5, Material.NETHER_WART, 8),
        new Drop(5, Material.SPAWNER, 1),
        new Drop(5, Material.SOUL_SAND, 16),
        new Drop(5, Material.FERMENTED_SPIDER_EYE, 4),
        new Drop(5, Material.GUNPOWDER, 32),
        new Drop(1, Material.DIAMOND_BOOTS, 16, Map.of(Enchantment.FEATHER_FALLING, 255)),
        new Drop(1, Material.DIAMOND_SWORD, 4, Map.of(Enchantment.SHARPNESS, 7, Enchantment.LOOTING, 5)),
        new Drop(1, Material.BOW, 4, Map.of(Enchantment.INFINITY, 1, Enchantment.MENDING, 1, Enchantment.POWER, 7)),
        new Drop(1, Material.DIAMOND_PICKAXE, 4, Map.of(Enchantment.EFFICIENCY, 7, Enchantment.FORTUNE, 5)),
        new Drop(1, Material.ENCHANTED_BOOK, 32, Map.of(Enchantment.MENDING, 1)),
        new Drop(1, Material.SKELETON_SPAWN_EGG, 1),
        new Drop(1, Material.IRON_GOLEM_SPAWN_EGG, 1),
        new Drop(1, Material.VILLAGER_SPAWN_EGG, 1),
        new Drop(1, Material.COW_SPAWN_EGG, 1),
        new Drop(1, Material.ANCIENT_DEBRIS, 16)
    );

    private static final String FAR_FROM_WATER = "far_from_water";
    private static final double FAR_FROM_WATER_SLOWDOWN = -0.15;
    private static final int WATER_RADIUS = 8;
    private static final Set<Material> WATER = Set.of(Material.WATER, Material.BUBBLE_COLUMN, Material.KELP,
        Material.KELP_PLANT, Material.SEAGRASS, Material.TALL_SEAGRASS);

    /** In blocks per tick. Boats normally reach 0.4. */
    private static final double TOP_ROWING_SPEED = 0.75;
    private static final double FIRST_ROWING_SPEED = 0.3;
    private static final double ROWING_ACCELERATION = 0.05;
    private static final double GLIDE_FRICTION = 0.9;

    /** How fast each boat rowed by a Fisherman is being pushed right now. */
    private final Map<UUID, Double> boatSpeeds = new HashMap<>();

    private static final int PUFFERFISH_BUFF_TICKS = 30 * 20;
    private static final double HOOKED_DAMAGE = 1.5;

    public double health = 20.0;
    public int speedLevel = 1;

    public FisherManRole(GameManager gameManager) {
        super(gameManager);
    }

    public FisherManRole(Player player) {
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
    }

    @Override
    public String name() {
        return "Fisherman";
    }

    public void giveItems() {
        ItemStack fishingRod = new ItemStack(Material.FISHING_ROD);
        ItemStack boat = new ItemStack(Material.BIRCH_BOAT);

        ItemMeta fishingRodMeta = fishingRod.getItemMeta();
        if (fishingRodMeta != null) {
            fishingRodMeta.addEnchant(Enchantment.MENDING, 1, true);
            fishingRodMeta.addEnchant(Enchantment.LUCK_OF_THE_SEA, 7, true);
            fishingRodMeta.addEnchant(Enchantment.UNBREAKING, 255, true);
            fishingRodMeta.addEnchant(Enchantment.LURE, 5, true);

            // Use PersistentDataContainer to store custom attributes
            NamespacedKey key = new NamespacedKey("worldresetondeath", "custom_attack_damage");
            // Add custom attributes
            AttributeModifier damageModifier = new AttributeModifier(
                    key, 
                    5.0, // Additional attack damage
                    AttributeModifier.Operation.ADD_NUMBER,
                    EquipmentSlotGroup.HAND
            );
            fishingRodMeta.addAttributeModifier(Attribute.ATTACK_DAMAGE, damageModifier);

            fishingRod.setItemMeta(fishingRodMeta);
        }

        giveBaseAxe();
        giveBasePickaxe();
        giveBaseShovel();
        super.player.getInventory().addItem(fishingRod, boat);
    }

    /** Picks what a catch gives, or null to keep the normal loot. */
    public ItemStack rollDrop() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int roll = random.nextInt(1000);

        for (Drop drop : DROPS) {
            roll -= drop.chance();
            if (roll >= 0) continue;

            ItemStack item = new ItemStack(drop.material(), random.nextInt(drop.maxAmount()) + 1);
            drop.enchantments().forEach((enchantment, level) -> {
                if (drop.material() == Material.ENCHANTED_BOOK) {
                    enchantBook(enchantment, level, item);
                } else {
                    enchantItem(enchantment, level, item);
                }
            });
            return item;
        }
        return null;
    }

    /** The chance of every special catch, ready to show in chat. */
    public static List<Component> describeDrops() {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.text("Fisherman drop rates, per catch", NamedTextColor.YELLOW));

        int normalLoot = 1000;
        for (Drop drop : DROPS) {
            normalLoot -= drop.chance();

            Component line = percentage(drop.chance()).append(Component.translatable(drop.material().translationKey(), NamedTextColor.WHITE));
            if (drop.maxAmount() > 1) {
                line = line.append(Component.text(" x1-" + drop.maxAmount(), NamedTextColor.GRAY));
            }
            if (!drop.enchantments().isEmpty()) {
                List<Component> enchantments = new ArrayList<>();
                drop.enchantments().forEach((enchantment, level) ->
                    enchantments.add(enchantment.description().append(Component.text(" " + level))));
                line = line.append(Component.text(" (", NamedTextColor.GRAY)
                    .append(Component.join(JoinConfiguration.commas(true), enchantments))
                    .append(Component.text(")")));
            }
            lines.add(line);
        }
        lines.add(percentage(normalLoot).append(Component.text("Normal fishing loot", NamedTextColor.WHITE)));
        return lines;
    }

    private static Component percentage(int outOfThousand) {
        return Component.text(outOfThousand / 10 + "." + outOfThousand % 10 + "% ", NamedTextColor.AQUA);
    }

    @EventHandler
    public void onPlayerFish(PlayerFishEvent event) {
        // Check if the player caught an item
        if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH) {
            Player player = event.getPlayer();
            Role playRole = super.gameManager.getRole(player);
            // Check if the player has the fisherman role
            if (playRole instanceof FisherManRole) {
                ItemStack drop = rollDrop();
                if (drop != null && event.getCaught() instanceof Item caught) {
                    caught.setItemStack(drop);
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
        if (playerRole instanceof FisherManRole) {
            Material food = event.getItem().getType();

            if (isFish(food)) {
                player.setSaturation((player.getSaturation() + 12));
                player.setFoodLevel(player.getFoodLevel() + 4);

                if (food == Material.PUFFERFISH) {
                    player.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, PUFFERFISH_BUFF_TICKS, 0));
                    player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, PUFFERFISH_BUFF_TICKS, 0));
                }
            } 
        }
    }

    @Override
    public Material favoriteFood() {
        return Material.SUGAR_CANE;
    }

    // Method to check if an item is a type of fish
    private boolean isFish(Material food) {
        if (food == null || food == Material.AIR) {
            return false;
        }
        
        switch (food) {
            case COD:
            case SALMON:
            case TROPICAL_FISH:
            case PUFFERFISH:
            case COOKED_COD:
            case COOKED_SALMON:
                return true;
            default:
                return false;
        }
    }

    @Override
    public boolean canEat(Material food) {
        return isFish(food);
    }

    /** Blocks the poison, hunger and nausea from pufferfish. A Fisherman gets a buff from them instead. */
    @EventHandler
    public void onFoodEffect(EntityPotionEffectEvent event) {
        if (event.getCause() != EntityPotionEffectEvent.Cause.FOOD) return;
        if (event.getEntity() instanceof Player player && gameManager.getRole(player) instanceof FisherManRole) {
            event.setCancelled(true);
        }
    }

    /** A mob on the Fisherman's own hook takes more damage from their melee attacks. */
    @EventHandler
    public void onAttackHookedMob(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player player) || !(event.getEntity() instanceof Mob mob)) return;

        FishHook hook = player.getFishHook();
        if (hook != null && mob.equals(hook.getHookedEntity()) && gameManager.getRole(player) instanceof FisherManRole) {
            event.setDamage(event.getDamage() * HOOKED_DAMAGE);
        }
    }

    /** Starts checking once a second whether each Fisherman is near water. */
    public void startWaterChecks(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (!(gameManager.getRole(player) instanceof FisherManRole)) continue;
                if (player.getGameMode() != GameMode.SURVIVAL || !GameManager.isGameWorld(player.getWorld())) continue;

                setSpeedBonus(player, FAR_FROM_WATER, isNearWater(player.getLocation()) ? 0 : FAR_FROM_WATER_SLOWDOWN);
            }
        }, 20, 20);
    }

    /**
     * Pushes the boat of a Fisherman who is rowing forward. It has to happen in this event, and on every tick: the
     * server clears the boat's speed earlier in each tick, and would tell the player's game to stop the boat.
     */
    @EventHandler
    public void onBoatUpdate(VehicleUpdateEvent event) {
        if (!(event.getVehicle() instanceof Boat boat)) return;

        double speed = nextSpeed(boat, boatSpeeds.getOrDefault(boat.getUniqueId(), 0.0));
        if (speed < 0.1) {
            boatSpeeds.remove(boat.getUniqueId());
            return;
        }
        boatSpeeds.put(boat.getUniqueId(), speed);

        Location heading = boat.getLocation();
        heading.setPitch(0);
        boat.setVelocity(heading.getDirection().multiply(speed));
    }

    /** Speeds up while rowing forward, glides after letting go, and is 0 if this boat shouldn't be pushed. */
    private double nextSpeed(Boat boat, double speed) {
        if (boat.getPassengers().isEmpty() || !(boat.getPassengers().getFirst() instanceof Player player)) return 0;
        if (!(gameManager.getRole(player) instanceof FisherManRole)) return 0;
        if (boat.getStatus() != Boat.Status.IN_WATER || player.getCurrentInput().isBackward()) return 0;

        if (player.getCurrentInput().isForward()) {
            return Math.min(TOP_ROWING_SPEED, Math.max(speed, FIRST_ROWING_SPEED) + ROWING_ACCELERATION);
        }
        return speed * GLIDE_FRICTION;
    }

    private static boolean isNearWater(Location location) {
        World world = location.getWorld();
        int centerX = location.getBlockX();
        int centerY = location.getBlockY();
        int centerZ = location.getBlockZ();

        for (int x = centerX - WATER_RADIUS; x <= centerX + WATER_RADIUS; x++) {
            for (int z = centerZ - WATER_RADIUS; z <= centerZ + WATER_RADIUS; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = centerY - 4; y <= centerY + 2; y++) {
                    if (WATER.contains(world.getBlockAt(x, y, z).getType())) return true;
                }
            }
        }
        return false;
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Can fish up rare items: use /fishing to see the odds",
            "Fish are extra filling",
            "Pufferfish give Strength and Regeneration for 30 seconds",
            "Hits mobs on your hook for 1.5x damage",
            "Rows boats much faster");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Can only eat fish",
            "Slower when there's no water within 8 blocks");
    }
}
