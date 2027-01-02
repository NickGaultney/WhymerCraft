package com.whymertech.worldresetondeath.trials;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** From platform to platform with pearls. They don't last long once someone is on them. */
final class PearlGame extends CourseGame {

    private static final int SECONDS = 120;
    private static final int CRACKS = 4;
    /** Long enough to miss once. The first throw is possible after about 3 seconds, and the next one after 7. */
    private static final int GONE = 8;
    private static final int BACK = 12;
    private static final int PHANTOMS = 2;

    /** How many seconds ago someone got on each platform. */
    private final Map<Integer, Integer> steppedOn = new HashMap<>();

    PearlGame(Plugin plugin, GameManager gameManager, Trial trial, SkyPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome, SECONDS);
    }

    @Override
    protected int slotsNeeded() {
        return 1;
    }

    @Override
    protected Relic borrowed() {
        return Relic.ENDLESS_PEARL;
    }

    @Override
    boolean allowsThrowing(Projectile projectile) {
        return projectile instanceof EnderPearl;
    }

    @Override
    protected EntityType guard() {
        return EntityType.PHANTOM;
    }

    /** The same ones all the way, but the dead ones are replaced. */
    @Override
    protected int guardsPerStage() {
        return PHANTOMS + tookPart.size() / 2 - countGuards();
    }

    @Override
    protected void onGuard(Mob guard) {
        ((Phantom) guard).setAnchorLocation(guard.getLocation());
    }

    @Override
    protected boolean roams() {
        return true;
    }

    private boolean crumbles(int point) {
        return !course().fights().contains(point);
    }

    @Override
    protected void lend(Player player) {
        lend(player, Relic.ENDLESS_PEARL);
        player.sendMessage(Component.text("You can borrow the Endless Pearl. It works every 4 seconds here. Hurry, the platforms crumble!", NamedTextColor.GOLD));
    }

    /** One that missed would take them all the way down. */
    @Override
    void onTick() {
        super.onTick();
        for (Player player : onlineFighters()) {
            for (EnderPearl pearl : player.getEnderPearls()) {
                if (pearl.getLocation().getY() < SkyPlace.HEIGHT - 5) pearl.remove();
            }
        }
    }

    /** A long throw could skip most of them. */
    @Override
    protected void follow(Player player) {
        List<Course.Platform> stones = course().platforms();
        for (int stone = savedPoint(player) + 2; stone < stones.size(); stone++) {
            if (!isThere(stones.get(stone).stage()) || !sky.isOn(stones.get(stone), player.getLocation())) continue;
            putBack(player);
            player.sendActionBar(Component.text("One stone at a time!", NamedTextColor.RED));
            return;
        }
        super.follow(player);
    }

    @Override
    protected void save(Player player, int point) {
        super.save(player, point);
        if (crumbles(point)) steppedOn.putIfAbsent(point, 0);
    }

    @Override
    protected void putBack(Player player) {
        int point = savedPoint(player);
        if (steppedOn.containsKey(point)) {
            restoreStone(point);
            steppedOn.put(point, 0);
        }
        super.putBack(player);
    }

    @Override
    protected void clearFight() {
        super.clearFight();
        steppedOn.keySet().forEach(this::restoreStone);
        steppedOn.clear();
    }

    private void restoreStone(int point) {
        course().blocksOf(course().platforms().get(point)).keySet().forEach(this::restore);
    }

    private void change(int point, Material material) {
        course().blocksOf(course().platforms().get(point)).keySet().forEach(offset -> sky.at(offset).setType(material, false));
    }

    @Override
    protected void onSecond() {
        for (int point : List.copyOf(steppedOn.keySet())) {
            int seconds = steppedOn.merge(point, 1, Integer::sum);
            if (seconds == CRACKS) {
                change(point, Material.RED_CONCRETE);
                world().playSound(sky.on(course().platforms().get(point)), Sound.BLOCK_DECORATED_POT_SHATTER, 1.5f, 0.7f);
            } else if (seconds == GONE) {
                change(point, Material.AIR);
            } else if (seconds >= BACK) {
                restoreStone(point);
                steppedOn.remove(point);
            }
        }
        super.onSecond();
    }
}
