package com.whymertech.worldresetondeath;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Husk;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.roles.UndeadRole;

/** Does what the three {@link Curse}s do that aren't augments. */
public class CurseEffects implements Listener {

    private static final NamespacedKey ELITE_POWERS = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "elite_powers");
    private static final NamespacedKey HUNTER = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "hunter");

    private static final double ELITE_CHANCE = 0.1;
    private static final double ELITE_HEALTH = 3;
    private static final double ELITE_SIZE = 1.25;
    private static final Map<Augment, String> POWERS = new EnumMap<>(Map.of(
        Augment.DOUBLE_SPEED, "Swift",
        Augment.HEAVY_HITTERS, "Brutal",
        Augment.VENOMOUS, "Venomous",
        Augment.VAMPIRES, "Vampiric",
        Augment.THORNY, "Thorny"));

    private static final int NIGHTS_BETWEEN_HUNTS = 3;
    private static final double HUNTER_HEALTH = 80;
    private static final double HUNTER_DAMAGE = 6;
    private static final double HUNTER_SPEED = 0.29; // A zombie's is 0.23
    private static final double HUNTER_RANGE = 48;

    private static final int NIGHT_START = 13000;
    private static final int NIGHT_END = 23000;
    private static final int DAY = 24000;

    private final GameManager gameManager;
    private final BossBar hunterBar = BossBar.bossBar(Component.text("The Hunter"), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
    private Husk hunter;
    private int huntNight;

    public CurseEffects(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public void start(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
    }

    private boolean has(Curse curse) {
        return gameManager.getCurses().contains(curse);
    }

    private void everySecond() {
        if (!gameManager.isWorldReady()) {
            endHunt();
            return;
        }
        World world = Bukkit.getWorld(GameManager.WORLD_NAME);
        if (has(Curse.ENDLESS_NIGHT)) skipDay(world);
        hunt(world);
    }

    // ---------------------------------------------------------------- Endless Night

    /** Goes straight to the next night. Stopping the clock would also stop new augments and everything that counts nights. */
    private static void skipDay(World world) {
        long time = world.getTime();
        long day = world.getFullTime() - time;
        if (time < NIGHT_START) world.setFullTime(day + NIGHT_START);
        if (time >= NIGHT_END) world.setFullTime(day + DAY + NIGHT_START);
    }

    // ---------------------------------------------------------------- Elites

    /** The powers that make a monster an elite. Empty for any other mob. */
    public static List<Augment> powersOf(LivingEntity mob) {
        String powers = mob.getPersistentDataContainer().get(ELITE_POWERS, PersistentDataType.STRING);
        return powers == null ? List.of() : Stream.of(powers.split(",")).map(Augment::valueOf).toList();
    }

    /** Runs last, because player deaths also change the health of new mobs. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL || !has(Curse.ELITES)) return;
        LivingEntity mob = event.getEntity();
        if (!(mob instanceof Enemy) || mob instanceof Boss || !GameManager.isGameWorld(mob.getWorld())) return;
        if (ThreadLocalRandom.current().nextDouble() < ELITE_CHANCE) makeElite(mob);
    }

    public static void makeElite(LivingEntity mob) {
        List<Augment> powers = new ArrayList<>(POWERS.keySet());
        Collections.shuffle(powers);
        powers = powers.subList(0, 2);
        mob.getPersistentDataContainer().set(ELITE_POWERS, PersistentDataType.STRING, powers.stream().map(Augment::name).collect(Collectors.joining(",")));

        var health = mob.getAttribute(Attribute.MAX_HEALTH);
        health.setBaseValue(health.getBaseValue() * ELITE_HEALTH);
        mob.setHealth(health.getValue());
        mob.getAttribute(Attribute.SCALE).setBaseValue(ELITE_SIZE);

        String names = powers.stream().map(POWERS::get).collect(Collectors.joining(" "));
        mob.customName(Component.text(names + " ", NamedTextColor.GOLD).append(Component.translatable(mob.getType().translationKey())));
        mob.setCustomNameVisible(true);
    }

    public static boolean isHunter(Entity entity) {
        return entity.getPersistentDataContainer().has(HUNTER);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity mob = event.getEntity();
        if (mob.getKiller() == null) return;

        if (isHunter(mob)) {
            event.setDroppedExp(100);
            event.getDrops().clear();
            event.getDrops().add(new ItemStack(Material.GOLDEN_APPLE, 2));
            event.getDrops().add(new ItemStack(Material.DIAMOND, 4));
            Bukkit.broadcast(Component.text("The Hunter is dead. Another one will come.", NamedTextColor.GREEN));
        } else if (!powersOf(mob).isEmpty()) {
            event.setDroppedExp(event.getDroppedExp() * 5);
            event.getDrops().add(switch (ThreadLocalRandom.current().nextInt(3)) {
                case 0 -> new ItemStack(Material.GOLDEN_APPLE);
                case 1 -> new ItemStack(Material.DIAMOND, 2);
                default -> new ItemStack(Material.ENDER_PEARL, 2);
            });
        }
    }

    // ---------------------------------------------------------------- Hunted

    private void hunt(World world) {
        int night = gameManager.nightsPassed();
        boolean isNight = world.getTime() >= NIGHT_START && world.getTime() < NIGHT_END;

        if (hunter != null) {
            if (!isNight || night != huntNight || !hunter.isValid()) {
                if (hunter.isValid()) Bukkit.broadcast(Component.text("The Hunter gives up, for now.", NamedTextColor.GRAY));
                endHunt();
            } else {
                chase(world);
            }
            return;
        }
        if (!has(Curse.HUNTED) || !isNight || night < gameManager.getNextHunt()) return;

        // Someone who walled themselves in is safe until they come out
        List<Player> prey = new ArrayList<>(findPrey(world));
        Collections.shuffle(prey);
        for (Player player : prey) {
            Location location = Ambushes.findSpotNear(player);
            if (location == null) continue;

            // Not randomized, or the game sometimes gives it up to 5 times the health
            hunter = world.spawn(location, Husk.class, false, CurseEffects::equipHunter);
            huntNight = night;
            gameManager.setNextHunt(night + NIGHTS_BETWEEN_HUNTS);
            Bukkit.broadcast(Component.text("The Hunter has found " + player.getName() + ".", NamedTextColor.DARK_RED));
            world.playSound(location, Sound.ENTITY_WARDEN_ROAR, 3.0f, 0.8f);
            chase(world);
            return;
        }
    }

    /** Everyone the Hunter can go after. Mobs leave the Undead alone. */
    private List<Player> findPrey(World world) {
        return world.getPlayers().stream()
            .filter(player -> player.getGameMode() == GameMode.SURVIVAL && !player.isDead() && !gameManager.isFighting(player))
            .filter(player -> !(gameManager.getRole(player) instanceof UndeadRole)).toList();
    }

    private static void equipHunter(Husk husk) {
        husk.getPersistentDataContainer().set(HUNTER, PersistentDataType.BOOLEAN, true);
        husk.setAdult();
        husk.setPersistent(false); // It doesn't come back after a restart
        husk.setRemoveWhenFarAway(false);
        husk.setGlowing(true);
        husk.customName(Component.text("The Hunter", NamedTextColor.DARK_RED));
        husk.setCustomNameVisible(true);
        husk.setCanPickupItems(false);

        // Multiplied afterwards if players have died or cleared objectives, just like for any other mob
        husk.getAttribute(Attribute.MAX_HEALTH).setBaseValue(HUNTER_HEALTH);
        husk.setHealth(HUNTER_HEALTH);
        husk.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(HUNTER_DAMAGE);
        husk.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(HUNTER_SPEED);
        husk.getAttribute(Attribute.FOLLOW_RANGE).setBaseValue(HUNTER_RANGE * 2);

        husk.getEquipment().setArmorContents(Stream.of(Material.LEATHER_BOOTS, Material.LEATHER_LEGGINGS, Material.LEATHER_CHESTPLATE, Material.LEATHER_HELMET)
            .map(ItemStack::new)
            .peek(armor -> armor.editMeta(LeatherArmorMeta.class, meta -> meta.setColor(Color.fromRGB(40, 0, 0))))
            .toArray(ItemStack[]::new));
    }

    private void chase(World world) {
        Optional<Player> nearest = findPrey(world).stream()
            .min(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(hunter.getLocation())));
        if (nearest.isPresent()) {
            Player player = nearest.get();
            if (player.getLocation().distance(hunter.getLocation()) > HUNTER_RANGE) {
                Location closer = Ambushes.findSpotNear(player); // There's no outrunning it
                if (closer != null) hunter.teleport(closer);
            }
            hunter.setTarget(player);
        }
        hunterBar.progress((float) Math.clamp(hunter.getHealth() / hunter.getAttribute(Attribute.MAX_HEALTH).getValue(), 0, 1));
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getWorld().equals(world)) player.showBossBar(hunterBar);
            else player.hideBossBar(hunterBar);
        }
    }

    private void endHunt() {
        if (hunter == null) return;
        hunter.remove();
        hunter = null;
        Bukkit.getOnlinePlayers().forEach(player -> player.hideBossBar(hunterBar));
    }
}
