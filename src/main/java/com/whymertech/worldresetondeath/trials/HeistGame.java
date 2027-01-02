package com.whymertech.worldresetondeath.trials;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Carrying treasure out past golems that can't be hurt. What someone carries makes them slow. */
final class HeistGame extends TrialGame {

    private static final int NEEDED = 30;
    /** Some more, so that the last ones don't take all the time. */
    private static final int PIECES = 38;
    private static final int SECONDS = 180;
    private static final double SLOWER_PER_PIECE = 0.02;
    private static final double SLOWEST = 0.5;
    private static final double REACH = 32;
    private static final int MOST_GOLEMS = 5;
    private static final double SEES = 7;
    private static final double FORGETS = 11;
    private static final NamespacedKey SLOW = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "treasure");

    private final Map<UUID, Integer> carried = new HashMap<>();
    private int outside;
    private int secondsLeft;

    HeistGame(Plugin plugin, GameManager gameManager, Trial trial, TrialPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome);
    }

    @Override
    protected boolean closesDoor() {
        return false;
    }

    /** They're supposed to get out, but not to go anywhere else. */
    @Override
    protected boolean isStillIn(Player player) {
        return super.isStillIn(player) || player.getWorld().equals(world()) && player.getLocation().distance(place.exit()) <= REACH;
    }

    @Override
    protected void onStart(List<Player> players) {
        carried.clear();
        outside = 0;
        secondsLeft = SECONDS;
        putTreasure(PIECES);
        for (int i = 0; i < Math.min(MOST_GOLEMS, 1 + players.size()); i++) {
            Mob golem = spawn(EntityType.IRON_GOLEM, findSpawn());
            setBase(golem, Attribute.ATTACK_DAMAGE, 5);
            golem.setInvulnerable(true);
        }
        updateBar();
    }

    private void putTreasure(int count) {
        List<Location> spots = new ArrayList<>(place.spawnSpots());
        Collections.shuffle(spots);
        int left = count;
        for (Location spot : spots) {
            Block block = spot.getBlock();
            // Never next to each other, or the golems would get stuck
            if (left == 0) return;
            if (!block.isEmpty() || spot.distance(place.center().getLocation().add(0.5, 1, 0.5)) < 3) continue;
            if (isProp(block.getRelative(1, 0, 0)) || isProp(block.getRelative(-1, 0, 0)) || isProp(block.getRelative(0, 0, 1)) || isProp(block.getRelative(0, 0, -1))) continue;
            putProp(block, Material.GOLD_BLOCK);
            left--;
        }
    }

    @Override
    boolean onClick(Player player, Block block) {
        if (!isProp(block)) return false;
        removeProp(block);
        carry(player, carried.merge(player.getUniqueId(), 1, Integer::sum));
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GOLD, 1, 1.3f);
        return true;
    }

    private void carry(Player player, int pieces) {
        carried.put(player.getUniqueId(), pieces);
        AttributeInstance speed = player.getAttribute(Attribute.MOVEMENT_SPEED);
        speed.removeModifier(SLOW);
        if (pieces > 0) speed.addTransientModifier(new AttributeModifier(SLOW, -Math.min(SLOWEST, pieces * SLOWER_PER_PIECE), AttributeModifier.Operation.MULTIPLY_SCALAR_1));
    }

    @Override
    protected void onOut(Player player) {
        int dropped = carried.getOrDefault(player.getUniqueId(), 0);
        carry(player, 0);
        if (dropped > 0 && isFighting()) putTreasure(dropped);
        super.onOut(player);
    }

    @Override
    protected void onSecond() {
        for (Player player : onlineFighters()) {
            int pieces = carried.getOrDefault(player.getUniqueId(), 0);
            // A Miner who flies through the wall with x-ray always ends up back inside
            if (pieces == 0 || player.getGameMode() == GameMode.SPECTATOR || place.isInRoom(player.getLocation())) continue;
            outside += pieces;
            carry(player, 0);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1, 1.4f);
            tellFighters(Component.text(player.getName() + " got " + pieces + (pieces == 1 ? " piece" : " pieces") + " out. ", NamedTextColor.GOLD)
                .append(Component.text(Math.min(outside, NEEDED) + " of " + NEEDED, NamedTextColor.YELLOW)));
        }
        if (outside >= NEEDED) {
            win();
            return;
        }
        if (--secondsLeft <= 0) {
            tellFighters(Component.text("Time's up!", NamedTextColor.RED));
            lose();
            return;
        }
        if (secondsLeft == 60 || secondsLeft == 20) tellFighters(Component.text(secondsLeft + " seconds left!", NamedTextColor.RED));
        updateBar();
    }

    private void updateBar() {
        int inHands = carried.values().stream().mapToInt(Integer::intValue).sum();
        updateBar(trial.title() + ": " + outside + " of " + NEEDED + " out, " + inHands + " in your hands, " + time(secondsLeft) + " left", (double) secondsLeft / SECONDS);
    }

    /** They only go after someone they can see. */
    @Override
    protected LivingEntity pickTarget() {
        return null;
    }

    @Override
    protected void checkMonsters() {
        monsters.removeIf(monster -> !monster.isValid());
        for (Mob golem : monsters) {
            if (!place.isInRoom(golem.getLocation())) golem.teleport(findSpawn());
            Player target = golem.getTarget() instanceof Player player && isCatchable(player, golem, FORGETS) ? player
                : onlineFighters().stream().filter(player -> isCatchable(player, golem, SEES) && golem.hasLineOfSight(player)).findAny().orElse(null);
            if (golem.getTarget() != target) {
                golem.setTarget(target);
                if (target != null) target.playSound(golem.getLocation(), Sound.ENTITY_IRON_GOLEM_REPAIR, 1, 0.6f);
            }
            if (target == null && !golem.getPathfinder().hasPath()) {
                List<Location> spots = place.spawnSpots();
                golem.getPathfinder().moveTo(spots.get(ThreadLocalRandom.current().nextInt(spots.size())), 0.7);
            }
        }
    }

    private boolean isCatchable(Player player, Mob golem, double distance) {
        return isFighting(player) && gameManager.isPlaying(player) && place.isInRoom(player.getLocation()) && player.getLocation().distance(golem.getLocation()) <= distance;
    }
}
