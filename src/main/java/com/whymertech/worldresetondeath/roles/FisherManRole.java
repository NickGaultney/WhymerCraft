package com.whymertech.worldresetondeath.roles;

import org.bukkit.event.vehicle.VehicleUpdateEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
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
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.util.Vector;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.Arenas;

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

    /** Rotten flesh in the other hand doubles the chance of these. */
    private static final Set<Material> BAITED = Set.of(Material.BLAZE_ROD, Material.ENDER_PEARL, Material.GUNPOWDER, Material.FERMENTED_SPIDER_EYE);
    private static final Material BAIT = Material.ROTTEN_FLESH;
    private static final int LUCKY_CATCH = 30;
    /** Catches in a row without anything special. Starts over in a new run. */
    private final Map<UUID, Integer> unluckyCatches = new HashMap<>();
    private int unluckyGame = -1;

    /** What lava in the Nether gives. Here the chances only count compared to each other. */
    private static final List<Drop> LAVA_DROPS = List.of(
        new Drop(30, Material.QUARTZ, 8),
        new Drop(20, Material.GOLD_NUGGET, 9),
        new Drop(10, Material.GOLD_INGOT, 3),
        new Drop(10, Material.MAGMA_CREAM, 3),
        new Drop(10, Material.OBSIDIAN, 4),
        new Drop(10, Material.GLOWSTONE_DUST, 8),
        new Drop(10, Material.BLACKSTONE, 16)
    );
    private static final int LAVA_WAIT = 2; // Times as long as in water
    private static final int LAVA_BITE_TICKS = 30;

    /** A hook in lava. The game would let it sink, so it hangs from an invisible float instead. */
    private static class LavaCast {
        final FishHook hook;
        final ItemDisplay floater;
        int ticksLeft;
        boolean biting;

        LavaCast(FishHook hook, ItemDisplay floater, int ticksLeft) {
            this.hook = hook;
            this.floater = floater;
            this.ticksLeft = ticksLeft;
        }
    }
    private final Map<UUID, LavaCast> lavaCasts = new HashMap<>();

    private static final double REEL_RANGE = 20;
    private static final int REEL_COOLDOWN = 10 * 20;
    private static final int LIFT_TICKS = 20;
    private static final int SAFE_LANDING_TICKS = 10 * 20;
    private final Map<UUID, Integer> lastReels = new HashMap<>();
    /** Teammates who were pulled and haven't landed yet, and when that was. */
    private final Map<UUID, Integer> pulled = new HashMap<>();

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
        return rollDrop(false, false);
    }

    /**
     * @param baited  whether bait was used
     * @param special never gives normal loot
     */
    public ItemStack rollDrop(boolean baited, boolean special) {
        int total = special ? DROPS.stream().mapToInt(drop -> chance(drop, baited)).sum() : 1000;
        return roll(DROPS, total, baited);
    }

    private static int chance(Drop drop, boolean baited) {
        return baited && BAITED.contains(drop.material()) ? 2 * drop.chance() : drop.chance();
    }

    private ItemStack roll(List<Drop> drops, int total, boolean baited) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int roll = random.nextInt(total);

        for (Drop drop : drops) {
            roll -= chance(drop, baited);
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
            if (BAITED.contains(drop.material())) {
                line = line.append(Component.text(" (", NamedTextColor.GRAY)).append(percentage(chance(drop, true))).append(Component.text("with bait)", NamedTextColor.GRAY));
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
        lines.add(Component.text("After " + (LUCKY_CATCH - 1) + " normal catches in a row, the next one is always special.", NamedTextColor.GRAY));
        lines.add(Component.text("Bait is rotten flesh in your other hand. Each catch uses one.", NamedTextColor.GRAY));

        lines.add(Component.text("In Nether lava, which takes twice as long", NamedTextColor.YELLOW));
        int total = LAVA_DROPS.stream().mapToInt(Drop::chance).sum();
        for (Drop drop : LAVA_DROPS) {
            lines.add(percentage(drop.chance() * 1000 / total).append(Component.translatable(drop.material().translationKey(), NamedTextColor.WHITE))
                .append(Component.text(" x1-" + drop.maxAmount(), NamedTextColor.GRAY)));
        }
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
                boolean baited = useBait(event);
                if (baited) SkillEvent.call(player, SkillEvent.Skill.FISH_WITH_BAIT);
                ItemStack drop = rollDrop(baited, countCatch(player));
                if (drop != null) unluckyCatches.remove(player.getUniqueId());
                if (drop != null && event.getCaught() instanceof Item caught) {
                    caught.setItemStack(drop);
                }
            }
        }
    }

    private static boolean useBait(PlayerFishEvent event) {
        PlayerInventory inventory = event.getPlayer().getInventory();
        EquipmentSlot otherHand = event.getHand() == EquipmentSlot.OFF_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        ItemStack bait = inventory.getItem(otherHand);
        if (bait.getType() != BAIT) return false;

        bait.subtract();
        inventory.setItem(otherHand, bait);
        return true;
    }

    /** Returns whether it's been so long that this catch has to be special. */
    private boolean countCatch(Player player) {
        if (unluckyGame != gameManager.getGameNumber()) {
            unluckyGame = gameManager.getGameNumber();
            unluckyCatches.clear();
        }
        return unluckyCatches.merge(player.getUniqueId(), 1, Integer::sum) >= LUCKY_CATCH;
    }

    @EventHandler
    public void onAbilitiesReset(AbilitiesResetEvent event) {
        unluckyCatches.remove(event.getPlayer().getUniqueId());
        lastReels.remove(event.getPlayer().getUniqueId());
        pulled.remove(event.getPlayer().getUniqueId());
    }

    // ---------------------------------------------------------------- Reeling in players and mobs

    @EventHandler(ignoreCancelled = true)
    public void onReelIn(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_ENTITY) return;
        Player player = event.getPlayer();
        if (!(event.getCaught() instanceof LivingEntity caught) || !(caught instanceof Mob || gameManager.getPatients(player).contains(caught))) return;
        if (!(gameManager.getRole(player) instanceof FisherManRole) || !gameManager.canUseAbilities(player) || Arenas.isBoss(caught)) return;
        if (caught instanceof Player teammate && (teammate.isSneaking() || !gameManager.canUseAbilities(teammate))) return;
        if (caught.getLocation().distance(player.getLocation()) > REEL_RANGE) return;

        int ready = lastReels.getOrDefault(player.getUniqueId(), -REEL_COOLDOWN) + REEL_COOLDOWN - Bukkit.getCurrentTick();
        if (ready > 0) {
            player.sendActionBar(Component.text("You can yank something again in " + (ready + 19) / 20 + " seconds", NamedTextColor.GRAY));
            return;
        }
        lastReels.put(player.getUniqueId(), Bukkit.getCurrentTick());

        SkillEvent.call(player, SkillEvent.Skill.YANK);
        // The game gives its own small pull right after this
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 1.0f, 0.6f);
        caught.leaveVehicle();
        new BukkitRunnable() {
            private int ticks;

            @Override
            public void run() {
                if (!caught.isValid() || !player.isOnline() || !caught.getWorld().equals(player.getWorld())) {
                    cancel();
                    return;
                }
                caught.setFallDistance(0);
                if (caught instanceof Player) pulled.put(caught.getUniqueId(), Bukkit.getCurrentTick());

                // Lava and water would stop a throw right away, so lift them out first
                if ((caught.isInLava() || caught.isInWater()) && ++ticks <= LIFT_TICKS) {
                    caught.setVelocity(new Vector(0, 0.8, 0));
                } else {
                    caught.setVelocity(pullTowards(caught, player));
                    cancel();
                }
            }
        }.runTaskTimer(Bukkit.getPluginManager().getPlugin("worldresetondeath"), 1, 1);
    }

    /** The push that makes something land next to the player, counting gravity and air resistance. */
    private static Vector pullTowards(LivingEntity caught, Player player) {
        Vector way = player.getLocation().subtract(caught.getLocation()).toVector();
        double up = way.getY() + 0.5;
        way.setY(0);
        double distance = Math.max(0, way.length() - 1.5);
        if (way.lengthSquared() > 0) way.normalize();

        int ticks = 10 + (int) (distance / 2) + (int) (Math.abs(up) / 2);
        double horizontal = 0; // How far a push of 1 goes in that time
        double vertical = 0;
        double fallen = 0;
        double slowed = 1;
        double dropped = 1;
        double fallSpeed = 0;
        for (int i = 0; i < ticks; i++) {
            horizontal += slowed;
            slowed *= i == 0 && caught.isOnGround() ? 0.546 : 0.91; // The ground holds them back at first
            vertical += dropped;
            dropped *= 0.98;
            fallen += fallSpeed;
            fallSpeed = (fallSpeed + 0.08) * 0.98;
        }
        return way.multiply(distance / horizontal).setY((up + fallen) / vertical);
    }

    /** Being saved by a Fisherman shouldn't kill anyone. */
    @EventHandler(ignoreCancelled = true)
    public void onLanding(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && pulled.remove(event.getEntity().getUniqueId()) != null) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------- Lava fishing

    public void startLavaFishing(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            int now = Bukkit.getCurrentTick();
            pulled.entrySet().removeIf(entry -> {
                Player player = Bukkit.getPlayer(entry.getKey());
                int ticks = now - entry.getValue();
                return player == null || ticks > SAFE_LANDING_TICKS || ticks > 10 && player.isOnGround();
            });

            lavaCasts.values().removeIf(cast -> {
                if (cast.hook.isValid() && cast.floater.isValid()) return false;
                cast.floater.remove();
                return true;
            });
            for (Player player : Bukkit.getOnlinePlayers()) {
                LavaCast cast = lavaCasts.get(player.getUniqueId());
                if (cast != null) tick(cast);
                else startLavaCast(player);
            }
        }, 1, 1);
    }

    private void startLavaCast(Player player) {
        FishHook hook = player.getFishHook();
        if (hook == null || !hook.isValid() || hook.getHookedEntity() != null || hook.getWorld().getEnvironment() != World.Environment.NETHER) return;
        if (!(gameManager.getRole(player) instanceof FisherManRole)) return;

        Block lava = hook.getLocation().getBlock();
        if (lava.getType() != Material.LAVA) return;
        while (lava.getRelative(BlockFace.UP).getType() == Material.LAVA) lava = lava.getRelative(BlockFace.UP);

        Location surface = hook.getLocation();
        surface.setY(lava.getY() + 0.9);
        ItemDisplay floater = surface.getWorld().spawn(surface, ItemDisplay.class, display -> display.setPersistent(false));
        hook.setHookedEntity(floater);
        lavaCasts.put(player.getUniqueId(), new LavaCast(hook, floater, lavaWait(player)));
        surface.getWorld().playSound(surface, Sound.BLOCK_LAVA_POP, 1.0f, 1.0f);
    }

    /** As long as the game makes you wait in water with the same rod, times LAVA_WAIT. */
    private static int lavaWait(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack rod = inventory.getItemInMainHand().getType() == Material.FISHING_ROD ? inventory.getItemInMainHand() : inventory.getItemInOffHand();
        int lure = 100 * Math.min(5, rod.getEnchantmentLevel(Enchantment.LURE));
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return LAVA_WAIT * (random.nextInt(Math.max(1, 100 - lure), 601 - lure) + random.nextInt(20, 81));
    }

    private static void tick(LavaCast cast) {
        Location location = cast.floater.getLocation();
        World world = location.getWorld();
        cast.ticksLeft--;

        if (cast.biting) {
            if (cast.ticksLeft % 5 == 0) world.spawnParticle(Particle.LAVA, location, 2);
            if (cast.ticksLeft <= 0) { // Too late
                cast.biting = false;
                cast.ticksLeft = lavaWait((Player) cast.hook.getShooter());
                cast.floater.teleport(location.add(0, 0.3, 0));
            }
        } else if (cast.ticksLeft <= 0) {
            cast.biting = true;
            cast.ticksLeft = LAVA_BITE_TICKS;
            cast.floater.teleport(location.subtract(0, 0.3, 0)); // The hook dips, like in water
            world.spawnParticle(Particle.LAVA, location, 12, 0.2, 0.1, 0.2);
            world.playSound(location, Sound.ENTITY_FISHING_BOBBER_SPLASH, 0.6f, 0.8f);
            world.playSound(location, Sound.BLOCK_LAVA_POP, 1.0f, 0.8f);
        } else if (cast.ticksLeft < 40 && cast.ticksLeft % 4 == 0) {
            world.spawnParticle(Particle.SMOKE, location, 3, 0.4, 0.05, 0.4, 0.01);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onReelInLava(PlayerFishEvent event) {
        Player player = event.getPlayer();
        LavaCast cast = lavaCasts.get(player.getUniqueId());
        if (cast == null || !cast.hook.equals(event.getHook()) || event.getState() == PlayerFishEvent.State.FISHING) return;

        lavaCasts.remove(player.getUniqueId());
        cast.floater.remove();
        if (!cast.biting) return;

        // Straight into their inventory, because it would burn on the way
        ItemStack caught = roll(LAVA_DROPS, LAVA_DROPS.stream().mapToInt(Drop::chance).sum(), false);
        player.getInventory().addItem(caught).values().forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
        player.giveExp(ThreadLocalRandom.current().nextInt(1, 7));
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.5f, 1.0f);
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
            SkillEvent.call(player, SkillEvent.Skill.HIT_ON_HOOK);
        }
    }

    /** Starts checking once a second whether each Fisherman is near water. */
    public void startWaterChecks(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (!(gameManager.getRole(player) instanceof FisherManRole)) continue;
                if (!gameManager.canUseAbilities(player)) continue;

                setSpeedBonus(player, FAR_FROM_WATER, gameManager.isInRain(player) || isNearWater(player.getLocation()) ? 0 : FAR_FROM_WATER_SLOWDOWN);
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
        boolean lavaCounts = world.getEnvironment() == World.Environment.NETHER;
        int centerX = location.getBlockX();
        int centerY = location.getBlockY();
        int centerZ = location.getBlockZ();

        for (int x = centerX - WATER_RADIUS; x <= centerX + WATER_RADIUS; x++) {
            for (int z = centerZ - WATER_RADIUS; z <= centerZ + WATER_RADIUS; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = centerY - 4; y <= centerY + 2; y++) {
                    Material type = world.getBlockAt(x, y, z).getType();
                    if (WATER.contains(type) || lavaCounts && type == Material.LAVA) return true;
                }
            }
        }
        return false;
    }

    @Override
    public List<String> summary() {
        return List.of("+ Rare catches: see /fishing", "+ Yanks players and mobs", "- Can only eat fish", "- Slow away from water");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Can fish up rare items: use /fishing to see the odds",
            "  Hold rotten flesh in your other hand as bait for blaze rods, pearls, gunpowder and spider eyes",
            "Can fish in the Nether's lava",
            "Reel in a hooked player or mob to yank them to you, every 10 seconds. Players can sneak to resist",
            "Fish are extra filling",
            "Pufferfish give Strength and Regeneration for 30 seconds",
            "Hits mobs on your hook for 1.5x damage",
            "Rows boats much faster");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Can only eat fish",
            "Slower when there's no water within 8 blocks, unless it rains. In the Nether, lava counts");
    }
}
