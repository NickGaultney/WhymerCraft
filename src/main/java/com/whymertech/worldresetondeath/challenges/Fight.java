package com.whymertech.worldresetondeath.challenges;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.entity.AbstractCubeMob;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PiglinAbstract;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectTypeCategory;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Players in a closed-off place, and the monsters in there with them. Whoever would die is put back outside instead. */
public abstract class Fight {

    private static final double LEAST_HEALTH_AFTER_LOSING = 6;
    private static final double SPAWN_DISTANCE = 6;

    protected final Plugin plugin;
    protected final GameManager gameManager;
    protected final BossBar bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);

    /** Everyone in the fight, with the health they started it with. */
    private final Map<UUID, Double> fighters = new HashMap<>();
    /** Also has the ones who were defeated along the way. */
    protected final Set<UUID> tookPart = new HashSet<>();
    protected final Set<Mob> monsters = new HashSet<>();
    private final Map<Block, Material> temporaryBlocks = new HashMap<>();
    private int fightNumber = 0;

    protected Fight(Plugin plugin, GameManager gameManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
    }

    public abstract Ground ground();

    public abstract boolean isFighting();

    /** Called when the last one is out of it. */
    protected abstract void onNobodyLeft();

    /** What someone who was just defeated gets to hear. */
    protected abstract String consolation(boolean over);

    /** Called when someone is out of the fight, for whatever reason. */
    protected void onOut(Player player) {}

    /** Calls a few ordinary monsters to help a boss. */
    protected abstract void summonHelpers();

    protected abstract World world();

    /** The run may end in the middle of a fight, and then everyone is moved somewhere else. */
    protected boolean isWorldThere() {
        return gameManager.isWorldReady();
    }

    // ---------------------------------------------------------------- Who's in it

    public boolean isFighting(Player player) {
        return fighters.containsKey(player.getUniqueId());
    }

    protected List<Player> onlineFighters() {
        return fighters.keySet().stream().map(Bukkit::getPlayer).filter(Objects::nonNull).toList();
    }

    protected List<Player> fightersNear(Location location, double radius) {
        return onlineFighters().stream().filter(gameManager::canUseAbilities)
            .filter(player -> player.getLocation().distanceSquared(location) <= radius * radius).toList();
    }

    protected void tellFighters(Component message) {
        forEachFighter(player -> player.sendMessage(message));
    }

    protected void forEachFighter(Consumer<Player> action) {
        onlineFighters().forEach(action);
    }

    protected Player pickFighter() {
        List<Player> players = onlineFighters().stream().filter(gameManager::canUseAbilities).toList();
        return players.isEmpty() ? null : players.get(ThreadLocalRandom.current().nextInt(players.size()));
    }

    // ---------------------------------------------------------------- Starting and ending

    protected void addFighters(List<Player> players) {
        fightNumber++;
        for (Player player : players) {
            fighters.put(player.getUniqueId(), player.getHealth());
            tookPart.add(player.getUniqueId());
            gameManager.setFighting(player, true);
            player.showBossBar(bar);
        }
    }

    /** Takes everyone out of it, and removes what belonged to the fight. */
    protected void clearFight() {
        fightNumber++;
        List<Player> players = onlineFighters();
        players.forEach(player -> player.hideBossBar(bar));
        players.forEach(this::onOut);
        fighters.keySet().forEach(gameManager::stopFighting);
        fighters.clear();
        tookPart.clear();
        monsters.forEach(Mob::remove);
        monsters.clear();
        temporaryBlocks.forEach((block, material) -> {
            if (block.getType() == material) block.setType(Material.AIR);
        });
        temporaryBlocks.clear();
    }

    /** Takes someone out of the fight. It's over once nobody is left. */
    protected void removeFighter(UUID uuid) {
        if (fighters.remove(uuid) == null) return;
        gameManager.stopFighting(uuid);
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) {
            player.hideBossBar(bar);
            onOut(player);
        }
        if (fighters.isEmpty() && isFighting()) onNobodyLeft();
    }

    /**
     * Puts someone who would have died back outside, as if nothing happened.
     *
     * @return the health they get
     */
    public double defeat(Player player) {
        double health = Math.clamp(fighters.getOrDefault(player.getUniqueId(), 0.0), LEAST_HEALTH_AFTER_LOSING, player.getAttribute(Attribute.MAX_HEALTH).getValue());
        Location exit = ground().exit();
        removeFighter(player.getUniqueId());
        boolean over = !isFighting();
        // Players can't be moved until the death event is over
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || !isWorldThere()) return;
            player.teleport(exit);
            player.setFireTicks(0);
            player.setFreezeTicks(0);
            player.setFallDistance(0);
            for (PotionEffect effect : player.getActivePotionEffects()) {
                if (effect.getType().getCategory() == PotionEffectTypeCategory.HARMFUL) player.removePotionEffect(effect.getType());
            }
            player.sendMessage(Component.text("You were defeated. ", NamedTextColor.RED).append(Component.text(consolation(over), NamedTextColor.GRAY)));
        });
        return health;
    }

    /** Someone who logs off during a fight gives up. */
    public void onQuit(Player player) {
        if (!isFighting(player)) return;
        player.teleport(ground().exit());
        removeFighter(player.getUniqueId());
    }

    /** Whether someone is still where the fight is. */
    protected boolean isStillIn(Player player) {
        return ground().contains(player.getLocation());
    }

    /** Takes out everyone who isn't there anymore. */
    protected void removeWhoLeft() {
        for (UUID uuid : List.copyOf(fighters.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            // A Miner using x-ray can fly through the walls, but always ends up where they started
            if (player != null && player.getGameMode() == GameMode.SPECTATOR && !gameManager.isDead(player)) continue;
            if (player == null || !gameManager.canUseAbilities(player) || !isStillIn(player)) {
                if (player != null) player.sendMessage(Component.text("You left the fight.", NamedTextColor.RED));
                removeFighter(uuid);
            }
        }
    }

    // ---------------------------------------------------------------- Monsters

    /** Keeps the monsters inside, and after someone who's in the fight. */
    protected void checkMonsters() {
        monsters.removeIf(monster -> !monster.isValid());
        for (Mob monster : monsters) {
            if (!ground().contains(monster.getLocation())) monster.teleport(findSpawn());
            if (!isGoodTarget(monster.getTarget())) sendAfter(monster, pickTarget());
        }
    }

    protected Mob spawn(EntityType type, Location location) {
        // Without the random extras that monsters can get, so that the fight is always equally hard
        Mob monster = (Mob) world().spawn(location, type.getEntityClass(), false, entity -> {
            prepare((Mob) entity);
            if (entity instanceof AbstractCubeMob cube) cube.setSize(2); // It splits into small ones, which don't split again
            strengthen((Mob) entity);
        });
        monsters.add(monster);
        sendAfter(monster, pickTarget());
        return monster;
    }

    /** How much more health monsters have than they normally would. */
    protected double strength() {
        return 1;
    }

    private void strengthen(Mob monster) {
        double strength = strength();
        if (strength == 1) return;
        double health = monster.getAttribute(Attribute.MAX_HEALTH).getBaseValue() * strength;
        setBase(monster, Attribute.MAX_HEALTH, health);
        monster.setHealth(health);
    }

    /** Makes a monster a boss. */
    protected void promote(Mob boss, String name, double health, double damage, double speed, double size) {
        boss.getPersistentDataContainer().set(Arenas.ARENA_BOSS, PersistentDataType.BOOLEAN, true);
        setBase(boss, Attribute.MAX_HEALTH, health * strength());
        setBase(boss, Attribute.ATTACK_DAMAGE, damage);
        setBase(boss, Attribute.MOVEMENT_SPEED, speed);
        setBase(boss, Attribute.SCALE, size);
        setBase(boss, Attribute.KNOCKBACK_RESISTANCE, 0.8);
        boss.setHealth(health * strength());
        boss.customName(Component.text(name, NamedTextColor.DARK_RED));
        boss.setCustomNameVisible(true);
        boss.getEquipment().setHelmet(null);
    }

    /** Who a monster that isn't after anyone goes after. */
    protected LivingEntity pickTarget() {
        return pickFighter();
    }

    protected boolean isGoodTarget(LivingEntity target) {
        return target instanceof Player player && isFighting(player);
    }

    protected static void sendAfter(Mob monster, LivingEntity target) {
        monster.setTarget(target);
        // Piglins choose who to attack themselves, but they don't forget a grudge
        if (monster instanceof PiglinAbstract) monster.setMemory(MemoryKey.ANGRY_AT, target == null ? null : target.getUniqueId());
    }

    /** Makes a monster part of the fight, which also keeps augments, curses and so on away from it. */
    protected void prepare(Mob monster) {
        monster.getPersistentDataContainer().set(Arenas.ARENA_MOB, PersistentDataType.BOOLEAN, true);
        monster.setPersistent(false); // It doesn't come back after a restart
        monster.setRemoveWhenFarAway(false);
        monster.setCanPickupItems(false);
        setBase(monster, Attribute.FOLLOW_RANGE, 48);
        if (monster instanceof PiglinAbstract piglin) piglin.setImmuneToZombification(true);
        if (monster instanceof Hoglin hoglin) hoglin.setImmuneToZombification(true);

        Material weapon = switch (monster.getType()) {
            case SKELETON, STRAY, BOGGED -> Material.BOW;
            case WITHER_SKELETON -> Material.STONE_SWORD;
            case PILLAGER -> Material.CROSSBOW;
            case VINDICATOR -> Material.IRON_AXE;
            case PIGLIN_BRUTE -> Material.GOLDEN_AXE;
            default -> null;
        };
        if (weapon != null) monster.getEquipment().setItemInMainHand(new ItemStack(weapon));
        for (EquipmentSlot slot : List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
            monster.getEquipment().setDropChance(slot, 0);
        }
    }

    protected static void setBase(LivingEntity monster, Attribute attribute, double value) {
        AttributeInstance instance = monster.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    /** Takes in monsters that showed up on their own, such as the small slimes a big one leaves behind. */
    protected void adopt(Mob monster) {
        prepare(monster);
        strengthen(monster);
        monsters.add(monster);
    }

    public void onMonsterDeath(LivingEntity monster) {
        if (monster instanceof Mob mob) monsters.remove(mob);
    }

    /** Some bosses have to be fought up close. */
    protected boolean isProjectileProof(LivingEntity mob) {
        return false;
    }

    void onHurt(LivingEntity mob, EntityDamageEvent event) {}

    // ---------------------------------------------------------------- Helpers for abilities

    /** Does something in a moment, unless the fight is over by then. */
    protected final void later(int ticks, Runnable action) {
        int fight = fightNumber;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (fight == fightNumber) action.run();
        }, ticks);
    }

    /** For what a boss does. It doesn't happen if the boss is gone by then. */
    final void duringFight(Mob boss, int ticks, Runnable action) {
        later(ticks, () -> {
            if (boss.isValid()) action.run();
        });
    }

    protected void placeForAWhile(Block block, Material material, int ticks) {
        if (!block.isEmpty() || !ground().contains(block) || ground().isOwnBlock(block)) return;
        block.setType(material);
        temporaryBlocks.put(block, material);
        later(ticks, () -> {
            if (temporaryBlocks.remove(block) != null && block.getType() == material) block.setType(Material.AIR);
        });
    }

    /** Whether there's enough room here for a boss. */
    protected boolean fits(Location location) {
        Block feet = location.getBlock();
        return ground().isInRoom(location) && feet.isPassable() && feet.getRelative(BlockFace.UP).isPassable() && feet.getRelative(0, 2, 0).isPassable();
    }

    /** A spot on the floor away from the players if possible. They may have filled the place with blocks. */
    protected Location findSpawn() {
        List<Location> all = ground().spawnSpots();
        List<Location> spots = new ArrayList<>(all.stream().filter(this::fits).toList());
        if (spots.isEmpty()) return all.get(all.size() / 2).clone().add(0, 1, 0);
        Collections.shuffle(spots);
        List<Player> players = onlineFighters();
        return spots.stream().filter(spot -> players.stream().allMatch(player -> !player.getWorld().equals(spot.getWorld()) || player.getLocation().distance(spot) >= SPAWN_DISTANCE))
            .findFirst().orElse(spots.getFirst());
    }

    // ---------------------------------------------------------------- Taking it down

    /** Gets everything out that shouldn't disappear along with the place. */
    protected void rescueBelongings() {
        Location exit = ground().exit();
        ground().forEachBlock(block -> {
            if (block.isEmpty() || ground().isOwnBlock(block)) return;
            // Something a player left behind
            if (block.getState(false) instanceof Container container) {
                for (ItemStack item : container.getInventory().getContents()) {
                    if (item != null && !item.isEmpty()) world().dropItem(exit, item);
                }
                container.getInventory().clear();
            }
            block.getDrops(new ItemStack(Material.DIAMOND_PICKAXE)).forEach(drop -> world().dropItem(exit, drop));
            block.setType(Material.AIR, false);
        });
        for (Entity entity : world().getEntities()) {
            if (!ground().contains(entity.getLocation())) continue;
            if (entity instanceof Enemy) entity.remove();
            else if (entity instanceof LivingEntity || entity instanceof Item || entity instanceof Vehicle) {
                entity.setFallDistance(0);
                entity.teleport(exit);
            }
        }
    }
}
