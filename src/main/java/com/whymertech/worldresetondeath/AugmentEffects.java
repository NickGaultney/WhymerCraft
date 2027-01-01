package com.whymertech.worldresetondeath;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import com.destroystokyo.paper.entity.RangedEntity;
import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier.Operation;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.PigZombie;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Spider;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityCombustByBlockEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.whymertech.worldresetondeath.challenges.Arenas;
import com.whymertech.worldresetondeath.roles.UndeadRole;

/** Does what today's {@link Augment}s say. */
public class AugmentEffects implements Listener {

    private static final int PACK_SIZE = 5;
    private static final double EXTRA_CREEPER_CHANCE = 0.3;
    private static final double EXTRA_BABY_CHANCE = 0.5;
    private static final double INVADER_CHANCE = 0.5;
    private static final double REPLACEMENT_CHANCE = 0.4;
    private static final double ENDERMAN_RANGE = 64;
    private static final int POISON_TICKS = 5 * 20;
    private static final int EXTRA_SHOT_TICKS = 20; // Halfway between a skeleton's normal shots on Hard
    private static final double THORNS_SHARE = 0.25;
    private static final double HARDER_HITS = 1.5;

    // Chances for each player, every second
    private static final double FIRE_CHANCE = 1 / 25.0;
    private static final double DROP_CHANCE = 1 / 45.0;
    private static final double LIGHTNING_CHANCE = 1 / 20.0;
    private static final double HELMET_WEAR_CHANCE = 1 / 5.0;

    private static final int FREEZE_TICKS_PER_SECOND = 7; // It hurts from 140 on, so after 20 seconds
    private static final int WARM_LIGHT = 9;
    /** Weather is kept going for this long at a time, so that it stops by itself when the augment does. */
    private static final int WEATHER_TICKS = 200;

