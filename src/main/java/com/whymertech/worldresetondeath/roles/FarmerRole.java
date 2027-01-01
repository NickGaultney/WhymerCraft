package com.whymertech.worldresetondeath.roles;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.GameRules;
import org.bukkit.Color;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.MobTargets;
import com.whymertech.worldresetondeath.challenges.Arenas;

import org.bukkit.Bukkit;
import org.bukkit.Location;

public class FarmerRole extends GenericRole implements Listener {

    private static final String TILLED_SOIL = "tilled_soil";

    private record Meal(PotionEffectType effect, int seconds, String description) {}

    /** What food gives to whoever eats it, if a Farmer crafted it. */
    private static final Map<Material, Meal> MEALS = Map.of(
        Material.BREAD, new Meal(PotionEffectType.HASTE, 180, "Haste for 3 minutes"),
        Material.PUMPKIN_PIE, new Meal(PotionEffectType.SPEED, 180, "Speed for 3 minutes"),
        Material.BEETROOT_SOUP, new Meal(PotionEffectType.STRENGTH, 90, "Strength for 90 seconds"),
        Material.GOLDEN_CARROT, new Meal(PotionEffectType.NIGHT_VISION, 180, "Night Vision for 3 minutes"),
        Material.MUSHROOM_STEW, new Meal(PotionEffectType.FIRE_RESISTANCE, 180, "Fire Resistance for 3 minutes")
    );
    private static final NamespacedKey HOME_COOKED = new NamespacedKey("worldresetondeath", "home_cooked");
    /** On players: the effect of the last meal they ate. */
    private static final NamespacedKey LAST_MEAL = new NamespacedKey("worldresetondeath", "last_meal");
    /** Favorite food can't make a meal last longer than this. Otherwise it would end up lasting forever. */
    private static final int LONGEST_MEAL = 10 * 60 * 20;

    private static final double DAMAGE_WITHOUT_HOE = 0.75;

    /** Crops that Farmers can pick, and what is used to plant them again. */
    private static final Map<Material, Material> SEEDS = Map.of(
        Material.WHEAT, Material.WHEAT_SEEDS,
        Material.CARROTS, Material.CARROT,
        Material.POTATOES, Material.POTATO,
        Material.BEETROOTS, Material.BEETROOT_SEEDS,
        Material.NETHER_WART, Material.NETHER_WART,
        Material.COCOA, Material.COCOA_BEANS
    );

    private static final int GROWTH = 3;
    private static final int GROWTH_RADIUS = 8;
    private static final int GROWTH_HEIGHT = 4;
    private static final Set<Material> ALSO_GROW = Set.of(Material.NETHER_WART, Material.COCOA, Material.SUGAR_CANE, Material.CACTUS,
        Material.BAMBOO, Material.BAMBOO_SAPLING, Material.KELP, Material.SWEET_BERRY_BUSH, Material.CAVE_VINES, Material.CHORUS_FLOWER);

    private static final String SCARECROW = "scarecrow";
    private static final NamespacedKey SCARECROW_ENTITY = new NamespacedKey("worldresetondeath", "scarecrow");
    private static final double SCARECROW_RADIUS = 12;
    private static final int SCARECROW_TICKS = 10 * 20;
    private static final int SCARECROW_COOLDOWN = 3 * 60 * 20;
    private final Set<ArmorStand> scarecrows = new HashSet<>();

    public FarmerRole(Player player) {
        super(player);
    }

    public FarmerRole(GameManager gameManager) {
        super(gameManager);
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
        return "Farmer";
    }
    
