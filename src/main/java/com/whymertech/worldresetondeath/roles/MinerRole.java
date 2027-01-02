package com.whymertech.worldresetondeath.roles;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.Component;
import com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Entity;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import org.bukkit.Sound;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.attribute.Attribute;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Utils;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

public class MinerRole extends GenericRole implements Listener {

    private double health = 18.0;

    /** How much hunger an ore fills, and which effects it gives. */
    private record OreFood(int hunger, List<Buff> buffs) {}

    /** An effect that gets longer with every ore, and stronger with every few of them. */
    private record Buff(PotionEffectType type, int ticks, int startLevel, int maxLevel) {}

    /** What a Miner can eat. */
    private static final Map<Material, OreFood> ORE_FOOD = Map.ofEntries(
        Map.entry(Material.GOLD_NUGGET, food(1)),
        Map.entry(Material.COAL, food(2)),
        Map.entry(Material.REDSTONE, food(2, buff(PotionEffectType.SPEED, 20, 1, 3))),
        // With the Miner's Efficiency 4 pickaxe, Haste 7 is as fast as Efficiency 7: (8 + 4² + 1) * (1 + 7 * 0.2) is about 8 + 7² + 1
        Map.entry(Material.RAW_COPPER, food(3, buff(PotionEffectType.HASTE, 20, 1, 7))),
        Map.entry(Material.LAPIS_LAZULI, food(3, buff(PotionEffectType.WATER_BREATHING, 30, 1, 1))),
        Map.entry(Material.QUARTZ, food(4, buff(PotionEffectType.FIRE_RESISTANCE, 15, 1, 1))),
        Map.entry(Material.AMETHYST_SHARD, food(4, buff(PotionEffectType.SLOW_FALLING, 15, 1, 1))),
        Map.entry(Material.RAW_IRON, food(5, buff(PotionEffectType.RESISTANCE, 15, 1, 2))),
        Map.entry(Material.RAW_GOLD, food(6, buff(PotionEffectType.REGENERATION, 10, 1, 2))),
        Map.entry(Material.EMERALD, food(10, buff(PotionEffectType.ABSORPTION, 120, 2, 4))),
        Map.entry(Material.DIAMOND, food(12, buff(PotionEffectType.STRENGTH, 60, 1, 3), buff(PotionEffectType.RESISTANCE, 60, 1, 2)))
    );
    private static final int PICKAXE_EFFICIENCY = 4;
    private static final int ORES_PER_LEVEL = 3;
    private static final int LONGEST_BUFF = 10 * 60 * 20;
    private static final int EATING_TICKS = 30;
    private static final int EATING_TICKS_WHEN_FULL = 5;

    private static final int XRAY_TICKS = 300;
    private static final int RECAST_DELAY = 15;
    private static final int XRAY_RECHARGE = 60 * 20;
    private static final int DESPAWN_DISTANCE = 128;
    /** Big enough that fast flying doesn't leave it behind. */
    private static final float CLICK_BOX_SIZE = 12;
    private static final NamespacedKey HELD_MOB = new NamespacedKey("worldresetondeath", "held_mob");

    /** An x-ray in progress. */
    private record Xray(Location returnLocation, Interaction clickBox, int startedAt, Set<Mob> heldMobs) {}

    private final Map<UUID, Xray> xrays = new HashMap<>();
    private final Map<UUID, Integer> lastXrayEnds = new HashMap<>();
    /** How many ores went into each effect since its level last went up. */
    private final Map<UUID, Map<PotionEffectType, Integer>> oresEaten = new HashMap<>();

    private static OreFood food(int hunger, Buff... buffs) {
        return new OreFood(hunger, List.of(buffs));
    }

    private static Buff buff(PotionEffectType type, int seconds, int startLevel, int maxLevel) {
        return new Buff(type, seconds * 20, startLevel, maxLevel);
    }

    public MinerRole(GameManager gameManager) {
        super(gameManager);
    }

