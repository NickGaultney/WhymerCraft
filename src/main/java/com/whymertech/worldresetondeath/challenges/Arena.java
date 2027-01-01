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
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.AbstractCubeMob;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PiglinAbstract;
import org.bukkit.entity.Player;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.building.BuildingWand;

/** One arena, and the fight in it: a few waves of monsters and then a boss. It can be tried as often as it takes. */
class Arena {

    private enum Phase { WAITING, FIGHTING, WON }

    private static final int SECONDS_BETWEEN_WAVES = 5;
    private static final int SECONDS_UNTIL_GLOWING = 30;
    private static final int SECONDS_TO_LEAVE = 30;
    private static final int SECONDS_PER_ABILITY = 7;
    private static final int SECONDS_PER_ABILITY_WHEN_HURT = 4;
    private static final int MOST_HELPERS = 6;
    private static final double LEAST_HEALTH_AFTER_LOSING = 6;
    private static final double SPAWN_DISTANCE = 6;

    final UUID id;
    final UUID owner;
    final String ownerName;
    final Feat feat;
    final ArenaBlueprint blueprint;

    private final Plugin plugin;
    private final GameManager gameManager;
    private final Unlocks unlocks;
    private final ArenaTheme theme;
    /** Only the Builder's arena has this. */
    private final Siege siege;
    private final int secondsBetweenWaves;
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);

    private Phase phase = Phase.WAITING;
    /** Everyone in the fight, with the health they started it with. */
    private final Map<UUID, Double> fighters = new HashMap<>();
    /** Also has the ones who were defeated along the way. */
    private final Set<UUID> tookPart = new HashSet<>();
    private final Set<Mob> monsters = new HashSet<>();
    private final Map<Block, Material> temporaryBlocks = new HashMap<>();
    private Mob boss;
    private double bossHealth;
    private int wave;
    private int waveSize;
    private int waveSeconds;
    private int countdown;
    private int secondsToAbility;
    private boolean useFirstAbility;
    private int fightNumber = 0;

    Arena(Plugin plugin, GameManager gameManager, Unlocks unlocks, BuildingWand wand, UUID id, UUID owner, String ownerName, Feat feat, Block center, BlockFace door) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.unlocks = unlocks;
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName;
        this.feat = feat;
        this.theme = ArenaTheme.of(feat);
        this.blueprint = new ArenaBlueprint(center, door, theme.look());
        this.siege = theme == ArenaTheme.BUILDER ? new Siege(this, wand) : null;
        this.secondsBetweenWaves = siege == null ? SECONDS_BETWEEN_WAVES : Siege.SECONDS_BETWEEN_WAVES;
    }

    Siege siege() {
        return siege;
    }

    boolean isFighting() {
        return phase == Phase.FIGHTING;
    }

    boolean isFighting(Player player) {
        return fighters.containsKey(player.getUniqueId());
    }

    Location exit() {
        return ArenaFinder.exit(blueprint);
    }

    private World world() {
        return blueprint.center().getWorld();
    }

    private List<Player> onlineFighters() {
        return fighters.keySet().stream().map(Bukkit::getPlayer).filter(Objects::nonNull).toList();
    }

    List<Player> fightersNear(Location location, double radius) {
        return onlineFighters().stream().filter(gameManager::isPlaying)
            .filter(player -> player.getLocation().distanceSquared(location) <= radius * radius).toList();
    }

    void tellFighters(Component message) {
        forEachFighter(player -> player.sendMessage(message));
    }

    void forEachFighter(Consumer<Player> action) {
        onlineFighters().forEach(action);
    }

    // ---------------------------------------------------------------- Starting and ending

    /** Called when someone clicks the altar. */
    void tryToStart(Player player) {
        if (phase != Phase.WAITING) return;
        List<Player> inside = world().getPlayers().stream().filter(gameManager::isPlaying).filter(other -> blueprint.isInRoom(other.getLocation())).toList();
        if (inside.stream().noneMatch(other -> other.getUniqueId().equals(owner))) {
            player.sendMessage(Component.text("This is " + ownerName + "'s challenge, so they have to be here too.", NamedTextColor.RED));
            return;
        }

        phase = Phase.FIGHTING;
        fightNumber++;
        wave = 0;
        countdown = secondsBetweenWaves;
        for (Player fighter : inside) {
            fighters.put(fighter.getUniqueId(), fighter.getHealth());
            tookPart.add(fighter.getUniqueId());
            gameManager.setFighting(fighter, true);
            fighter.showBossBar(bar);
            fighter.showTitle(Title.title(Component.text(theme.boss().name(), NamedTextColor.DARK_RED), Component.text(theme.waves() + " waves, and then the boss", NamedTextColor.RED)));
            fighter.playSound(fighter.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.2f);
            if (siege != null) siege.lend(fighter);
        }
        // Anything that got in earlier isn't part of this
        for (Enemy enemy : world().getEntitiesByClass(Enemy.class)) {
            if (blueprint.contains(enemy.getLocation())) enemy.remove();
        }
        blueprint.closeDoor();
        tellFighters(Component.text("The door slams shut. If you die in here you only lose the challenge, not the run.", NamedTextColor.GOLD));
        updateBar();
    }

    /** Ends the fight, whatever the outcome, and leaves the arena ready for another one. */
    private void endFight(Phase next) {
        phase = next;
        fightNumber++;
        onlineFighters().forEach(player -> player.hideBossBar(bar));
        if (siege != null) onlineFighters().forEach(siege::takeBack);
        fighters.keySet().forEach(gameManager::stopFighting);
        fighters.clear();
        tookPart.clear();
        monsters.forEach(Mob::remove);
        monsters.clear();
        boss = null;
        if (siege != null) siege.cleanUp();
        temporaryBlocks.forEach((block, material) -> {
            if (block.getType() == material) block.setType(Material.AIR);
        });
        temporaryBlocks.clear();
        blueprint.openDoor();
    }

    private void win() {
        Location reward = boss.getLocation();
        List<Player> winners = onlineFighters();
        Set<UUID> everyone = new HashSet<>(tookPart);
        endFight(Phase.WON);
        countdown = SECONDS_TO_LEAVE;

        world().dropItem(reward, new ItemStack(Material.DIAMOND, 4));
        world().dropItem(reward, new ItemStack(Material.GOLDEN_APPLE, 2));
        for (Player winner : winners) {
            winner.giveExp(200);
            winner.sendMessage(Component.text(theme.boss().name() + " is defeated! The arena disappears in " + SECONDS_TO_LEAVE + " seconds.", NamedTextColor.GREEN));
        }
        unlocks.unlock(owner, ownerName, feat);
        for (UUID helper : everyone) {
            // Friends only get the role if they've done the feat as well
            Player player = Bukkit.getPlayer(helper);
            if (player != null && unlocks.isReady(helper, feat)) unlocks.unlock(helper, player.getName(), feat);
        }
    }

    /** Takes someone out of the fight. It's over once nobody is left. */
    private void removeFighter(UUID uuid) {
        fighters.remove(uuid);
        gameManager.stopFighting(uuid);
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) {
            player.hideBossBar(bar);
            if (siege != null) siege.takeBack(player);
        }
        if (fighters.isEmpty() && phase == Phase.FIGHTING) {
            endFight(Phase.WAITING);
        }
    }

    /**
     * Puts someone who would have died back outside, as if nothing happened.
     *
     * @return the health they get
     */
    double defeat(Player player) {
        double health = Math.clamp(fighters.getOrDefault(player.getUniqueId(), 0.0), LEAST_HEALTH_AFTER_LOSING, player.getAttribute(Attribute.MAX_HEALTH).getValue());
        removeFighter(player.getUniqueId());
        boolean over = phase == Phase.WAITING;
        // Players can't be moved until the death event is over
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || !gameManager.isWorldReady()) return;
            player.teleport(exit());
            player.setFireTicks(0);
            player.setFreezeTicks(0);
            player.setFallDistance(0);
            for (PotionEffect effect : player.getActivePotionEffects()) {
                if (effect.getType().getCategory() == org.bukkit.potion.PotionEffectTypeCategory.HARMFUL) player.removePotionEffect(effect.getType());
            }
            player.sendMessage(Component.text("You were defeated. ", NamedTextColor.RED)
                .append(Component.text(over ? "Go back in whenever you want to try again." : "Your team is still fighting!", NamedTextColor.GRAY)));
        });
        return health;
    }

    /** Someone who logs off during a fight gives up. */
    void onQuit(Player player) {
        if (!isFighting(player)) return;
        player.teleport(exit());
        removeFighter(player.getUniqueId());
    }

    /** Stops the fight because the arena or the whole world is about to go. */
    void shutDown() {
        if (phase == Phase.FIGHTING) endFight(Phase.WAITING);
    }

    // ---------------------------------------------------------------- Every second

    /** Returns false once the arena has done its job and can go. */
    boolean everySecond() {
        switch (phase) {
            case WAITING -> {
                for (Player player : world().getPlayers()) {
                    if (gameManager.isPlaying(player) && blueprint.isInRoom(player.getLocation())) {
                        player.sendActionBar(Component.text("Right-click the altar in the middle to fight " + theme.boss().name(), NamedTextColor.GOLD));
                    }
                }
            }
            case FIGHTING -> fight();
            case WON -> {
                return --countdown > 0;
            }
        }
        return true;
    }

    private void fight() {
        for (UUID uuid : List.copyOf(fighters.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            // A Miner using x-ray can fly through the walls, but always ends up where they started
            if (player != null && player.getGameMode() == org.bukkit.GameMode.SPECTATOR && !gameManager.isDead(player)) continue;
            if (player == null || !gameManager.isPlaying(player) || !blueprint.contains(player.getLocation())) {
                if (player != null) player.sendMessage(Component.text("You left the fight.", NamedTextColor.RED));
                removeFighter(uuid);
            }
        }
        if (phase != Phase.FIGHTING) return;

        monsters.removeIf(monster -> !monster.isValid());
        for (Mob monster : monsters) {
            if (!blueprint.contains(monster.getLocation())) monster.teleport(findSpawn());
            if (!(monster.getTarget() instanceof Player target) || !isFighting(target)) sendAfter(monster, pickFighter());
        }

        if (boss != null) {
            if (!boss.isValid()) spawnBoss(bossHealth); // It can't have died, because then the fight would be over
            bossHealth = boss.getHealth();
            if (siege != null) siege.refill(onlineFighters());
            if (siege == null || !siege.isBusy()) useAbilities();
        } else if (monsters.isEmpty()) {
            if (siege != null && wave > 0 && countdown == secondsBetweenWaves) siege.supply(onlineFighters());
            if (--countdown <= 0) startWave();
        } else {
            if (++waveSeconds == SECONDS_UNTIL_GLOWING) monsters.forEach(monster -> monster.setGlowing(true)); // So that nobody has to look for the last one
            if (siege != null) siege.everySecond(List.copyOf(monsters), waveSeconds);
        }
        updateBar();
    }

    private Player pickFighter() {
        List<Player> players = onlineFighters().stream().filter(gameManager::isPlaying).toList();
        return players.isEmpty() ? null : players.get(ThreadLocalRandom.current().nextInt(players.size()));
    }

    private void updateBar() {
        if (boss != null) {
            bar.name(Component.text(theme.boss().name(), NamedTextColor.RED));
            bar.progress((float) Math.clamp(boss.getHealth() / boss.getAttribute(Attribute.MAX_HEALTH).getValue(), 0, 1));
        } else if (monsters.isEmpty()) {
            bar.name(Component.text((wave == theme.waves() ? theme.boss().name() + " is coming" : "Wave " + (wave + 1) + " of " + theme.waves() + " is coming")
                + (siege == null ? "" : " in " + countdown), NamedTextColor.YELLOW));
            bar.progress(1);
        } else {
            bar.name(Component.text("Wave " + wave + " of " + theme.waves() + ": " + monsters.size() + " left", NamedTextColor.YELLOW));
            bar.progress((float) Math.clamp((double) monsters.size() / waveSize, 0, 1));
        }
    }

    // ---------------------------------------------------------------- Monsters

    private void startWave() {
        countdown = secondsBetweenWaves;
        waveSeconds = 0;
        if (wave == theme.waves()) {
            spawnBoss(0);
            return;
        }
        wave++;
        waveSize = ArenaTheme.countIn(wave, tookPart.size());
        List<EntityType> types = theme.monstersIn(wave);
        for (int i = 0; i < waveSize; i++) {
            // Each wave of the siege brings something new that the walls have to deal with
            EntityType type = siege != null && i == 0 ? types.getLast() : types.get(ThreadLocalRandom.current().nextInt(types.size()));
            spawn(type, findSpawn());
        }
        world().playSound(blueprint.center().getLocation(), Sound.EVENT_RAID_HORN, 2.0f, 1.0f);
    }

    void summonHelpers() {
        for (int i = 0; i <= tookPart.size() && monsters.size() <= MOST_HELPERS; i++) { // The boss is one of them
            spawn(theme.monstersIn(1).getFirst(), findSpawn());
        }
    }

    private Mob spawn(EntityType type, Location location) {
        // Without the random extras that monsters can get, so that the fight is always equally hard
        Mob monster = (Mob) world().spawn(location, type.getEntityClass(), false, entity -> {
            prepare((Mob) entity);
            if (entity instanceof AbstractCubeMob cube) cube.setSize(2); // It splits into small ones, which don't split again
        });
        monsters.add(monster);
        sendAfter(monster, pickFighter());
        return monster;
    }

    private static void sendAfter(Mob monster, Player player) {
        monster.setTarget(player);
        // Piglins choose who to attack themselves, but they don't forget a grudge
        if (monster instanceof PiglinAbstract) monster.setMemory(MemoryKey.ANGRY_AT, player == null ? null : player.getUniqueId());
    }

    /** Makes a monster part of the fight, which also keeps augments, curses and so on away from it. */
    private static void prepare(Mob monster) {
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
            case VINDICATOR -> Material.IRON_AXE;
            case PIGLIN_BRUTE -> Material.GOLDEN_AXE;
            default -> null;
        };
        if (weapon != null) monster.getEquipment().setItemInMainHand(new ItemStack(weapon));
        for (EquipmentSlot slot : List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
            monster.getEquipment().setDropChance(slot, 0);
        }
    }

    private static void setBase(LivingEntity monster, Attribute attribute, double value) {
        AttributeInstance instance = monster.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    /** Takes in monsters that showed up on their own, such as the small slimes a big one leaves behind. */
    void adopt(Mob monster) {
        prepare(monster);
        monsters.add(monster);
    }

    /** Starts with full health if the health is 0. */
    private void spawnBoss(double health) {
        ArenaTheme.Boss type = theme.boss();
        boolean first = health <= 0;
        double maxHealth = theme.bossHealth(tookPart.size());
        boss = spawn(type.type(), findSpawn());
        boss.getPersistentDataContainer().set(Arenas.ARENA_BOSS, PersistentDataType.BOOLEAN, true);
        if (siege != null) siege.onBossSpawn();
        setBase(boss, Attribute.MAX_HEALTH, maxHealth);
        setBase(boss, Attribute.ATTACK_DAMAGE, type.damage());
        setBase(boss, Attribute.MOVEMENT_SPEED, type.speed());
        setBase(boss, Attribute.SCALE, type.size());
        setBase(boss, Attribute.KNOCKBACK_RESISTANCE, 0.8);
        boss.setHealth(first ? maxHealth : Math.min(health, maxHealth));
        bossHealth = boss.getHealth();
        boss.customName(Component.text(type.name(), NamedTextColor.DARK_RED));
        boss.setCustomNameVisible(true);
        boss.getEquipment().setHelmet(null);
        secondsToAbility = SECONDS_PER_ABILITY;

        if (!first) return;
        for (Player player : onlineFighters()) {
            player.showTitle(Title.title(Component.text(type.name(), NamedTextColor.DARK_RED), isProjectileProof(boss)
                ? Component.text("Arrows bounce right off", NamedTextColor.RED)
                : siege != null ? Component.text("Make it run into a wall that's 2 blocks thick", NamedTextColor.RED) : Component.empty()));
        }
        world().playSound(boss.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 1.2f);
    }

    /** The Warlord has to be fought up close, like a Barbarian would. */
    boolean isProjectileProof(LivingEntity mob) {
        return feat == Feat.BARBARIAN && mob.equals(boss);
    }

    void onHurt(LivingEntity mob, EntityDamageEvent event) {
        if (siege != null && mob.equals(boss)) siege.onBossHurt(mob, event);
    }

    private void useAbilities() {
        if (--secondsToAbility > 0) return;
        boolean hurt = boss.getHealth() < boss.getAttribute(Attribute.MAX_HEALTH).getValue() / 2;
        secondsToAbility = hurt ? SECONDS_PER_ABILITY_WHEN_HURT : SECONDS_PER_ABILITY;
        Player target = boss.getTarget() instanceof Player player ? player : pickFighter();
        if (target == null) return;
        useFirstAbility = !useFirstAbility;
        (useFirstAbility ? theme.boss().first() : theme.boss().second()).use(this, boss, target);
    }

    void onMonsterDeath(LivingEntity monster) {
        monsters.remove(monster);
        if (monster.equals(boss) && phase == Phase.FIGHTING) {
            // Not in the middle of the event, because this removes the other monsters
            int fight = fightNumber;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (phase == Phase.FIGHTING && fight == fightNumber) win();
            });
        }
    }

    // ---------------------------------------------------------------- Helpers for abilities

    /** Does something in a moment, unless the boss or the fight is gone by then. */
    void duringFight(int ticks, Runnable action) {
        int fight = fightNumber;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (fight == fightNumber && boss != null && boss.isValid()) action.run();
        }, ticks);
    }

    void placeForAWhile(Block block, Material material, int ticks) {
        if (!block.isEmpty() || !blueprint.contains(block) || blueprint.isOwnBlock(block)) return;
        block.setType(material);
        temporaryBlocks.put(block, material);
        int fight = fightNumber;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (fight == fightNumber && temporaryBlocks.remove(block) != null && block.getType() == material) block.setType(Material.AIR);
        }, ticks);
    }

    /** Whether there's enough room here for a boss. */
    boolean fits(Location location) {
        Block feet = location.getBlock();
        return blueprint.isInRoom(location) && feet.isPassable() && feet.getRelative(BlockFace.UP).isPassable() && feet.getRelative(0, 2, 0).isPassable();
    }

    /** A spot on the floor away from the players if possible. They may have filled the place with blocks. */
    private Location findSpawn() {
        List<Location> spots = new ArrayList<>();
        for (int x = 2 - ArenaBlueprint.RADIUS; x <= ArenaBlueprint.RADIUS - 2; x++) {
            for (int z = 2 - ArenaBlueprint.RADIUS; z <= ArenaBlueprint.RADIUS - 2; z++) {
                Location spot = blueprint.center().getLocation().add(x + 0.5, 1, z + 0.5);
                if (fits(spot)) spots.add(spot);
            }
        }
        if (spots.isEmpty()) return blueprint.center().getLocation().add(0.5, 2, 0.5);
        Collections.shuffle(spots);
        List<Player> players = onlineFighters();
        return spots.stream().filter(spot -> players.stream().allMatch(player -> !player.getWorld().equals(spot.getWorld()) || player.getLocation().distance(spot) >= SPAWN_DISTANCE))
            .findFirst().orElse(spots.getFirst());
    }

    // ---------------------------------------------------------------- Taking it down

    /** Gets everything out that shouldn't disappear along with the arena. */
    void empty() {
        shutDown();
        Location exit = exit();
        blueprint.forEachBlock(block -> {
            if (block.isEmpty() || blueprint.isOwnBlock(block)) return;
            // Something a player left behind
            if (block.getState(false) instanceof org.bukkit.block.Container container) {
                for (ItemStack item : container.getInventory().getContents()) {
                    if (item != null && !item.isEmpty()) world().dropItem(exit, item);
                }
                container.getInventory().clear();
            }
            block.getDrops(new ItemStack(Material.DIAMOND_PICKAXE)).forEach(drop -> world().dropItem(exit, drop));
            block.setType(Material.AIR, false);
        });
        for (org.bukkit.entity.Entity entity : world().getNearbyEntities(blueprint.center().getLocation(), ArenaBlueprint.RADIUS + 2, ArenaBlueprint.TOP + 2, ArenaBlueprint.RADIUS + 2)) {
            if (!blueprint.contains(entity.getLocation())) continue;
            if (entity instanceof Enemy) entity.remove();
            else if (entity instanceof LivingEntity || entity instanceof Item || entity instanceof org.bukkit.entity.Vehicle) entity.teleport(exit);
        }
    }
}
