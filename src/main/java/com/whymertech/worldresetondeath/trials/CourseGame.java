package com.whymertech.worldresetondeath.trials;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.BlockVector;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/**
 * Getting across a {@link Course} against the clock. There are fights along the way, and the next part only appears
 * after each of them. One player is enough to get somewhere, but the fights are for everyone who started.
 */
abstract class CourseGame extends TrialGame {

    /** The waves of each fight for one player. A small boss comes along with the very last one. */
    private static final List<List<List<EntityType>>> FIGHTS = List.of(
        List.of(List.of(EntityType.HUSK, EntityType.SKELETON, EntityType.HUSK, EntityType.HUSK)),
        List.of(List.of(EntityType.HUSK, EntityType.STRAY, EntityType.SPIDER, EntityType.HUSK),
            List.of(EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.PILLAGER)),
        List.of(List.of(EntityType.SKELETON)));

    /** How far below the last saved point someone is put back. */
    private static final double DEEPEST_FALL = 4;
    /** Armor helps against it. */
    private static final double FALL_DAMAGE = 6;
    private static final int SECONDS_TO_BREATHE = 3;
    /** How long the clock stands still for one fight. Nobody can hide from it forever. */
    private static final int LONGEST_BREAK = 180;
    /** There isn't room for more. */
    private static final int MOST_PER_WAVE = 14;
    private static final double SPAWN_DISTANCE = 4;
    /** From the edge of the platform. Someone farther away isn't in the fight. */
    private static final double REACH = 6;
    private static final double GUARD_STRAYS = 4;

    protected final SkyPlace sky;
    private final int normalSeconds;
    /** The last platform that each of them has been on. */
    private final Map<UUID, Integer> saved = new HashMap<>();
    /** The ones along the way, with their post. They don't have to be beaten. */
    private final Map<Mob, Location> guards = new HashMap<>();
    private int secondsToFinish;
    private int secondsLeft;
    /** How many fights have been won, which is also the last stage of the course that's there. */
    private int fightsWon;
    private boolean fightGoesOn;
    private int wave;
    private int countdown;
    private int secondsOfFight;

    protected CourseGame(Plugin plugin, GameManager gameManager, Trial trial, SkyPlace place, Outcome outcome, int normalSeconds) {
        super(plugin, gameManager, trial, place, outcome);
        this.sky = place;
        this.normalSeconds = normalSeconds;
    }

    /** Gives them what they need for it. */
    protected abstract void lend(Player player);

    protected void onPutBack(Player player) {}

    /** The one that it lends. */
    protected abstract Relic borrowed();

    /** What bothers them along the way. */
    protected abstract EntityType guard();

    protected abstract int guardsPerStage();

    protected void onGuard(Mob guard) {
        setBase(guard, Attribute.MOVEMENT_SPEED, 0);
        setBase(guard, Attribute.JUMP_STRENGTH, 0);
        setBase(guard, Attribute.KNOCKBACK_RESISTANCE, 1);
    }

    /** Called when someone gets to a platform where the fight isn't over yet. */
    protected void onArrival(Player player) {}

    /** Called when the next part has appeared. */
    protected void onWayOpen() {}

    @Override
    boolean allows(Relic relic) {
        return relic == borrowed();
    }

    @Override
    protected void onStart(List<Player> players) {
        saved.clear();
        secondsToFinish = timeLimit(normalSeconds);
        secondsLeft = secondsToFinish;
        fightsWon = 0;
        players.forEach(this::lend);
        sendGuards();
        showTime();
    }

    @Override
    protected void onSecond() {
        if (fightGoesOn) {
            goOnWithFight();
            if (!isFighting()) return;
            if (fightGoesOn && ++secondsOfFight <= LONGEST_BREAK) {
                updateBar(trial.title() + ": " + (attackers().isEmpty() ? "get ready" : attackers().size() + " left") + ", the clock stands still at " + time(secondsLeft), (double) secondsLeft / secondsToFinish);
                return;
            }
        }
        if (--secondsLeft <= 0) {
            tellFighters(Component.text("Time's up!", NamedTextColor.RED));
            lose();
            return;
        }
        if (secondsLeft == 60 || secondsLeft == 10) tellFighters(Component.text(secondsLeft + " seconds left!", NamedTextColor.RED));
        showTime();
    }

    private void showTime() {
        updateBar(trial.title() + ": " + time(secondsLeft) + " left", (double) secondsLeft / secondsToFinish);
    }

    protected Course course() {
        return sky.course();
    }

    protected int savedPoint(Player player) {
        return saved.getOrDefault(player.getUniqueId(), 0);
    }

    protected boolean isThere(int stage) {
        return stage <= fightsWon;
    }

    /** Puts a block the way it should be right now. */
    protected void restore(BlockVector offset) {
        sky.at(offset).setType(isThere(course().stageOf(offset)) ? course().blocks().get(offset) : Material.AIR, false);
    }

    // ---------------------------------------------------------------- Getting along