    public MinerRole(Player player) {
        super(player);
    }

    @Override
    public Location getRoleSpawnLocation() {
        World world = Bukkit.getWorld(GameManager.WORLD_NAME);

        if (world != null) {
            Location randomLocation = getRandomLocationWithinRadius(world, 25, 100);
            // Worlds stay from one run to the next, so there may be a base already
            for (int tries = 0; tries < 50 && isBuiltUp(randomLocation); tries++) randomLocation = getRandomLocationWithinRadius(world, 25, 100);
            clearArea(randomLocation, 1);
            return randomLocation;
        }
        
        return null;
    }

    @Override
    public void preparePlayer() {
        giveItems();
        super.setMaxHealth(health);
        addEffects();
    }

    @Override
    public void resetPlayer() {
        super.resetPlayer();
        removeMinerEffects();
    }

    @Override
    public String name() {
        return "Miner";
    }

    private static boolean isBuiltUp(Location location) {
        WorldKeeper worlds = Utils.plugin.getGameManager().getWorlds();
        for (int x = location.getBlockX() - 2 >> 4; x <= location.getBlockX() + 2 >> 4; x++) {
            for (int z = location.getBlockZ() - 2 >> 4; z <= location.getBlockZ() + 2 >> 4; z++) {
                if (worlds.isBuiltUp(x, z)) return true;
            }
        }
        return false;
    }

