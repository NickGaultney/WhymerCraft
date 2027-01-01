package com.whymertech.worldresetondeath;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

import com.destroystokyo.paper.entity.RangedEntity;
import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.attribute.AttributeModifier.Operation;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PigZombie;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityCombustByBlockEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.whymertech.worldresetondeath.roles.UndeadRole;

/** Gives the mobs a different {@link Augment} every morning. */
public class Augments implements Listener {

    private static final int PACK_SIZE = 5;
    private static final double EXTRA_CREEPER_CHANCE = 0.3;
    private static final double INVADER_CHANCE = 0.5;
    private static final double ENDERMAN_RANGE = 64;
    private static final int POISON_TICKS = 5 * 20;
    private static final int EXTRA_SHOT_TICKS = 20; // Halfway between a skeleton's normal shots on Hard

    private static final List<EntityType> OVERWORLD_INVADERS = List.of(EntityType.HUSK, EntityType.STRAY, EntityType.BOGGED,
        EntityType.CAVE_SPIDER, EntityType.BLAZE, EntityType.WITHER_SKELETON, EntityType.MAGMA_CUBE, EntityType.PILLAGER,
        EntityType.VINDICATOR);
    private static final List<EntityType> OTHER_INVADERS = List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.CREEPER,
        EntityType.SPIDER, EntityType.STRAY, EntityType.BOGGED, EntityType.VINDICATOR);

    private final GameManager gameManager;
    private Plugin plugin;

    private Augment current;
    private int currentGame = -1;
    private int currentDay = -1;

    /** Set while this class spawns a mob or fires an arrow, so that doesn't set off even more of them. */
    private boolean busy = false;

    public Augments(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public void start(Plugin plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            update();
            if (current == Augment.ANGRY_ENDERMEN) angerEndermen();
        }, 1, 20);
    }

    // ---------------------------------------------------------------- Choosing one

    /** Today's augment, or null if they're turned off. */
    public Augment getCurrent() {
        return current;
    }

    /** Switches to today's augment if it isn't active yet. */
    public void update() {
        if (!gameManager.isWorldReady()) return;

        int game = gameManager.getGameNumber();
        int day = gameManager.nightsPassed();
        boolean isNewMorning = game == currentGame && day > currentDay;
        currentGame = game;
        currentDay = day;

        Augment today = gameManager.isAugmentsEnabled() ? pick(game, day) : null;
        if (today == current) return;

        current = today;
        for (World world : GameManager.gameWorlds()) {
            world.getEntitiesByClass(Enemy.class).forEach(mob -> applyTo((LivingEntity) mob));
        }
        if (isNewMorning && current != null) {
            GameManager.gameWorlds().forEach(world -> world.getPlayers().forEach(this::announce));
        }
    }

    /**
     * The augment for one day of a run. They come up in a random order, and none comes back until all of them have
     * had a turn. It's always the same for the same day, so restarting the server doesn't change it.
     */
    public static Augment pick(int game, int day) {
        int count = Augment.values().length;
        return order(game, day / count).get(day % count);
    }

    private static List<Augment> order(int game, int round) {
        List<Augment> order = new ArrayList<>(List.of(Augment.values()));
        Collections.shuffle(order, new Random(game * 7919L + round * 104729L));

        // The last one of the previous round shouldn't be the first one of this round too
        if (round > 0 && order.getFirst() == order(game, round - 1).getLast()) {
            Collections.swap(order, 0, 1);
        }
        return order;
    }

    private void announce(Player player) {
        player.showTitle(Title.title(Component.text(current.title(), NamedTextColor.GOLD), Component.text(current.description(), NamedTextColor.YELLOW)));
        player.playSound(player.getLocation(), Sound.BLOCK_BELL_USE, 1.0f, 0.7f);
        describe(player);
    }

    /** Tells a player what today's augment is, if there is one. */
    public void describe(Player player) {
        update();
        if (current != null) {
            player.sendMessage(Component.text("Today's augment: " + current.title() + ". ", NamedTextColor.GOLD)
                .append(Component.text(current.description(), NamedTextColor.YELLOW)));
        }
    }

    // ---------------------------------------------------------------- Attributes

    /** Covers mobs that just spawned and ones loaded along with their chunk. */
    @EventHandler
    public void onMobAdded(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof Enemy && GameManager.isGameWorld(event.getWorld())) {
            applyTo((LivingEntity) event.getEntity());
        }
    }

    private void applyTo(LivingEntity mob) {
        // Minecraft applies a mob's speed twice, so this is what makes them really go twice as fast
        setModifier(mob, Attribute.MOVEMENT_SPEED, "augment_speed", current == Augment.DOUBLE_SPEED ? Math.sqrt(2) - 1 : 0, Operation.MULTIPLY_SCALAR_1);
        setModifier(mob, Attribute.ATTACK_KNOCKBACK, "augment_knockback", current == Augment.HEAVY_HITTERS ? 2 : 0, Operation.ADD_NUMBER);
        if (mob instanceof Zombie && !(mob instanceof PigZombie)) {
            setModifier(mob, Attribute.FOLLOW_RANGE, "augment_range", current == Augment.ZOMBIE_SWARMS ? 2 : 0, Operation.MULTIPLY_SCALAR_1);
        }

        AttributeInstance maxHealth = mob.getAttribute(Attribute.MAX_HEALTH);
        double health = mob.getHealth();
        double before = maxHealth.getValue();
        setModifier(mob, Attribute.MAX_HEALTH, "augment_health", current == Augment.DOUBLE_HEALTH ? 1 : 0, Operation.MULTIPLY_SCALAR_1);
        double after = maxHealth.getValue();
        if (after != before && health > 0) {
            mob.setHealth(Math.min(after, health * after / before)); // Hurt mobs stay just as hurt
        }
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

    /** Extra mobs count as natural ones, so the normal mob limit still keeps the total in check. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNaturalSpawn(CreatureSpawnEvent event) {
        if (busy || current == null || event.getSpawnReason() != SpawnReason.NATURAL) return;
        if (!(event.getEntity() instanceof Enemy) || !GameManager.isGameWorld(event.getLocation().getWorld())) return;

        ThreadLocalRandom random = ThreadLocalRandom.current();
        Location location = event.getLocation();
        switch (current) {
            case BIG_BOOMS -> {
                if (random.nextDouble() < EXTRA_CREEPER_CHANCE) spawnNear(location, EntityType.CREEPER);
            }
            case INVASION -> {
                boolean overworld = location.getWorld().getEnvironment() == World.Environment.NORMAL;
                List<EntityType> invaders = overworld ? OVERWORLD_INVADERS : OTHER_INVADERS;
                if (random.nextDouble() < INVADER_CHANCE) spawnNear(location, invaders.get(random.nextInt(invaders.size())));
            }
            case ZOMBIE_SWARMS -> {
                if (event.getEntity() instanceof Zombie && !(event.getEntity() instanceof PigZombie)) {
                    for (int i = 1; i < PACK_SIZE; i++) spawnNear(location, event.getEntityType());
                }
            }
            default -> {}
        }
    }

    private void spawnNear(Location location, EntityType type) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Location nearby = location.clone().add(random.nextInt(-2, 3), 0, random.nextInt(-2, 3));
        Block feet = nearby.getBlock();
        boolean fits = feet.isPassable() && feet.getRelative(BlockFace.UP).isPassable() && feet.getRelative(BlockFace.DOWN).isSolid();

        busy = true;
        try {
            location.getWorld().spawnEntity(fits ? nearby : location, type, SpawnReason.NATURAL);
        } finally {
            busy = false;
        }
    }

    // ---------------------------------------------------------------- Fighting

    private void angerEndermen() {
        for (World world : GameManager.gameWorlds()) {
            List<Player> players = world.getPlayers().stream()
                .filter(player -> player.getGameMode() == GameMode.SURVIVAL && !player.isDead())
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

    @EventHandler
    public void onExplosionPrime(ExplosionPrimeEvent event) {
        if (current == Augment.BIG_BOOMS && event.getEntity() instanceof Enemy) {
            event.setRadius(event.getRadius() * 2);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSkeletonShoot(EntityShootBowEvent event) {
        if (busy || current != Augment.SHARPSHOOTERS || !(event.getEntity() instanceof AbstractSkeleton skeleton)) return;
        if (!GameManager.isGameWorld(skeleton.getWorld())) return;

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

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerHurt(EntityDamageByEntityEvent event) {
        if (current != Augment.VENOMOUS && current != Augment.VAMPIRES) return;
        if (!(event.getEntity() instanceof Player player) || event.getFinalDamage() <= 0) return;

        Entity attacker = event.getDamager();
        if (attacker instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) {
            attacker = shooter;
        }
        if (!(attacker instanceof Enemy) || !(attacker instanceof Mob mob) || mob.isDead()) return;

        if (current == Augment.VENOMOUS) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.POISON, POISON_TICKS, 0));
        } else {
            mob.setHealth(Math.min(mob.getAttribute(Attribute.MAX_HEALTH).getValue(), mob.getHealth() + event.getFinalDamage()));
        }
    }

    @EventHandler
    public void onCombust(EntityCombustEvent event) {
        if (current != Augment.SUNPROOF || event instanceof EntityCombustByBlockEvent || event instanceof EntityCombustByEntityEvent) return;
        if (event.getEntity() instanceof Enemy && GameManager.isGameWorld(event.getEntity().getWorld())) {
            event.setCancelled(true);
        }
    }
}