    @Override
    void onTick() {
        for (Player player : List.copyOf(world().getPlayers())) {
            if (player.getGameMode() == GameMode.SPECTATOR) continue;
            if (isFighting(player)) {
                follow(player);
                if (!isFighting()) return;
            } else if (gameManager.canUseAbilities(player) && sky.isInRoom(player.getLocation()) && player.getLocation().getY() < SkyPlace.HEIGHT - 3) {
                leave(player);
            }
        }
        if (fightGoesOn) attackers().forEach(this::keepOnPlatform);
    }

    @Override
    protected void win() {
        // Without the wings that they borrowed, it would be a long fall
        List<Player> gliding = onlineFighters().stream().filter(Player::isGliding).toList();
        super.win();
        gliding.forEach(this::leave);
    }

    @Override
    protected void lose() {
        List<Player> players = onlineFighters();
        super.lose();
        players.forEach(this::leave);
    }

    @Override
    protected void clearFight() {
        super.clearFight();
        guards.clear();
        fightGoesOn = false;
        if (isWon()) return; // They're still standing on it
        fightsWon = 0;
        for (BlockVector offset : course().blocks().keySet()) {
            if (course().stageOf(offset) > 0) restore(offset);
        }
    }

    /** Takes someone back down who jumped off when it wasn't going on. */
    private void leave(Player player) {
        player.setFallDistance(0);
        player.setVelocity(new Vector());
        player.teleport(sky.exit());
    }

    protected void follow(Player player) {
        Location location = player.getLocation();
        List<Course.Platform> platforms = course().platforms();
        int point = savedPoint(player);
        if (!sky.isInRoom(location) || location.getY() < sky.on(platforms.get(point)).getY() - DEEPEST_FALL) {
            fall(player);
            return;
        }
        for (int next = platforms.size() - 1; next > point; next--) {
            if (!isThere(platforms.get(next).stage()) || !sky.isOn(platforms.get(next), location)) continue;
            reach(player, next);
            return;
        }
    }

    protected void reach(Player player, int point) {
        save(player, point);
        if (course().fights().indexOf(point) != fightsWon) return;
        if (!fightGoesOn) startFight();
        onArrival(player);
    }

