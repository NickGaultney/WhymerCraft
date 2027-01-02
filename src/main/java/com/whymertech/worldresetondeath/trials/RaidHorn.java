package com.whymertech.worldresetondeath.trials;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Raider;
import org.bukkit.event.entity.CreatureSpawnEvent;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.SiteFinder;

/** A raid anywhere. The game itself only has them in villages, so these are its illagers without the rest. */
final class RaidHorn {

    private static final List<List<EntityType>> WAVES = List.of(
        List.of(EntityType.PILLAGER, EntityType.PILLAGER, EntityType.PILLAGER, EntityType.VINDICATOR),
        List.of(EntityType.VINDICATOR, EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.PILLAGER, EntityType.WITCH),
        List.of(EntityType.EVOKER, EntityType.VINDICATOR, EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.PILLAGER));
    private static final int NEAREST = 12;
    private static final int FARTHEST = 20;
    private static final double REACH = 64;
    private static final int SECONDS_TO_BREATHE = 6;
    private static final int TRIES = 60;

    private final GameManager gameManager;
    private final TrialRecord record;
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
    private final Set<Mob> raiders = new HashSet<>();
    /** Ones that were left behind somewhere that isn't loaded anymore. They come back near the players. */
    private final List<EntityType> missing = new ArrayList<>();
    private Location middle;
    private int wave;
    private int countdown;
    private int sent;

    RaidHorn(GameManager gameManager, TrialRecord record) {
        this.gameManager = gameManager;
        this.record = record;
    }

    void blow(Player player) {
        if (record.isHornUsed()) {
            player.sendActionBar(Component.text("Your team has already used it in this run", NamedTextColor.RED));
            return;
        }
        if (gameManager.isFighting(player)) {
            player.sendActionBar(Component.text("Not during a fight", NamedTextColor.RED));
            return;
        }
        if (findSpot(player.getLocation()) == null) {
            player.sendActionBar(Component.text("There's no room for a raid here. Try somewhere more open", NamedTextColor.RED));
            return;
        }
        record.setHornUsed(true);
        record.setRaidGoingOn(true);
        middle = player.getLocation();
        wave = 0;
        countdown = SECONDS_TO_BREATHE;
        raiders.clear();
        middle.getWorld().playSound(middle, Sound.EVENT_RAID_HORN, 3, 1);
        Bukkit.broadcast(Component.text(player.getName() + " blew the Raid Horn! ", NamedTextColor.RED).append(Component.text("The evoker in the last of " + WAVES.size() + " waves has a totem.", NamedTextColor.GOLD)));
    }

    /** Called when the server is about to stop. The raid can't go on after that, so the horn works again. */
    void shutDown() {
        if (middle == null) return;
        stop();
        giveBack();
    }

    /** The same for when the server didn't have the time to do that. */
    void recover() {
        if (record.isRaidGoingOn()) giveBack();
    }

    private void giveBack() {
        record.setHornUsed(false);
        record.setRaidGoingOn(false);
    }

    void stop() {
        if (middle == null) return;
        middle = null;
        raiders.forEach(Mob::remove);
        raiders.clear();
        missing.clear();
        Bukkit.getOnlinePlayers().forEach(player -> player.hideBossBar(bar));
    }

    void everySecond() {
        if (middle == null) return;
        for (Mob raider : List.copyOf(raiders)) {
            if (raider.isValid()) continue;
            raiders.remove(raider);
            if (raider.getHealth() > 0) missing.add(raider.getType());
        }
        Player near = nearest(middle);
        if (near == null) { // It waits for them
            Bukkit.getOnlinePlayers().forEach(player -> player.hideBossBar(bar));
            return;
        }
        for (EntityType type : missing) spawn(type, near);
        missing.clear();
        if (raiders.isEmpty()) {
            if (wave == WAVES.size()) {
                Bukkit.broadcast(Component.text("The raid is over.", NamedTextColor.GREEN));
                record.setRaidGoingOn(false);
                stop();
                return;
            }
            if (--countdown <= 0) sendNext(near);
        }
        String now = raiders.isEmpty() ? "the next wave comes in " + countdown + "s" : raiders.size() + " left in wave " + wave + " of " + WAVES.size();
        bar.name(Component.text("Raid: " + now, NamedTextColor.RED));
        bar.progress(raiders.isEmpty() ? 1 : Math.clamp((float) raiders.size() / sent, 0, 1));
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isNear(player)) player.showBossBar(bar);
            else player.hideBossBar(bar);
        }
        for (Mob raider : raiders) {
            if (raider.getTarget() == null) raider.setTarget(nearest(raider.getLocation()));
        }
    }

    private boolean isNear(Player player) {
        return gameManager.isPlaying(player) && !gameManager.isFighting(player) && player.getWorld().equals(middle.getWorld()) && player.getLocation().distance(middle) <= REACH;
    }

    private Player nearest(Location location) {
        return location.getWorld().getPlayers().stream().filter(this::isNear)
            .min((a, b) -> Double.compare(a.getLocation().distanceSquared(location), b.getLocation().distanceSquared(location))).orElse(null);
    }

    private void sendNext(Player player) {
        middle = player.getLocation(); // They may have moved on
        countdown = SECONDS_TO_BREATHE;
        for (EntityType type : WAVES.get(wave++)) spawn(type, player);
        sent = raiders.size();
        middle.getWorld().playSound(middle, Sound.EVENT_RAID_HORN, 2, 1.1f);
    }

    private void spawn(EntityType type, Player player) {
        Location spot = findSpot(player.getLocation());
        if (spot == null) spot = player.getLocation();
        Mob raider = (Mob) spot.getWorld().spawnEntity(spot, type, CreatureSpawnEvent.SpawnReason.RAID);
        if (raider instanceof Raider raid) raid.setCanJoinRaid(false);
        raider.setRemoveWhenFarAway(false);
        raider.setPersistent(false); // None of them are left after a restart
        raider.setTarget(player);
        raiders.add(raider);
    }

    /** On the ground around it, or null. */
    private static Location findSpot(Location middle) {
        World world = middle.getWorld();
        for (int i = 0; i < TRIES; i++) {
            double angle = ThreadLocalRandom.current().nextDouble(2 * Math.PI);
            double distance = ThreadLocalRandom.current().nextDouble(NEAREST, FARTHEST);
            int x = (int) Math.floor(middle.getX() + Math.cos(angle) * distance);
            int z = (int) Math.floor(middle.getZ() + Math.sin(angle) * distance);
            if (!world.isChunkLoaded(x >> 4, z >> 4) || world.hasCeiling()) continue;
            Block ground = SiteFinder.ground(world, x, z);
            if (ground == null || Math.abs(ground.getY() - middle.getY()) > 8) continue;
            if (ground.getRelative(0, 1, 0).isPassable() && ground.getRelative(0, 2, 0).isPassable()) return ground.getLocation().add(0.5, 1, 0.5);
        }
        return null;
    }
}