    private static final List<EntityType> OVERWORLD_INVADERS = List.of(EntityType.HUSK, EntityType.STRAY, EntityType.BOGGED,
        EntityType.CAVE_SPIDER, EntityType.BLAZE, EntityType.WITHER_SKELETON, EntityType.MAGMA_CUBE, EntityType.PILLAGER,
        EntityType.VINDICATOR);
    private static final List<EntityType> OTHER_INVADERS = List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.CREEPER,
        EntityType.SPIDER, EntityType.STRAY, EntityType.BOGGED, EntityType.VINDICATOR);

    private static final NamespacedKey CHARGED = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "augment_charged");
    private static final NamespacedKey UNSEEN = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "augment_unseen");

    private final GameManager gameManager;
    private final Augments augments;
    private Plugin plugin;

    /** Set while this class spawns a mob or fires an arrow, so that doesn't set off even more of them. */
    private boolean busy = false;

    public AugmentEffects(GameManager gameManager, Augments augments) {
        this.gameManager = gameManager;
        this.augments = augments;
    }

    public void start(Plugin plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private boolean has(Augment augment) {
        return augments.has(augment);
    }

    /** Also true if it's a power of this mob in particular. */
    private boolean has(Augment augment, LivingEntity mob) {
        return !Arenas.isArenaMob(mob) && (has(augment) || CurseEffects.powersOf(mob).contains(augment));
    }

    private static boolean chance(double chance) {
        return ThreadLocalRandom.current().nextDouble() < chance;
    }

    // ---------------------------------------------------------------- Every second

    public void everySecond() {
        Bukkit.getOnlinePlayers().forEach(this::applyGravity);
        for (Player player : Bukkit.getOnlinePlayers()) {
            boolean canGetCold = has(Augment.BITTER_COLD) && isAffected(player);
            if (player.isFreezeTickingLocked() && !canGetCold) player.lockFreezeTicks(false);
        }
        if (!gameManager.isWorldReady()) return;

        keepWeather(Bukkit.getWorld(GameManager.WORLD_NAME));
        if (has(Augment.ANGRY_ENDERMEN)) angerEndermen();

        for (World world : GameManager.gameWorlds()) {
            if (has(Augment.REGROWTH)) {
                for (Enemy enemy : world.getEntitiesByClass(Enemy.class)) {
                    if (enemy instanceof LivingEntity mob && !mob.isDead() && !Arenas.isArenaMob(mob)) heal(mob, 1);
                }
            }
            for (Player player : world.getPlayers()) {
                if (isAffected(player)) affectPlayer(player);
            }
        }
    }

    /** Goes by the clock, because World.isDayTime() is also false during a thunderstorm. */
    private static boolean isNight(World world) {
        return world.getTime() >= 13000 && world.getTime() < 23000;
    }

    /** Arena fights have their own difficulty, so augments stop at the door. */
    private boolean isAffected(Player player) {
        return !gameManager.isFighting(player) && player.getGameMode() == GameMode.SURVIVAL && !player.isDead() && GameManager.isGameWorld(player.getWorld());
    }

    private void keepWeather(World world) {
        if (has(Augment.WATERLOGGED) || has(Augment.THUNDERSTORM)) {
            world.setStorm(true);
            world.setWeatherDuration(WEATHER_TICKS);
        }
        if (has(Augment.THUNDERSTORM)) {
            world.setThundering(true);
            world.setThunderDuration(WEATHER_TICKS);
        }
        if (has(Augment.HOT_SUN)) {
            world.setClearWeatherDuration(WEATHER_TICKS);
        }
    }

    private void affectPlayer(Player player) {
        World world = player.getWorld();
        boolean underOpenSky = isUnderOpenSky(player);

        if (has(Augment.HOT_SUN) && underOpenSky && world.isDayTime() && !player.isInWaterOrRain()) {
            if (player.getInventory().getItem(EquipmentSlot.HEAD).isEmpty()) {
                player.setFireTicks(Math.max(player.getFireTicks(), 30));
            } else if (chance(HELMET_WEAR_CHANCE)) {
                player.damageItemStack(EquipmentSlot.HEAD, 1);
            }
        }
        if (has(Augment.BITTER_COLD)) {
            boolean cold = underOpenSky && player.getEyeLocation().getBlock().getLightFromBlocks() < WARM_LIGHT && !wearsLeather(player);
            player.lockFreezeTicks(cold); // Otherwise the game thaws them faster than this
            if (cold) player.setFreezeTicks(Math.min(player.getMaxFreezeTicks(), player.getFreezeTicks() + FREEZE_TICKS_PER_SECOND));
        }
        if (has(Augment.WATERLOGGED) && player.isInRain() && !player.getInventory().getItemInMainHand().isEmpty() && chance(DROP_CHANCE)) {
            player.dropItem(true);
            player.sendActionBar(Component.text("It slipped out of your wet hands!", NamedTextColor.AQUA));
        }
        if (has(Augment.THUNDERSTORM) && underOpenSky && chance(LIGHTNING_CHANCE)) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            Location strike = player.getLocation().add(random.nextInt(-6, 7), 0, random.nextInt(-6, 7));
            world.strikeLightning(world.getHighestBlockAt(strike).getLocation().add(0, 1, 0));
        }
        if (has(Augment.HOT_FEET) && chance(FIRE_CHANCE)) {
            Block feet = player.getLocation().getBlock();
            if (feet.isEmpty() && feet.getRelative(BlockFace.DOWN).isSolid()) feet.setType(Material.FIRE);
        }
        if (has(Augment.PITCH_BLACK) && world.getEnvironment() == World.Environment.NORMAL && isNight(world)) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0, true, false));
        }
    }

    private static boolean wearsLeather(Player player) {
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (armor != null && Tag.ITEMS_FREEZE_IMMUNE_WEARABLES.isTagged(armor.getType())) return true;
        }
        return false;
    }

    private static boolean isUnderOpenSky(Player player) {
        World world = player.getWorld();
        return world.getEnvironment() == World.Environment.NORMAL
            && world.getHighestBlockYAt(player.getLocation(), HeightMap.MOTION_BLOCKING) < player.getEyeLocation().getY();
    }

    private void applyGravity(Player player) {
        boolean active = has(Augment.MOON_GRAVITY) && !gameManager.isFighting(player) && GameManager.isGameWorld(player.getWorld());
        setModifier(player, Attribute.GRAVITY, "augment_gravity", active ? -0.5 : 0, Operation.MULTIPLY_SCALAR_1);
        setModifier(player, Attribute.SAFE_FALL_DISTANCE, "augment_fall", active ? 4 : 0, Operation.ADD_NUMBER);
    }

    private void angerEndermen() {
        for (World world : GameManager.gameWorlds()) {
            List<Player> players = world.getPlayers().stream()
                .filter(this::isAffected)
                .filter(player -> !(gameManager.getRole(player) instanceof UndeadRole)) // Mobs leave them alone
                .toList();
            if (players.isEmpty()) continue;

            for (Enderman enderman : world.getEntitiesByClass(Enderman.class)) {
                if (enderman.getTarget() != null) continue;
                Player nearest = Collections.min(players, Comparator.comparingDouble(
                    player -> player.getLocation().distanceSquared(enderman.getLocation())));
                if (nearest.getLocation().distanceSquared(enderman.getLocation()) <= ENDERMAN_RANGE * ENDERMAN_RANGE) {
                    enderman.setTarget(nearest);
                }
            }
        }
    }

    private static void heal(LivingEntity mob, double amount) {
        mob.setHealth(Math.min(mob.getAttribute(Attribute.MAX_HEALTH).getValue(), mob.getHealth() + amount));
    }

    // ---------------------------------------------------------------- What mobs are like

    /** Brings every loaded mob in line with today's augments. */
    public void applyToAllMobs() {
        for (World world : GameManager.gameWorlds()) {
            world.getEntitiesByClass(Enemy.class).forEach(mob -> applyTo((LivingEntity) mob));
        }
    }

    /** Covers mobs that just spawned and ones loaded along with their chunk. */
    @EventHandler
    public void onMobAdded(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof Enemy && GameManager.isGameWorld(event.getWorld())) {
            applyTo((LivingEntity) event.getEntity());
        }
    }

    private void applyTo(LivingEntity mob) {
        if (Arenas.isArenaMob(mob)) return;
        // Minecraft applies a mob's speed twice, so this is what makes them really go twice as fast
        setModifier(mob, Attribute.MOVEMENT_SPEED, "augment_speed", has(Augment.DOUBLE_SPEED, mob) ? Math.sqrt(2) - 1 : 0, Operation.MULTIPLY_SCALAR_1);
        setModifier(mob, Attribute.MOVEMENT_SPEED, "augment_tiny_speed", has(Augment.TINY_TERRORS) ? 0.1 : 0, Operation.MULTIPLY_SCALAR_1);
        setModifier(mob, Attribute.SCALE, "augment_scale", has(Augment.GIANTS) ? 0.5 : has(Augment.TINY_TERRORS) ? -0.5 : 0, Operation.MULTIPLY_SCALAR_1);
        setModifier(mob, Attribute.ATTACK_DAMAGE, "augment_damage", has(Augment.GIANTS) ? 0.5 : 0, Operation.MULTIPLY_SCALAR_1);
        setModifier(mob, Attribute.ATTACK_KNOCKBACK, "augment_knockback", has(Augment.HEAVY_HITTERS, mob) ? 2 : 0, Operation.ADD_NUMBER);
        setModifier(mob, Attribute.GRAVITY, "augment_gravity", has(Augment.MOON_GRAVITY) ? -0.5 : 0, Operation.MULTIPLY_SCALAR_1);
        setModifier(mob, Attribute.SAFE_FALL_DISTANCE, "augment_fall", has(Augment.MOON_GRAVITY) ? 4 : 0, Operation.ADD_NUMBER);
        if (isZombie(mob)) {
            setModifier(mob, Attribute.FOLLOW_RANGE, "augment_range", has(Augment.ZOMBIE_SWARMS) ? 2 : 0, Operation.MULTIPLY_SCALAR_1);
        }

        AttributeInstance maxHealth = mob.getAttribute(Attribute.MAX_HEALTH);
        double health = mob.getHealth();
        double before = maxHealth.getValue();
        setModifier(mob, Attribute.MAX_HEALTH, "augment_health", has(Augment.DOUBLE_HEALTH) ? 1 : 0, Operation.MULTIPLY_SCALAR_1);
        double after = maxHealth.getValue();
        if (after != before && health > 0) {
            mob.setHealth(Math.min(after, health * after / before)); // Hurt mobs stay just as hurt
        }

        // These are saved with the mob, so they're marked to be undone later
        if (shouldChange(mob, CHARGED, has(Augment.CHARGED_CREEPERS), mob instanceof Creeper creeper && !creeper.isPowered())) {
            ((Creeper) mob).setPowered(has(Augment.CHARGED_CREEPERS));
        }
        if (shouldChange(mob, UNSEEN, has(Augment.UNSEEN), !mob.isInvisible() && !(mob instanceof Boss))) {
            mob.setInvisible(has(Augment.UNSEEN));
        }
    }

    /** Whether to turn something on that the mob doesn't have yet, or off again if that was done before. Updates the mark. */
    private static boolean shouldChange(LivingEntity mob, NamespacedKey mark, boolean active, boolean canTurnOn) {
        PersistentDataContainer data = mob.getPersistentDataContainer();
        boolean marked = data.has(mark);
        if (active && !marked && canTurnOn) {
            data.set(mark, PersistentDataType.BOOLEAN, true);
            return true;
        }
        if (!active && marked) {
            data.remove(mark);
            return true;
        }
        return false;
    }

    private static boolean isZombie(Entity entity) {
        return entity instanceof Zombie && !(entity instanceof PigZombie);
    }

    /** Changes an attribute, or puts it back to normal if the amount is 0. It's never saved with the mob. */
    static void setModifier(LivingEntity mob, Attribute attribute, String name, double amount, Operation operation) {
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance == null) return;

        NamespacedKey key = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, name);
        AttributeModifier existing = instance.getModifier(key);
        if ((existing == null ? 0 : existing.getAmount()) == amount) return;

        instance.removeModifier(key);
        if (amount != 0) {
            instance.addTransientModifier(new AttributeModifier(key, amount, operation));
        }
    }

    // ---------------------------------------------------------------- Spawning

    @EventHandler
    public void onBabySpawn(CreatureSpawnEvent event) {
        if (has(Augment.BABY_BOOM) && event.getEntity() instanceof Enemy && event.getEntity() instanceof Ageable monster
            && !Arenas.isArenaMob(monster) && GameManager.isGameWorld(monster.getWorld())) {
            monster.setBaby();
        }
    }

    /** Swaps monsters on days when only some kinds may spawn. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOtherKindSpawn(CreatureSpawnEvent event) {
        if (busy || event.getSpawnReason() != SpawnReason.NATURAL || !(event.getEntity() instanceof Enemy)) return;
        Location location = event.getLocation();
        if (!location.getWorld().getName().equals(GameManager.WORLD_NAME)) return;
        // Leave monsters alone that are in the water or the air
        if (location.getBlock().isLiquid() || event.getEntity() instanceof Phantom) return;

        List<EntityType> kinds = augments.onlyKinds();
        if (kinds.isEmpty() || kinds.contains(event.getEntityType())) return;

        event.setCancelled(true);
        spawn(location, pick(kinds), SpawnReason.NATURAL);
        spawnExtraBaby(location);
    }

    /** Extra mobs count as natural ones, so the normal mob limit still keeps the total in check. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNaturalSpawn(CreatureSpawnEvent event) {
        if (busy || event.getSpawnReason() != SpawnReason.NATURAL) return;
        if (!(event.getEntity() instanceof Enemy) || !GameManager.isGameWorld(event.getLocation().getWorld())) return;

        Location location = event.getLocation();
        if ((has(Augment.BIG_BOOMS) || has(Augment.CHARGED_CREEPERS)) && chance(EXTRA_CREEPER_CHANCE)) {
            spawnNear(location, EntityType.CREEPER);
        }
        if (has(Augment.INVASION) && chance(INVADER_CHANCE)) {
            boolean overworld = location.getWorld().getEnvironment() == World.Environment.NORMAL;
            List<EntityType> invaders = overworld ? OVERWORLD_INVADERS : OTHER_INVADERS;
            spawnNear(location, pick(invaders));
        }
        if (location.getWorld().getName().equals(GameManager.WORLD_NAME)) spawnExtraBaby(location);
        if (has(Augment.ZOMBIE_SWARMS) && isZombie(event.getEntity())) {
            for (int i = 1; i < PACK_SIZE; i++) spawnNear(location, event.getEntityType());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobDeath(EntityDeathEvent event) {
        LivingEntity mob = event.getEntity();
        if (!(mob instanceof Enemy) || mob.getKiller() == null || !GameManager.isGameWorld(mob.getWorld()) || Arenas.isArenaMob(mob)) return;

        if (has(Augment.JACKPOT)) {
            event.setDroppedExp(event.getDroppedExp() * 2);
            for (ItemStack drop : event.getDrops()) {
                // Not gear that the mob was wearing or had picked up
                if (drop.getMaxStackSize() > 1) drop.setAmount(Math.min(drop.getMaxStackSize(), drop.getAmount() * 2));
            }
        }
        if (has(Augment.TWO_FOR_ONE) && !(mob instanceof Boss) && chance(REPLACEMENT_CHANCE)) {
            spawn(mob.getLocation(), mob.getType(), SpawnReason.CUSTOM);
        }
    }

    private void spawnExtraBaby(Location location) {
        if (has(Augment.BABY_BOOM) && chance(EXTRA_BABY_CHANCE)) spawnNear(location, pick(augments.onlyKinds()));
    }

    private static <T> T pick(List<T> list) {
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }

    private void spawnNear(Location location, EntityType type) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Location nearby = location.clone().add(random.nextInt(-2, 3), 0, random.nextInt(-2, 3));
        Block feet = nearby.getBlock();
        boolean fits = feet.isPassable() && feet.getRelative(BlockFace.UP).isPassable() && feet.getRelative(BlockFace.DOWN).isSolid()
            && (location.getWorld().getEnvironment() != World.Environment.NORMAL || DarkSpots.isDark(feet));

        spawn(fits ? nearby : location, type, SpawnReason.NATURAL);
    }

    private void spawn(Location location, EntityType type, SpawnReason reason) {
        busy = true;
        try {
            location.getWorld().spawnEntity(location, type, reason);
        } finally {
            busy = false;
        }
    }

    // ---------------------------------------------------------------- Fighting

    @EventHandler
    public void onExplosionPrime(ExplosionPrimeEvent event) {
        if (has(Augment.BIG_BOOMS) && event.getEntity() instanceof Enemy && !Arenas.isArenaMob(event.getEntity())) {
            event.setRadius(event.getRadius() * 2);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSkeletonShoot(EntityShootBowEvent event) {
        if (busy || !has(Augment.SHARPSHOOTERS) || !(event.getEntity() instanceof AbstractSkeleton skeleton)) return;
        if (!GameManager.isGameWorld(skeleton.getWorld()) || Arenas.isArenaMob(skeleton)) return;

        LivingEntity target = skeleton.getTarget();
        float force = event.getForce();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (target == null || !skeleton.isValid() || !target.equals(skeleton.getTarget()) || !skeleton.hasLineOfSight(target)) return;
            busy = true;
            try {
                ((RangedEntity) skeleton).rangedAttack(target, force);
            } finally {
                busy = false;
            }
        }, EXTRA_SHOT_TICKS);
    }

    @EventHandler
    public void onHit(EntityDamageByEntityEvent event) {
        if (!has(Augment.GLASS_CANNONS)) return;
        Entity attacker = attacker(event);
        if (Arenas.isArenaMob(attacker) || Arenas.isArenaMob(event.getEntity())) return;
        boolean playerHitsMob = attacker instanceof Player && event.getEntity() instanceof Enemy;
        boolean mobHitsPlayer = attacker instanceof Enemy && event.getEntity() instanceof Player;
        if (playerHitsMob || mobHitsPlayer) event.setDamage(event.getDamage() * HARDER_HITS);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobHurt(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity mob) || !has(Augment.THORNY, mob) || event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (event.getDamager() instanceof Player player && event.getEntity() instanceof Enemy && GameManager.isGameWorld(player.getWorld())) {
            player.damage(Math.max(1, Math.min(4, event.getFinalDamage() * THORNS_SHARE)));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerHurt(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.getFinalDamage() <= 0) return;
        if (!(attacker(event) instanceof Enemy enemy) || !(enemy instanceof Mob mob) || mob.isDead()) return;

        if (has(Augment.VENOMOUS, mob)) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.POISON, POISON_TICKS, 0));
        }
        if (has(Augment.VAMPIRES, mob)) {
            heal(mob, event.getFinalDamage());
        }
        if (has(Augment.WEB_SLINGERS, mob) && mob instanceof Spider) {
            Block feet = player.getLocation().getBlock();
            if (feet.isEmpty()) feet.setType(Material.COBWEB);
        }
    }

    /** Who is behind an attack. Arrows, fireballs and so on count as whoever fired them. */
    private static Entity attacker(EntityDamageByEntityEvent event) {
        return event.getDamager() instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter
            ? shooter : event.getDamager();
    }

    // ---------------------------------------------------------------- Everything else

    @EventHandler
    public void onCombust(EntityCombustEvent event) {
        if (!has(Augment.SUNPROOF) || event instanceof EntityCombustByBlockEvent || event instanceof EntityCombustByEntityEvent) return;
        if (event.getEntity() instanceof Enemy && GameManager.isGameWorld(event.getEntity().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEnterBed(PlayerBedEnterEvent event) {
        if (has(Augment.INSOMNIA) && GameManager.isGameWorld(event.getPlayer().getWorld())) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(Component.text("You're wide awake. Nobody can sleep tonight.", NamedTextColor.RED));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHungerChange(FoodLevelChangeEvent event) {
        int before = event.getEntity().getFoodLevel();
        if (has(Augment.FAMINE) && !(event.getEntity() instanceof Player player && gameManager.isFighting(player)) && event.getFoodLevel() < before && GameManager.isGameWorld(event.getEntity().getWorld())) {
            event.setFoodLevel(Math.max(0, before - 2 * (before - event.getFoodLevel())));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHeal(EntityRegainHealthEvent event) {
        if (has(Augment.NO_REST) && event.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED
            && event.getEntity() instanceof Player player && isAffected(player)) {
            event.setCancelled(true);
        }
    }
}
