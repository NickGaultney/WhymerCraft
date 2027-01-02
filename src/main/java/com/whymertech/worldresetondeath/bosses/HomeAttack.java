package com.whymertech.worldresetondeath.bosses;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.block.Sign;
import org.bukkit.block.TileState;
import org.bukkit.entity.DragonFireball;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.HomeBase;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.roles.TrapperRole;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/** The second part of the dragon fight, in which a copy of it attacks the home base. The real one waits in The End. */
final class HomeAttack {

    private enum State { CIRCLING, WARNING, DIVING, RESTING, FLEEING }

    /** @param where null once it's not there anymore */
    private record Target(String name, Kind kind, Supplier<Location> where) {}

    private enum Kind { ZOMBIE, REVIVER, BUILDING, PLAYER }

    private static final NamespacedKey DIVES = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "dragon_dives");
    /** Nothing further away than this gets broken. */
    private static final double RANGE = 48;
    static final int WARNING_TICKS = 8 * 20;
    private static final int CIRCLING_TICKS = 8 * 20;
    private static final int RESTING_TICKS = 5 * 20;
    private static final int FLEEING_TICKS = 4 * 20;
    private static final int TICKS_BETWEEN_FIREBALLS = 4 * 20;
    /** This much of its health makes it break off a dive. */
    private static final double ENOUGH_DAMAGE = 0.05;
    private static final int DIVES_UNTIL_DEAD = 3;
    private static final double BLAST_RADIUS = 3;
    private static final double HIT_RADIUS = 4.5;
    private static final int CHUNKS_AROUND = 4;

    private final Plugin plugin;
    private final GameManager gameManager;
    private final WorldKeeper worlds;
    private final Repairs repairs;
    private final BossRecord record;
    /** What belongs to something else, like a trial. */
    private final Predicate<Block> isOffLimits;
    private final Runnable onFled;

    private final Location middle;
    private final EnderDragon dragon;
    private final Flight flight;
    private final BossBar bar = BossBar.bossBar(Component.text("Ender Dragon", NamedTextColor.LIGHT_PURPLE), 1, BossBar.Color.PINK, BossBar.Overlay.NOTCHED_20);
    private State state = State.CIRCLING;
    private Target target;
    private int ticks;
    private double turned;
    private double healthBefore;
    private Location landing;

    /** @param health how much it has left, of this much */
    HomeAttack(Plugin plugin, GameManager gameManager, Repairs repairs, BossRecord record, Predicate<Block> isOffLimits, double health, double maxHealth, Runnable onFled) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.worlds = gameManager.getWorlds();
        this.repairs = repairs;
        this.record = record;
        this.isOffLimits = isOffLimits;
        this.onFled = onFled;
        HomeBase base = gameManager.getHomeBase();
        this.middle = base != null ? base.center().getLocation().add(0.5, 1, 0.5) : gameManager.getGameSpawnLocation();
        World world = middle.getWorld();
        for (int x = -CHUNKS_AROUND; x <= CHUNKS_AROUND; x++) {
            for (int z = -CHUNKS_AROUND; z <= CHUNKS_AROUND; z++) world.addPluginChunkTicket(middle.getBlockX() / 16 + x, middle.getBlockZ() / 16 + z, plugin);
        }
        this.dragon = world.spawn(orbit(40, 45), EnderDragon.class, made -> {
            made.setPersistent(false); // The fight starts this part over after a restart
            made.getPersistentDataContainer().set(Bosses.BOSS, PersistentDataType.BOOLEAN, true);
            made.setPhase(EnderDragon.Phase.HOVER);
        });
        dragon.getAttribute(Attribute.MAX_HEALTH).setBaseValue(maxHealth);
        dragon.setHealth(health);
        this.flight = new Flight(dragon);
    }

    EnderDragon dragon() {
        return dragon;
    }

    Location middle() {
        return middle.clone();
    }

    private World world() {
        return middle.getWorld();
    }

    List<Player> playersNear() {
        return world().getPlayers().stream().filter(gameManager::isPlaying).filter(player -> player.getLocation().distance(middle) < 2 * RANGE).toList();
    }

    void stop() {
        for (Player player : Bukkit.getOnlinePlayers()) player.hideBossBar(bar);
        dragon.remove();
        for (int x = -CHUNKS_AROUND; x <= CHUNKS_AROUND; x++) {
            for (int z = -CHUNKS_AROUND; z <= CHUNKS_AROUND; z++) world().removePluginChunkTicket(middle.getBlockX() / 16 + x, middle.getBlockZ() / 16 + z, plugin);
        }
    }

    // ---------------------------------------------------------------- Flying

    private Location orbit(double radius, double height) {
        return middle.clone().add(radius * Math.cos(turned), height, radius * Math.sin(turned));
    }

    /** High enough to clear what's under it. */
    private double heightAt(Location spot, double above) {
        int ground = world().getHighestBlockYAt(spot.getBlockX(), spot.getBlockZ(), HeightMap.MOTION_BLOCKING);
        return Math.min(world().getMaxHeight() - 10, Math.max(middle.getY(), ground) + above);
    }

    void tick() {
        ticks++;
        turned += 0.025;
        switch (state) {
            case CIRCLING -> {
                Location goal = orbit(24, 0);
                goal.setY(heightAt(goal, 15));
                flight.moveTo(goal, 1);
                if (ticks % TICKS_BETWEEN_FIREBALLS == 0) shoot();
                if (ticks >= CIRCLING_TICKS) warn();
            }
            case WARNING -> {
                Location at = target.where().get();
                if (at == null) {
                    tell(Component.text("The dragon has lost sight of " + target.name() + ".", NamedTextColor.GREEN));
                    enter(State.CIRCLING);
                    return;
                }
                Location goal = at.clone().add(12 * Math.cos(turned * 1.6), 0, 12 * Math.sin(turned * 1.6));
                goal.setY(heightAt(goal, 13));
                flight.moveTo(goal, 1);
                if (ticks % 4 == 0) mark(at);
                if (healthBefore - dragon.getHealth() >= dragon.getAttribute(Attribute.MAX_HEALTH).getValue() * ENOUGH_DAMAGE) {
                    tell(Component.text("You hit it hard enough! The dragon breaks off.", NamedTextColor.GREEN));
                    world().playSound(flight.location(), Sound.ENTITY_ENDER_DRAGON_HURT, 5, 0.8f);
                    enter(State.CIRCLING);
                } else if (ticks >= WARNING_TICKS) {
                    world().playSound(flight.location(), Sound.ENTITY_ENDER_DRAGON_FLAP, 5, 0.6f);
                    enter(State.DIVING);
                }
            }
            case DIVING -> {
                Location at = target.where().get();
                if (at == null) at = landing;
                else landing = at;
                if (flight.moveTo(at, 1.3) || ticks > 200) {
                    hit(at);
                    enter(State.RESTING);
                }
            }
            case RESTING -> {
                flight.moveTo(landing, 1);
                if (ticks >= RESTING_TICKS) enter(State.CIRCLING);
            }
            case FLEEING -> {
                flight.moveTo(flight.location().add(Math.cos(turned) * 20, 25, Math.sin(turned) * 20), 1.2);
                if (ticks >= FLEEING_TICKS) onFled.run();
            }
        }
    }

    private void enter(State next) {
        state = next;
        ticks = 0;
    }

    void everySecond() {
        double left = dragon.getHealth() / dragon.getAttribute(Attribute.MAX_HEALTH).getValue();
        bar.progress((float) Math.clamp(left, 0, 1));
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getWorld().equals(world()) && player.getLocation().distance(middle) < 3 * RANGE) player.showBossBar(bar);
            else player.hideBossBar(bar);
        }
    }

    boolean isFleeing() {
        return state == State.FLEEING;
    }

    void flee() {
        world().playSound(flight.location(), Sound.ENTITY_ENDER_DRAGON_DEATH, 5, 1.6f);
        enter(State.FLEEING);
    }

    // ---------------------------------------------------------------- What it goes for

    private void warn() {
        target = chooseTarget();
        if (target == null) {
            ticks = CIRCLING_TICKS / 2; // Nobody and nothing is here right now
            return;
        }
        healthBefore = dragon.getHealth();
        landing = target.where().get();
        enter(State.WARNING);
        for (int roar = 0; roar < 2; roar++) world().playSound(middle, Sound.ENTITY_ENDER_DRAGON_GROWL, 5, 0.7f + roar * 0.2f);
        tell(Component.text("The dragon is going for " + target.name() + "! ", NamedTextColor.RED)
            .append(Component.text("Hit it hard in the next " + WARNING_TICKS / 20 + " seconds to stop it.", NamedTextColor.YELLOW)));
    }

    /** First the zombies of dead players, then what could bring them back, and then everything else. */
    private Target chooseTarget() {
        Zombie zombie = world().getEntitiesByClass(Zombie.class).stream().filter(TrapperRole::isPlayerZombie)
            .filter(found -> found.getLocation().distance(middle) <= RANGE).min(Comparator.comparingDouble(found -> found.getLocation().distance(middle))).orElse(null);
        if (zombie != null) return new Target(zombie.getName() + "'s zombie", Kind.ZOMBIE, () -> zombie.isValid() ? zombie.getLocation() : null);

        HomeBase base = gameManager.getHomeBase();
        if (base != null && base.dispenser().getType() == Material.DISPENSER) {
            return new Target("the reviver", Kind.REVIVER, () -> base.dispenser().getType() == Material.DISPENSER ? base.zombieSpot() : null);
        }

        List<Block> blocks = worlds.placedNear(middle, RANGE).stream().filter(this::canBreak).toList();
        List<Player> players = playersNear();
        if (!blocks.isEmpty() && (players.isEmpty() || ThreadLocalRandom.current().nextInt(3) > 0)) {
            Block block = blocks.get(ThreadLocalRandom.current().nextInt(blocks.size()));
            return new Target("something you've built", Kind.BUILDING, () -> block.getLocation().add(0.5, 0.5, 0.5));
        }
        if (players.isEmpty()) return null;
        Player player = players.get(ThreadLocalRandom.current().nextInt(players.size()));
        return new Target(player.getName(), Kind.PLAYER, () -> player.isOnline() && gameManager.isPlaying(player) && player.getWorld().equals(world())
            && player.getLocation().distance(middle) < 2 * RANGE ? DragonPowers.ground(player.getLocation()) : null);
    }

    /** Nothing that has items in it, because people would lose them, or have them twice after the repair. */
    private boolean canBreak(Block block) {
        Material type = block.getType();
        if (block.isEmpty() || block.isLiquid() || type.getHardness() < 0 || Tag.BEDS.isTagged(type) || isOffLimits.test(block)) return false;
        if (block.getLocation().add(0.5, 0.5, 0.5).distance(middle) > RANGE) return false;
        return !(block.getState(false) instanceof TileState state) || state instanceof Sign;
    }

    private void mark(Location at) {
        for (int height = 0; height < 24; height += 2) {
            world().spawnParticle(Particle.DUST, at.clone().add(0, height, 0), 2, 0.15, 0.5, 0.15, 0, new Particle.DustOptions(Color.FUCHSIA, 2), true);
        }
        DragonPowers.circle(DragonPowers.ground(at), HIT_RADIUS, Color.FUCHSIA);
    }

    // ---------------------------------------------------------------- What it does there

    private void hit(Location at) {
        world().spawnParticle(Particle.EXPLOSION_EMITTER, at, 2, 1, 0.5, 1, 0, null, true);
        world().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 3, 0.7f);
        for (Player player : world().getNearbyPlayers(at, HIT_RADIUS)) {
            if (!gameManager.isPlaying(player)) continue;
            player.damage(8, dragon);
            Vector away = player.getLocation().toVector().subtract(at.toVector()).setY(0);
            player.setVelocity((away.lengthSquared() < 0.01 ? new Vector(1, 0, 0) : away.normalize()).multiply(0.9).setY(0.5));
        }
        switch (target.kind()) {
            case ZOMBIE -> hitZombie(at);
            case REVIVER -> breakReviver(at);
            case BUILDING -> {
                breakAround(at, block -> true);
                record.save();
            }
            case PLAYER -> {}
        }
    }

    private void hitZombie(Location at) {
        Zombie zombie = world().getNearbyEntitiesByType(Zombie.class, at, 2, TrapperRole::isPlayerZombie).stream().findFirst().orElse(null);
        if (zombie == null) return;
        int dives = zombie.getPersistentDataContainer().getOrDefault(DIVES, PersistentDataType.INTEGER, 0) + 1;
        zombie.getPersistentDataContainer().set(DIVES, PersistentDataType.INTEGER, dives);
        int left = DIVES_UNTIL_DEAD - dives;
        if (left > 0) {
            tell(Component.text(target.name() + " has survived, but it can only take " + (left == 1 ? "one more dive" : left + " more dives") + ". Revive them!", NamedTextColor.RED));
        } else {
            zombie.setHealth(0);
        }
    }

    private void breakReviver(Location at) {
        HomeBase base = gameManager.getHomeBase();
        if (base == null || !(base.dispenser().getState(false) instanceof Dispenser dispenser)) return;
        // Or they'd be back along with it after the run
        List<ItemStack> potions = new ArrayList<>();
        for (ItemStack item : dispenser.getInventory().getContents()) {
            if (item != null && !item.isEmpty()) potions.add(item.clone());
        }
        dispenser.getInventory().clear();
        for (Block block : base.reviverBlocks()) {
            if (!block.isEmpty() && !isOffLimits.test(block)) repairs.breakBlock(block);
        }
        record.save();
        potions.forEach(potion -> world().dropItem(at, potion).setInvulnerable(true));
        tell(Component.text("The reviver is destroyed! ", NamedTextColor.RED).append(Component.text("Nobody comes back automatically until you build a new one"
            + (potions.isEmpty() ? "." : ". Its potions are on the floor."), NamedTextColor.YELLOW)));
    }

    private void breakAround(Location at, Predicate<Block> filter) {
        int reach = (int) Math.ceil(BLAST_RADIUS);
        for (int x = -reach; x <= reach; x++) {
            for (int y = -reach; y <= reach; y++) {
                for (int z = -reach; z <= reach; z++) {
                    Block block = at.clone().add(x, y, z).getBlock();
                    if (x * x + y * y + z * z > BLAST_RADIUS * BLAST_RADIUS || !worlds.isPlaced(block) || !canBreak(block) || !filter.test(block)) continue;
                    world().spawnParticle(Particle.BLOCK, block.getLocation().add(0.5, 0.5, 0.5), 6, 0.3, 0.3, 0.3, 0, block.getBlockData());
                    repairs.breakBlock(block);
                }
            }
        }
    }

    private void shoot() {
        List<Player> players = playersNear();
        if (players.isEmpty()) return;
        Player player = players.get(ThreadLocalRandom.current().nextInt(players.size()));
        Location from = flight.location();
        Vector way = player.getLocation().toVector().subtract(from.toVector()).normalize();
        from.add(way.clone().multiply(7));
        world().spawn(from, DragonFireball.class, ball -> {
            ball.setShooter(dragon);
            ball.setPersistent(false);
            ball.setAcceleration(way.multiply(0.1));
        });
        world().playSound(from, Sound.ENTITY_ENDER_DRAGON_SHOOT, 4, 1);
    }

    private void tell(Component message) {
        Bukkit.getOnlinePlayers().stream().filter(gameManager::playerHasJoined).forEach(player -> player.sendMessage(message));
    }
}