    protected void save(Player player, int point) {
        saved.put(player.getUniqueId(), point);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1, 1.5f);
        player.sendActionBar(Component.text("Saved! You come back here when you fall", NamedTextColor.GREEN));
    }

    /** It hurts, and then they're back where they were. */
    protected void fall(Player player) {
        player.setFallDistance(0);
        player.setNoDamageTicks(0); // It counts, even right after a hit
        player.damage(FALL_DAMAGE, DamageSource.builder(DamageType.MOB_ATTACK_NO_AGGRO).build());
        if (isFighting(player)) putBack(player); // Or that was too much
    }

    protected void putBack(Player player) {
        Course.Platform platform = course().platforms().get(savedPoint(player));
        Location location = sky.on(platform);
        int index = course().path().indexOf(platform.center());
        if (index + 1 < course().path().size()) location.setDirection(sky.at(course().path().get(index + 1)).getLocation().add(0.5, 1, 0.5).subtract(location).toVector());
        player.setFallDistance(0);
        player.setVelocity(new Vector());
        player.teleport(location);
        player.playSound(location, Sound.ENTITY_BREEZE_LAND, 1, 0.7f);
        onPutBack(player);
    }

    // ---------------------------------------------------------------- Fights

    protected boolean doesFightGoOn() {
        return fightGoesOn;
    }

    /** Where the next fight is, or the one that's going on. */
    private Course.Platform battlefield() {
        return course().platforms().get(course().fights().get(fightsWon));
    }

    /** The ones that have to be beaten. */
    private List<Mob> attackers() {
        return monsters.stream().filter(monster -> monster.isValid() && !guards.containsKey(monster)).toList();
    }

    private void startFight() {
        fightGoesOn = true;
        wave = 0;
        secondsOfFight = 0;
        countdown = SECONDS_TO_BREATHE;
        guards.keySet().forEach(guard -> guard.setAware(false)); // Everyone is busy enough
        tellFighters(Component.text("You're not alone here! The way on appears once all the monsters are dead.", NamedTextColor.RED));
    }

    private void goOnWithFight() {
        if (!attackers().isEmpty()) return;
        List<List<EntityType>> waves = FIGHTS.get(fightsWon);
        if (wave == waves.size()) {
            endFight();
            return;
        }
        if (--countdown > 0) return;
        countdown = SECONDS_TO_BREATHE;
        List<EntityType> types = waves.get(wave++);
        for (int i = 0; i < Math.min(MOST_PER_WAVE, scaled(types.size())); i++) spawn(types.get(i % types.size()), findSpawn());
        if (fightsWon == course().fights().size() - 1) {
            Hunter hunter = Hunter.pickForOutside();
            sendHunter(hunter, findSpawn());
            tellFighters(Component.text(hunter.name() + " guards the end!", NamedTextColor.RED));
        }
        forEachFighter(player -> player.playSound(player.getLocation(), Sound.EVENT_RAID_HORN, 0.5f, 1.2f));
    }

    private void endFight() {
        fightGoesOn = false;
        fightsWon++;
        if (fightsWon == course().fights().size()) {
            tellFighters(Component.text("You made it, with " + time(secondsLeft) + " left!", NamedTextColor.GREEN));
            win();
            return;
        }
        for (BlockVector offset : course().blocks().keySet()) {
            if (course().stageOf(offset) != fightsWon) continue;
            restore(offset);
            world().spawnParticle(Particle.END_ROD, sky.at(offset).getLocation().add(0.5, 0.5, 0.5), 1, 0.3, 0.3, 0.3, 0.01);
        }
        guards.keySet().forEach(guard -> {
            guard.setTarget(null);
            guard.setAware(true);
        });
        sendGuards();
        forEachFighter(player -> player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1, 1.4f));
        tellFighters(Component.text("The way on is there! " + time(secondsLeft) + " left.", NamedTextColor.GREEN));
        onWayOpen();
    }

    private void sendGuards() {
        List<Course.Post> posts = new ArrayList<>(course().posts(fightsWon));
        Collections.shuffle(posts);
        for (Course.Post post : posts.subList(0, Math.clamp(guardsPerStage(), 0, posts.size()))) {
            Location location = sky.at(post.feet()).getLocation().add(0.5, 0, 0.5);
            Mob guard = spawn(guard(), location);
            guards.put(guard, location);
            onGuard(guard);
        }
    }

    /** How many of the ones along the way are still alive. */
    protected int countGuards() {
        return (int) guards.keySet().stream().filter(Mob::isValid).count();
    }

    /** A spot on the platform with the fight, not too close to anyone. */
    @Override
    protected Location findSpawn() {
        if (!fightGoesOn) return sky.start();
        Course.Platform platform = battlefield();
        List<Location> spots = new ArrayList<>();
        int radius = platform.radius() - 1;
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                Block feet = sky.at(platform.center()).getRelative(x, 1, z);
                if (feet.isPassable() && feet.getRelative(0, 1, 0).isPassable()) spots.add(feet.getLocation().add(0.5, 0, 0.5));
            }
        }
        Collections.shuffle(spots);
        List<Player> players = onlineFighters();
        return spots.stream().filter(spot -> players.stream().allMatch(player -> !player.getWorld().equals(spot.getWorld()) || player.getLocation().distance(spot) >= SPAWN_DISTANCE))
            .findFirst().orElse(spots.getFirst());
    }

    private boolean isNear(LivingEntity entity, double sideways, double up) {
        Vector offset = entity.getLocation().toVector().subtract(sky.on(battlefield()).toVector());
        double reach = battlefield().radius() + sideways;
        return Math.abs(offset.getX()) <= reach && Math.abs(offset.getZ()) <= reach && offset.getY() >= -2 && offset.getY() <= up;
    }

    /** Or knocking them off would be the easiest way to win. */
    private void keepOnPlatform(Mob monster) {
        if (isNear(monster, 3, 12)) return;
        monster.setFallDistance(0);
        monster.setVelocity(new Vector());
        monster.teleport(findSpawn());
    }

    /** Only whoever is there. The others may be far below, and they'd jump after them. */
    @Override
    protected boolean isGoodTarget(LivingEntity target) {
        return super.isGoodTarget(target) && gameManager.canUseAbilities((Player) target) && isNear(target, REACH, 12);
    }

    @Override
    protected LivingEntity pickTarget() {
        return fightGoesOn ? pick(onlineFighters().stream().filter(this::isGoodTarget)) : null;
    }

    private static Player pick(Stream<Player> players) {
        List<Player> all = new ArrayList<>(players.toList());
        Collections.shuffle(all);
        return all.isEmpty() ? null : all.getFirst();
    }

    @Override
    boolean mayTarget(Mob monster, LivingEntity target) {
        if (!super.mayTarget(monster, target)) return false;
        if (!(target instanceof Player player)) return true;
        return guards.containsKey(monster) ? !isResting(player) : fightGoesOn && isGoodTarget(player);
    }

    /** Whether someone is at the start or where a fight was. There they can eat in peace, but it takes time. */
    private boolean isResting(Player player) {
        int point = savedPoint(player);
        return (point == 0 || course().fights().contains(point)) && sky.isOn(course().platforms().get(point), player.getLocation());
    }

    @Override
    protected void checkMonsters() {
        monsters.removeIf(monster -> !monster.isValid());
        guards.keySet().removeIf(guard -> !guard.isValid());
        guards.forEach((guard, post) -> {
            if (!sky.isInRoom(guard.getLocation()) || !roams() && guard.getLocation().distance(post) > GUARD_STRAYS) guard.teleport(post);
            if (fightGoesOn) return;
            if (!super.isGoodTarget(guard.getTarget()) || isResting((Player) guard.getTarget())) {
                // By themselves, phantoms would only notice someone who is close
                sendAfter(guard, roams() ? pick(onlineFighters().stream().filter(player -> gameManager.canUseAbilities(player) && !isResting(player))) : null);
            }
        });
        if (!fightGoesOn) return;
        for (Mob monster : attackers()) {
            if (!isGoodTarget(monster.getTarget())) sendAfter(monster, pickTarget());
        }
    }

    /** Whether the ones along the way go wherever they want. */
    protected boolean roams() {
        return false;
    }
}
