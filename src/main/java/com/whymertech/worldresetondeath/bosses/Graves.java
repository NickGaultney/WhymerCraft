package com.whymertech.worldresetondeath.bosses;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.challenges.Arenas;

/** Where the Gravedigger's skeletons come from. They keep coming until someone breaks the grave. */
final class Graves {

    private static final class Grave {
        private WitherSkeleton skeleton;
        private int secondsEmpty;
    }

    private final Supplier<Location> spots;
    private final Location middle;
    private final double skeletonHealth;
    private final int secondsBetweenSkeletons;
    private final double distanceBetween;
    /** By the lower of its two blocks. */
    private final Map<Block, Grave> graves = new HashMap<>();

    /**
     * @param spots where there could be one, in no order
     * @param middle what the skeletons come out toward, so that they're never in a wall
     */
    Graves(Supplier<Location> spots, Location middle, double skeletonHealth, int secondsBetweenSkeletons, double distanceBetween) {
        this.spots = spots;
        this.middle = middle;
        this.skeletonHealth = skeletonHealth;
        this.secondsBetweenSkeletons = secondsBetweenSkeletons;
        this.distanceBetween = distanceBetween;
    }

    int count() {
        return graves.size();
    }

    /** Digs another one, away from the ones that are there. */
    void add() {
        for (int tries = 0; tries < 30; tries++) {
            Block spot = spots.get().getBlock();
            if (!spot.isEmpty() || !spot.getRelative(0, 1, 0).isEmpty() || graves.keySet().stream().anyMatch(other -> other.getLocation().distance(spot.getLocation()) < distanceBetween)) continue;
            spot.setType(Material.BONE_BLOCK, false);
            spot.getRelative(0, 1, 0).setType(Material.SKELETON_SKULL, false);
            Grave grave = new Grave();
            grave.secondsEmpty = secondsBetweenSkeletons - 2; // The first one comes soon
            graves.put(spot, grave);
            spot.getWorld().playSound(spot.getLocation(), Sound.BLOCK_BONE_BLOCK_PLACE, 2, 0.5f);
            spot.getWorld().spawnParticle(Particle.SOUL, spot.getLocation().add(0.5, 1, 0.5), 20, 0.4, 0.5, 0.4, 0.02);
            return;
        }
    }

    void everySecond(List<Player> players) {
        graves.forEach((spot, grave) -> {
            if (grave.skeleton != null && grave.skeleton.isValid()) {
                if (grave.skeleton.getTarget() == null && !players.isEmpty()) grave.skeleton.setTarget(players.get(ThreadLocalRandom.current().nextInt(players.size())));
                return;
            }
            spot.getWorld().spawnParticle(Particle.SOUL, spot.getLocation().add(0.5, 1.2, 0.5), 3, 0.3, 0.3, 0.3, 0.02);
            if (players.isEmpty() || ++grave.secondsEmpty < secondsBetweenSkeletons) return;
            grave.secondsEmpty = 0;
            grave.skeleton = raise(spot, players);
        });
    }

    private WitherSkeleton raise(Block spot, List<Player> players) {
        Location from = spot.getLocation().add(0.5, 0, 0.5);
        from.add(middle.toVector().subtract(from.toVector()).setY(0).normalize().multiply(1.3));
        WitherSkeleton skeleton = spot.getWorld().spawn(from, WitherSkeleton.class, false, mob -> {
            mob.getPersistentDataContainer().set(Arenas.ARENA_MOB, PersistentDataType.BOOLEAN, true);
            mob.getPersistentDataContainer().set(Bosses.BOSS, PersistentDataType.BOOLEAN, true);
            mob.setPersistent(false);
            mob.setRemoveWhenFarAway(false);
            mob.setCanPickupItems(false);
            mob.getAttribute(Attribute.MAX_HEALTH).setBaseValue(skeletonHealth);
            mob.setHealth(skeletonHealth);
            mob.getAttribute(Attribute.FOLLOW_RANGE).setBaseValue(60);
            mob.getEquipment().setItemInMainHand(new ItemStack(Material.STONE_SWORD));
            mob.getEquipment().setDropChance(EquipmentSlot.HAND, 0);
        });
        skeleton.setTarget(players.get(ThreadLocalRandom.current().nextInt(players.size())));
        spot.getWorld().playSound(from, Sound.ENTITY_WITHER_SKELETON_AMBIENT, 2, 0.6f);
        return skeleton;
    }

    /** Returns whether there was one. */
    boolean breakAt(Block block) {
        Block spot = graves.containsKey(block) ? block : block.getRelative(0, -1, 0);
        if (graves.remove(spot) == null) return false;
        clear(spot);
        spot.getWorld().playSound(spot.getLocation(), Sound.BLOCK_BONE_BLOCK_BREAK, 2, 0.6f);
        spot.getWorld().spawnParticle(Particle.BLOCK, spot.getLocation().add(0.5, 0.8, 0.5), 40, 0.4, 0.6, 0.4, 0, Material.BONE_BLOCK.createBlockData());
        return true;
    }

    private static void clear(Block spot) {
        spot.getRelative(0, 1, 0).setType(Material.AIR, false);
        spot.setType(Material.AIR, false);
    }

    void removeAll() {
        new ArrayList<>(graves.values()).stream().filter(grave -> grave.skeleton != null).forEach(grave -> grave.skeleton.remove());
        graves.keySet().forEach(Graves::clear);
        graves.clear();
    }
}
