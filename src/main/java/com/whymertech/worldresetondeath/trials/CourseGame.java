package com.whymertech.worldresetondeath.trials;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Getting across a {@link Course} against the clock. One player at the end is enough, and falling only costs time. */
abstract class CourseGame extends TrialGame {

    /** How far below the last saved point someone is put back. */
    private static final double DEEPEST_FALL = 4;

    protected final SkyPlace sky;
    private final int secondsToFinish;
    /** The last platform that each of them has been on. */
    private final Map<UUID, Integer> saved = new HashMap<>();
    private int secondsLeft;

    protected CourseGame(Plugin plugin, GameManager gameManager, Trial trial, SkyPlace place, Outcome outcome, int secondsToFinish) {
        super(plugin, gameManager, trial, place, outcome);
        this.sky = place;
        this.secondsToFinish = secondsToFinish;
    }

    /** Gives them what they need for it. */
    protected abstract void lend(Player player);

    protected void onPutBack(Player player) {}

    /** The one that it lends. */
    protected abstract Relic borrowed();

    @Override
    boolean allows(Relic relic) {
        return relic == borrowed();
    }

    @Override
    protected void onStart(List<Player> players) {
        saved.clear();
        secondsLeft = secondsToFinish;
        players.forEach(this::lend);
        showTime();
    }

    @Override
    protected void onSecond() {
        if (--secondsLeft <= 0) {
            tellFighters(Component.text("Time's up!", NamedTextColor.RED));
            lose();
            return;
        }
        if (secondsLeft == 60 || secondsLeft == 10) tellFighters(Component.text(secondsLeft + " seconds left!", NamedTextColor.RED));
        showTime();
    }

    protected void showTime() {
        updateBar(trial.title() + ": " + time(secondsLeft) + " left", (double) secondsLeft / secondsToFinish);
    }

    protected Course course() {
        return sky.course();
    }

    protected int savedPoint(Player player) {
        return saved.getOrDefault(player.getUniqueId(), 0);
    }

    @Override
    void onTick() {
        for (Player player : List.copyOf(world().getPlayers())) {
            if (player.getGameMode() == GameMode.SPECTATOR) continue;
            if (isFighting(player)) {
                follow(player);
                if (!isFighting()) return;
            } else if (gameManager.isPlaying(player) && sky.isInRoom(player.getLocation()) && player.getLocation().getY() < SkyPlace.HEIGHT - 3) {
                leave(player);
            }
        }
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
            putBack(player);
            return;
        }
        for (int next = platforms.size() - 1; next > point; next--) {
            if (!sky.isOn(platforms.get(next), location)) continue;
            if (next == platforms.size() - 1) finish(player);
            else save(player, next);
            return;
        }
    }

    protected void finish(Player player) {
        tellFighters(Component.text(player.getName() + " made it, with " + time(secondsLeft) + " left!", NamedTextColor.GREEN));
        win();
    }

    protected void save(Player player, int point) {
        saved.put(player.getUniqueId(), point);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1, 1.5f);
        player.sendActionBar(Component.text("Saved! You come back here when you fall", NamedTextColor.GREEN));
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
}