    public void giveItems() {
        ItemStack diamondHoe = new ItemStack(Material.DIAMOND_HOE);
        ItemStack diamondShovel = new ItemStack(Material.DIAMOND_SHOVEL);

        ItemStack potatoes = new ItemStack(Material.POTATO, 1);
        ItemStack carrots = new ItemStack(Material.CARROT, 1);
        ItemStack seeds = new ItemStack(Material.WHEAT_SEEDS, 1);
        ItemStack melon_seeds = new ItemStack(Material.MELON_SEEDS, 1);
        ItemStack pumpkin_seeds = new ItemStack(Material.PUMPKIN_SEEDS, 1);
        ItemStack beetroot_seeds = new ItemStack(Material.BEETROOT_SEEDS, 1);
        ItemStack sugarcane = new ItemStack(Material.SUGAR_CANE, 1);
        ItemStack cactus = new ItemStack(Material.CACTUS, 1);
        ItemStack pickle = new ItemStack(Material.SEA_PICKLE, 1);
        ItemStack bamboo = new ItemStack(Material.BAMBOO, 1);
        ItemStack coco = new ItemStack(Material.COCOA_BEANS, 1);
        ItemStack jungle = new ItemStack(Material.JUNGLE_LOG, 32);
        ItemStack warts = new ItemStack(Material.NETHER_WART, 1);
        ItemStack berry = new ItemStack(Material.SWEET_BERRIES, 1);
        ItemStack kelp = new ItemStack(Material.KELP, 1);
        ItemStack glow = new ItemStack(Material.GLOW_BERRIES, 1);
        ItemStack redMush = new ItemStack(Material.RED_MUSHROOM, 1);
        ItemStack brownMush = new ItemStack(Material.BROWN_MUSHROOM, 1);
        ItemStack chorusFruit = new ItemStack(Material.CHORUS_FLOWER, 1);
        ItemStack sapling = new ItemStack(Material.OAK_SAPLING, 1);

        ItemStack endStone = new ItemStack(Material.END_STONE, 32);
        ItemStack soulSand = new ItemStack(Material.SOUL_SAND, 32);
        ItemStack grass = new ItemStack(Material.GRASS_BLOCK, 64);
        ItemStack boneMeal = new ItemStack(Material.BONE_MEAL, 16);
        ItemStack water = new ItemStack(Material.WATER_BUCKET, 2);

        
        ItemMeta hoeMeta = diamondHoe.getItemMeta();
        if (hoeMeta != null) {
            hoeMeta.addEnchant(Enchantment.MENDING, 1, true);
            hoeMeta.addEnchant(Enchantment.FORTUNE, 3, true);
            hoeMeta.addEnchant(Enchantment.EFFICIENCY, 5, true);
            hoeMeta.addEnchant(Enchantment.UNBREAKING, 255, true);

            // Use PersistentDataContainer to store custom attributes
            NamespacedKey key = new NamespacedKey("worldresetondeath", "custom_attack_damage");
            // Add custom attributes
            AttributeModifier damageModifier = new AttributeModifier(
                    key, 
                    5.0, // Additional attack damage
                    AttributeModifier.Operation.ADD_NUMBER,
                    EquipmentSlotGroup.HAND
            );
            hoeMeta.addAttributeModifier(Attribute.ATTACK_DAMAGE, damageModifier);

            // Optionally, hide attributes from the item lore
            //hoeMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);

            diamondHoe.setItemMeta(hoeMeta);
        }

        ItemMeta shovelMeta = diamondShovel.getItemMeta();
        shovelMeta.addEnchant(Enchantment.MENDING, 1, true);
        shovelMeta.addEnchant(Enchantment.UNBREAKING, 255, true);
        shovelMeta.addEnchant(Enchantment.SILK_TOUCH, 1, true);
        shovelMeta.addEnchant(Enchantment.EFFICIENCY, 5, true);
        diamondShovel.setItemMeta(shovelMeta);

        giveBaseAxe();
        giveBasePickaxe();
        super.player.getInventory().addItem(diamondHoe, diamondShovel, potatoes, carrots, seeds, melon_seeds, pumpkin_seeds, beetroot_seeds, sugarcane, cactus, jungle);
        super.player.getInventory().addItem(pickle, bamboo, coco, warts, berry, kelp, glow, redMush, brownMush, endStone, chorusFruit, water, sapling, soulSand, grass, boneMeal, createScarecrow());
    }

    @Override
    public Material favoriteFood() {
        return Material.CARROT;
    }

    @EventHandler
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        Role playerRole = gameManager.getRole(player);

        // Check if the entity being clicked is a player
        if (!(event.getRightClicked() instanceof Player)) {
            return;
        }

        Player targetPlayer = (Player) event.getRightClicked();
        if (targetPlayer == null) return;

        Role targetRole = gameManager.getRole(targetPlayer);