    public void clearArea(Location location, int radius) {
        World world = location.getWorld();
        int centerX = location.getBlockX();
        int centerY = location.getBlockY();
        int centerZ = location.getBlockZ();

        for (int x = centerX - radius; x <= centerX + radius; x++) {
            for (int y = centerY; y <= centerY + 2; y++) { // Clear two blocks above the center Y
                for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (!block.isEmpty()) Utils.plugin.getGameManager().getWorlds().markRemoved(block);
                    block.setType(Material.AIR); // Set the block to air
                }
            }
        }
    }

    public Location getRandomLocationWithinRadius(World world, int minDistance, int radius) {
        Random random = new Random();
        Location spawnLocation = world.getSpawnLocation();
    
        // Ensure radius is greater than minDistance
        if (radius < minDistance) {
            throw new IllegalArgumentException("Radius must be greater than minimum distance");
        }
    
        // Calculate random distance and angle
        double distance = minDistance + (random.nextDouble() * (radius - minDistance));
        double angle = random.nextDouble() * 2 * Math.PI;
    
        // Calculate x and z offsets
        int xOffset = (int) (distance * Math.cos(angle));
        int zOffset = (int) (distance * Math.sin(angle));
    
        // Create the new location with y-coordinate set to -40
        int x = spawnLocation.getBlockX() + xOffset;
        int y = 0;
        int z = spawnLocation.getBlockZ() + zOffset;
    
        return new Location(world, x, y, z);
    }
    
    public void giveItems() {
        ItemStack diamondPickaxe = new ItemStack(Material.DIAMOND_PICKAXE);

        ItemStack torches = new ItemStack(Material.TORCH, 64);
        ItemStack LaFishO = new ItemStack(Material.SALMON, 1);
        ItemStack coal = new ItemStack(Material.COAL, 10); // Food, for a Miner
        ItemStack logs = new ItemStack(Material.OAK_LOG, 8);

        ItemMeta pickaxeMeta = diamondPickaxe.getItemMeta();
        if (pickaxeMeta != null) {
            pickaxeMeta.addEnchant(Enchantment.MENDING, 1, true);
            pickaxeMeta.addEnchant(Enchantment.EFFICIENCY, PICKAXE_EFFICIENCY, true);
            pickaxeMeta.addEnchant(Enchantment.UNBREAKING, 255, true);
            pickaxeMeta.addEnchant(Enchantment.FORTUNE, 3, true);

            // Use PersistentDataContainer to store custom attributes
            NamespacedKey key = new NamespacedKey("worldresetondeath", "custom_attack_damage");
            // Add custom attributes
            AttributeModifier damageModifier = new AttributeModifier(
                    key, 
                    5.0, // Additional attack damage
                    AttributeModifier.Operation.ADD_NUMBER,
                    EquipmentSlotGroup.HAND
            );
            pickaxeMeta.addAttributeModifier(Attribute.ATTACK_DAMAGE, damageModifier);

            diamondPickaxe.setItemMeta(pickaxeMeta);
        }

        super.player.getInventory().addItem(diamondPickaxe);
        giveBaseShovel();
        super.player.getInventory().addItem(new ItemStack(Material.AIR));
        giveBaseAxe();
        super.player.getInventory().addItem(LaFishO, coal, logs, torches);
    }

    public void addNightVision() {

        // Apply Speed I effect
        PotionEffect nightVision = new PotionEffect(PotionEffectType.NIGHT_VISION, PotionEffect.INFINITE_DURATION, 1, false, false);
        super.player.addPotionEffect(nightVision);
    }

    // TODO use the generic addEffects and removeEffects for all roles 
    public void removeMinerEffects() {
        super.player.removePotionEffect(PotionEffectType.NIGHT_VISION);
    }

    public void addEffects() {
        addNightVision();
    }

    public void removeEffects() {
        super.player.removePotionEffect(PotionEffectType.NIGHT_VISION);
    }

    @Override
    public Material favoriteFood() {
        return Material.MELON_SLICE;
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Role playerRole = gameManager.getRole(player);

        // Check if the player has the Farmer role
        if (playerRole instanceof MinerRole) {
            if (event.getItem() == null) return;

            if (event.getItem().getType() != Material.DIAMOND_PICKAXE) return;

            if (xrays.containsKey(player.getUniqueId())) {
                if (event.getAction().isRightClick()) recastXray(player);
            } else if (event.getAction() == Action.RIGHT_CLICK_AIR) {
                startXray(player);
            }
        }
    }

    private void startXray(Player player) {
        if (!gameManager.canUseAbilities(player)) return;
        int sinceLast = Bukkit.getCurrentTick() - lastXrayEnds.getOrDefault(player.getUniqueId(), -XRAY_RECHARGE);
        if (sinceLast < XRAY_RECHARGE) {
            if (sinceLast >= RECAST_DELAY) { // They may still be holding the button from when they ended it
                int seconds = (XRAY_RECHARGE - sinceLast + 19) / 20;
                player.sendActionBar(Component.text("You can fly through walls again in " + seconds + (seconds == 1 ? " second" : " seconds"), NamedTextColor.YELLOW));
            }
            return;
        }

        Plugin plugin = Bukkit.getPluginManager().getPlugin("worldresetondeath");
        Interaction clickBox = player.getWorld().spawn(clickBoxLocation(player), Interaction.class, box -> {
            box.setInteractionWidth(CLICK_BOX_SIZE);
            box.setInteractionHeight(CLICK_BOX_SIZE);
            box.setPersistent(false);
            box.setVisibleByDefault(false); // So that it's not in the way of other players
        });
        player.showEntity(plugin, clickBox);

        Xray xray = new Xray(player.getLocation(), clickBox, Bukkit.getCurrentTick(), new HashSet<>());
        xrays.put(player.getUniqueId(), xray);
        holdMobs(xray);
        player.setGameMode(GameMode.SPECTATOR);
        SkillEvent.call(player, SkillEvent.Skill.FLY_THROUGH_WALLS);

        new BukkitRunnable() {
            private int ticks;

            @Override
            public void run() {
                // It may have ended already, for example because they logged off
                if (xrays.get(player.getUniqueId()) != xray) {
                    cancel();
                } else if (++ticks >= XRAY_TICKS || player.getGameMode() != GameMode.SPECTATOR) {
                    cancel();
                    endXray(player);
                } else {
                    clickBox.teleport(clickBoxLocation(player));
                    if (ticks % 20 == 0) holdMobs(xray);
                }
            }
        }.runTaskTimer(plugin, 1, 1);
    }

    private static Location clickBoxLocation(Player player) {
        return player.getEyeLocation().subtract(0, CLICK_BOX_SIZE / 2, 0);
    }

    /** Ends x-ray early. Holding the button down repeats the click, so it has to have been on for a moment. */
    private void recastXray(Player player) {
        Xray xray = xrays.get(player.getUniqueId());
        if (xray == null || Bukkit.getCurrentTick() - xray.startedAt() < RECAST_DELAY) return;

        // Players can't be moved safely in the middle of the click
        Bukkit.getScheduler().runTask(Bukkit.getPluginManager().getPlugin("worldresetondeath"), () -> {
            if (xrays.get(player.getUniqueId()) == xray) endXray(player);
        });
    }

    /** Spectators can't click on thin air, so during x-ray they're inside an invisible box that they can click on. */
    @EventHandler
    public void onClickBox(PlayerInteractAtEntityEvent event) {
        Xray xray = xrays.get(event.getPlayer().getUniqueId());
        if (xray != null && xray.clickBox().equals(event.getRightClicked())) {
            event.setCancelled(true);
            recastXray(event.getPlayer());
        }
    }

    /** Left-clicking as a spectator would otherwise attach their view to the box. */
    @EventHandler
    public void onSpectateBox(PlayerStartSpectatingEntityEvent event) {
        Xray xray = xrays.get(event.getPlayer().getUniqueId());
        if (xray != null && xray.clickBox().equals(event.getNewSpectatorTarget())) {
            event.setCancelled(true);
        }
    }

    /**
     * Keeps the mobs around the Miner from despawning. The game ignores spectators when it decides which mobs
     * are too far from everyone, so it would remove them if another player is somewhere else in the world.
     */
    private static void holdMobs(Xray xray) {
        for (Entity entity : xray.returnLocation().getNearbyEntities(DESPAWN_DISTANCE, DESPAWN_DISTANCE, DESPAWN_DISTANCE)) {
            if (entity instanceof Mob mob && mob.getRemoveWhenFarAway()) {
                mob.setRemoveWhenFarAway(false);
                mob.getPersistentDataContainer().set(HELD_MOB, PersistentDataType.BOOLEAN, true);
                xray.heldMobs().add(mob);
            }
        }
    }

    private static void releaseMob(Mob mob) {
        if (mob.getPersistentDataContainer().has(HELD_MOB)) {
            mob.getPersistentDataContainer().remove(HELD_MOB);
            mob.setRemoveWhenFarAway(true);
        }
    }

    /** Releases mobs whose chunk was unloaded or saved during x-ray, which would otherwise never despawn again. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (entity instanceof Mob mob) releaseMob(mob);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        endXray(event.getPlayer());
        lastXrayEnds.remove(event.getPlayer().getUniqueId());
        oresEaten.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onAbilitiesReset(AbilitiesResetEvent event) {
        endXray(event.getPlayer());
        lastXrayEnds.remove(event.getPlayer().getUniqueId());
        oresEaten.remove(event.getPlayer().getUniqueId());
    }

    private void endXray(Player player) {
        Xray xray = xrays.remove(player.getUniqueId());
        if (xray == null) return;

        lastXrayEnds.put(player.getUniqueId(), Bukkit.getCurrentTick());
        xray.clickBox().remove();

        // If they're no longer a spectator, the run ended and they've already been moved
        if (player.getGameMode() == GameMode.SPECTATOR) {
            player.teleport(xray.returnLocation());
            player.setGameMode(GameMode.SURVIVAL);
        }
        xray.heldMobs().forEach(MinerRole::releaseMob);
    }

    @Override
    public boolean canEat(Material food) {
        return false; // Ores aren't food to Minecraft, so they're handled below
    }

    @EventHandler
    public void onEatOre(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (item == null || !ORE_FOOD.containsKey(item.getType()) || !(gameManager.getRole(player) instanceof MinerRole)) return;
        if (player.getGameMode() != GameMode.SURVIVAL || player.hasCooldown(item.getType())) return;
        OreFood food = ORE_FOOD.get(item.getType());
        // When they're full, only for the buff
        boolean full = player.getFoodLevel() >= 20;
        if (full && food.buffs().stream().noneMatch(buff -> hasRoom(player, buff))) return;

        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            // Still let Miners open chests and place redstone
            if (event.getClickedBlock().getType().isInteractable() || item.getType() == Material.REDSTONE) return;
        } else if (event.getAction() != Action.RIGHT_CLICK_AIR) {
            return;
        }

        player.setCooldown(item.getType(), full ? EATING_TICKS_WHEN_FULL : EATING_TICKS);
        player.setFoodLevel(Math.min(20, player.getFoodLevel() + food.hunger()));
        player.setSaturation(Math.min(player.getFoodLevel(), player.getSaturation() + food.hunger()));
        food.buffs().forEach(buff -> strengthen(player, buff));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_GENERIC_EAT, 1.0f, 0.8f);
        item.subtract();
        SkillEvent.call(player, SkillEvent.Skill.EAT_ORE);
    }

    private static boolean hasRoom(Player player, Buff buff) {
        PotionEffect current = player.getPotionEffect(buff.type());
        return current == null || current.getAmplifier() + 1 < buff.maxLevel() || !current.isInfinite() && current.getDuration() + buff.ticks() <= LONGEST_BUFF;
    }

    /** Adds to the effect if they still have it from before, and otherwise starts over. */
    private void strengthen(Player player, Buff buff) {
        Map<PotionEffectType, Integer> eaten = oresEaten.computeIfAbsent(player.getUniqueId(), uuid -> new HashMap<>());
        PotionEffect current = player.getPotionEffect(buff.type());
        int level = buff.startLevel();
        int ticks = buff.ticks();
        int ores = 1;

        if (current != null && !current.isInfinite() && current.getAmplifier() + 1 >= level) {
            level = current.getAmplifier() + 1;
            // Ores that can't make it this strong don't keep it this strong either. They start after it runs out
            if (level <= buff.maxLevel()) ores = eaten.getOrDefault(buff.type(), 0) + 1;
            if (ores >= ORES_PER_LEVEL && level < buff.maxLevel()) {
                level++;
                ores = 0;
                SkillEvent.call(player, SkillEvent.Skill.STACK_BUFF);
            }
            level = Math.min(level, buff.maxLevel());
            ticks = Math.min(LONGEST_BUFF, current.getDuration() + ticks);
        }
        eaten.put(buff.type(), ores);
        player.addPotionEffect(new PotionEffect(buff.type(), ticks, level - 1));
    }

    @Override
    public List<String> summary() {
        return List.of("+ Flies through walls", "+ Ores give stacking buffs", "+ Sees in the dark", "- 9 hearts", "- Can only eat ores");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Efficiency 4, Fortune 3 pickaxe that hits hard",
            "Permanent night vision",
            "Right-click the air with a diamond pickaxe to fly through walls for 15 seconds, and again to stop early. It takes a minute to recharge",
            "Better ores fill more hunger, and most give a buff. When you're full, you can still eat them for the buff, and much faster",
            "Keep eating the same ore to make its buff last longer, up to 10 minutes. Every 3 also make most buffs stronger",
            "  Copper goes up to Haste 7, which makes your pickaxe as fast as Efficiency 7",
            "  Redstone: Speed. Lapis: Water Breathing. Quartz: Fire Resistance. Amethyst: Slow Falling",
            "  Iron: Resistance. Gold: Regeneration. Emerald: Absorption. Diamond: Strength and Resistance");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "9 hearts",
            "Starts deep underground, unless /minerspawn is set to spawn",
            "Can only eat what you mine: right-click with coal, raw metals or gems");
    }
}