        // Check if the player has the Farmer role
        if (playerRole instanceof FarmerRole && targetRole != null) {
            // Check if the player is holding bread
            ItemStack food = player.getInventory().getItemInMainHand();
            if (food.getType() == targetRole.favoriteFood()) {
                int breadCount = food.getAmount();

                // Increase the duration of positive potion effects for both players
                increasePotionDuration(player, breadCount);
                increasePotionDuration(targetPlayer, breadCount);
    
                // Consume the bread stack
                food.setAmount(0);
                player.getInventory().setItemInMainHand(null);
            } else {
                player.sendMessage("The " + targetRole.name() + "\'s favorite food is " + targetRole.favoriteFood().toString());
            }
        }
    }

    private void increasePotionDuration(Player player, int minutes) {
        for (PotionEffect effect : player.getActivePotionEffects()) {
            // Check if the potion effect is positive
            if (isPositiveEffect(effect)) {
                int newDuration;
                if (isMeal(player, effect)) {
                    newDuration = Math.clamp(effect.getDuration() + minutes * 60 * 20L, effect.getDuration(), Math.max(LONGEST_MEAL, effect.getDuration()));
                } else if (effect.getDuration() >= (4 * 60 * 60 * 20)) {
                    newDuration = -1; // Set Infinite duration
                } else {
                    newDuration = effect.getDuration() + (minutes * 60 * 20); // 1 minute = 60 seconds * 20 ticks
                }
                
                PotionEffect newEffect = new PotionEffect(effect.getType(), newDuration, effect.getAmplifier(), effect.isAmbient(), false, effect.hasIcon());
                player.addPotionEffect(newEffect);
            }
        }
    }

    private boolean isPositiveEffect(PotionEffect effect) {
        NamespacedKey key = effect.getType().getKey();
        switch (key.getKey()) {
            case "speed":
            case "fast_digging": // Haste
            case "haste":
            case "strength": // Strength
            case "jump":
            case "damage_resistance":
            case "fire_resistance":
            case "water_breathing":
            case "invisibility":
            case "night_vision":
            case "luck":
            case "conduit_power":
            case "dolphins_grace":
            case "hero_of_the_village":
                return true;
            default:
                return false;
        }
    }

    // ---------------------------------------------------------------- Home cooking

    @EventHandler
    public void onCook(PrepareItemCraftEvent event) {
        ItemStack result = event.getInventory().getResult();
        Meal meal = result == null ? null : MEALS.get(result.getType());
        if (meal == null || !(event.getView().getPlayer() instanceof Player player) || !(gameManager.getRole(player) instanceof FarmerRole)) return;

        result.editMeta(meta -> {
            meta.getPersistentDataContainer().set(HOME_COOKED, PersistentDataType.BOOLEAN, true);
            meta.lore(List.of(Component.text("Home cooked: " + meal.description(), NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false)));
        });
        event.getInventory().setResult(result);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEatMeal(PlayerItemConsumeEvent event) {
        ItemStack item = event.getItem();
        Meal meal = MEALS.get(item.getType());
        if (meal == null || !item.getPersistentDataContainer().has(HOME_COOKED)) return;

        // Only one meal works at a time
        Player player = event.getPlayer();
        for (PotionEffect effect : player.getActivePotionEffects()) {
            if (isMeal(player, effect)) player.removePotionEffect(effect.getType());
        }
        player.getPersistentDataContainer().set(LAST_MEAL, PersistentDataType.STRING, meal.effect().getKey().toString());
        player.addPotionEffect(new PotionEffect(meal.effect(), meal.seconds() * 20, 0));
    }

    private static boolean isMeal(Player player, PotionEffect effect) {
        return effect.getAmplifier() == 0 && !effect.isInfinite()
            && effect.getType().getKey().toString().equals(player.getPersistentDataContainer().get(LAST_MEAL, PersistentDataType.STRING));
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK && cause != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return;
        if (!(event.getDamager() instanceof Player player) || !(gameManager.getRole(player) instanceof FarmerRole)) return;

        if (!Tag.ITEMS_HOES.isTagged(player.getInventory().getItemInMainHand().getType())) {
            event.setDamage(event.getDamage() * DAMAGE_WITHOUT_HOE);
        }
    }

    // ---------------------------------------------------------------- Crops

    /** Right-clicking a ripe crop picks it and plants it again. */
    @EventHandler
    public void onHarvest(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND || event.useInteractedBlock() == Event.Result.DENY) return;

        Block block = event.getClickedBlock();
        Material seed = SEEDS.get(block.getType());
        if (seed == null || !(block.getBlockData() instanceof Ageable crop) || crop.getAge() < crop.getMaximumAge()) return;
        if (!gameManager.isPlaying(player) || !(gameManager.getRole(player) instanceof FarmerRole)) return;

        event.setCancelled(true);
        boolean planted = false;
        for (ItemStack drop : block.getDrops(player.getInventory().getItemInMainHand(), player)) {
            if (!planted && drop.getType() == seed) {
                drop.subtract();
                planted = true;
            }
            if (!drop.isEmpty()) block.getWorld().dropItemNaturally(block.getLocation(), drop);
        }
        crop.setAge(0);
        block.setBlockData(crop);
        block.getWorld().playSound(block.getLocation(), Sound.ITEM_CROP_PLANT, 1.0f, 1.0f);
        player.swingMainHand();
    }

    public void startGreenThumb(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (gameManager.isPlaying(player) && gameManager.getRole(player) instanceof FarmerRole) growCrops(player.getLocation());
            }
        }, 20, 20);
        Bukkit.getScheduler().runTaskTimer(plugin, this::drawMonsters, 10, 10);
    }

    /**
     * The game makes crops grow by picking a few random blocks on every tick. This picks more blocks near the
     * Farmer, at just the rate that makes their crops grow three times as fast as usual.
     */
    private static void growCrops(Location center) {
        World world = center.getWorld();
        int width = 2 * GROWTH_RADIUS + 1;
        int height = 2 * GROWTH_HEIGHT + 1;
        double usualPicks = 20.0 * world.getGameRuleValue(GameRules.RANDOM_TICK_SPEED) / (16 * 16 * 16);
        double picks = width * width * height * usualPicks * (GROWTH - 1);

        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = (int) (picks + random.nextDouble()); i > 0; i--) {
            int x = center.getBlockX() + random.nextInt(width) - GROWTH_RADIUS;
            int y = center.getBlockY() + random.nextInt(height) - GROWTH_HEIGHT;
            int z = center.getBlockZ() + random.nextInt(width) - GROWTH_RADIUS;
            if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) continue;

            Block block = world.getBlockAt(x, y, z);
            if (Tag.CROPS.isTagged(block.getType()) || ALSO_GROW.contains(block.getType())) block.randomTick();
        }
    }

    // ---------------------------------------------------------------- Scarecrow

    private static ItemStack createScarecrow() {
        ItemStack item = createRoleItem(Material.CARVED_PUMPKIN, SCARECROW, "Scarecrow");
        item.editMeta(meta -> meta.lore(List.of(Component.text("Place it to draw monsters away for 10 seconds", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false))));
        return item;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlaceScarecrow(PlayerInteractEvent event) {
        if (!event.getAction().isRightClick() || !isRoleItem(event.getItem(), SCARECROW)) return;
        event.setUseItemInHand(Event.Result.DENY); // It's never placed as a pumpkin, or worn

        Player player = event.getPlayer();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.useInteractedBlock() == Event.Result.DENY) return;
        if (event.getClickedBlock().getType().isInteractable() && !player.isSneaking()) return;
        if (!gameManager.isPlaying(player) || !(gameManager.getRole(player) instanceof FarmerRole) || player.hasCooldown(Material.CARVED_PUMPKIN)) return;

        Block place = event.getClickedBlock().getRelative(event.getBlockFace());
        if (!place.isPassable()) return;

        event.setCancelled(true);
        player.setCooldown(Material.CARVED_PUMPKIN, SCARECROW_COOLDOWN);
        Location location = place.getLocation().add(0.5, 0, 0.5);
        location.setYaw(player.getLocation().getYaw() + 180);
        ArmorStand scarecrow = location.getWorld().spawn(location, ArmorStand.class, stand -> {
            stand.setPersistent(false);
            stand.setArms(true);
            stand.setBasePlate(false);
            stand.getPersistentDataContainer().set(SCARECROW_ENTITY, PersistentDataType.BOOLEAN, true);
            stand.getEquipment().setHelmet(new ItemStack(Material.CARVED_PUMPKIN));
            stand.getEquipment().setChestplate(dyed(Material.LEATHER_CHESTPLATE));
            stand.getEquipment().setLeggings(dyed(Material.LEATHER_LEGGINGS));
        });
        location.getWorld().playSound(location, Sound.BLOCK_GRASS_PLACE, 1.0f, 0.8f);
        scarecrows.add(scarecrow);
        drawMonsters();
        Bukkit.getScheduler().runTaskLater(Bukkit.getPluginManager().getPlugin("worldresetondeath"), () -> {
            scarecrows.remove(scarecrow);
            for (Entity entity : scarecrow.getNearbyEntities(2 * SCARECROW_RADIUS, 2 * SCARECROW_RADIUS, 2 * SCARECROW_RADIUS)) {
                if (entity instanceof Mob mob && scarecrow.equals(mob.getTarget())) mob.setTarget(null);
            }
            scarecrow.remove();
        }, SCARECROW_TICKS);
    }

    private static ItemStack dyed(Material leather) {
        ItemStack item = new ItemStack(leather);
        item.editMeta(LeatherArmorMeta.class, meta -> meta.setColor(Color.fromRGB(0xB5893C)));
        return item;
    }

    private static boolean canBeDrawn(Entity entity) {
        return entity instanceof Enemy && entity instanceof Mob && !Arenas.isBoss(entity);
    }

    private void drawMonsters() {
        for (ArmorStand scarecrow : scarecrows) {
            if (!scarecrow.isValid()) continue;
            for (Entity entity : scarecrow.getNearbyEntities(SCARECROW_RADIUS, SCARECROW_RADIUS, SCARECROW_RADIUS)) {
                if (canBeDrawn(entity) && entity.getLocation().distance(scarecrow.getLocation()) <= SCARECROW_RADIUS) {
                    Mob mob = (Mob) entity;
                    MobTargets.attack(mob, scarecrow);
                    if (mob.getTarget() instanceof Player) MobTargets.forget(mob); // Piglins at least lose interest in players
                }
            }
        }
    }

    /** Keeps monsters near a scarecrow from going back to a player. */
    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (scarecrows.isEmpty() || !(event.getTarget() instanceof Player) || !canBeDrawn(event.getEntity())) return;
        for (ArmorStand scarecrow : scarecrows) {
            if (scarecrow.isValid() && scarecrow.getWorld().equals(event.getEntity().getWorld())
                && scarecrow.getLocation().distance(event.getEntity().getLocation()) <= SCARECROW_RADIUS) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onDamageScarecrow(EntityDamageEvent event) {
        if (event.getEntity().getPersistentDataContainer().has(SCARECROW_ENTITY)) event.setCancelled(true);
    }

    @EventHandler
    public void onUndressScarecrow(PlayerArmorStandManipulateEvent event) {
        if (event.getRightClicked().getPersistentDataContainer().has(SCARECROW_ENTITY)) event.setCancelled(true);
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        // Jumping keeps whatever speed the player had on the ground
        if (!player.isOnGround() || !(gameManager.getRole(player) instanceof FarmerRole)) return;

        // Tilled soil is slightly lower than a full block, so look just below the player's feet
        boolean onTilledSoil = event.getTo().clone().subtract(0, 0.1, 0).getBlock().getType() == Material.FARMLAND;
        setSpeedBonus(player, TILLED_SOIL, onTilledSoil ? 1 : 0);
    }

    @Override
    public List<String> summary() {
        return List.of("+ Cooks food with buffs", "+ Fast crops, easy harvests", "+ Scarecrow lures monsters", "- Weak without a hoe");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Starts with nearly every crop, plus a hoe that hits hard",
            "Double speed on tilled soil",
            "Right-click players with their favorite food to make both your potion effects last longer",
            "Food you craft gives a buff. Bread: Haste. Pumpkin pie: Speed. Beetroot soup: Strength",
            "  Golden carrot: Night Vision. Mushroom stew: Fire Resistance. Only one meal works at a time",
            "Right-click ripe crops to pick and replant them",
            "Crops within 8 blocks of you grow 3 times as fast",
            "Your scarecrow draws nearby monsters away for 10 seconds, every 3 minutes");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Hits 25% weaker with anything but a hoe");
    }
}
