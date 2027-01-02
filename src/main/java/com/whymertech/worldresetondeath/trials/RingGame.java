package com.whymertech.worldresetondeath.trials;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.building.LentItems;

/** Down through a row of rings with an elytra. */
final class RingGame extends CourseGame {

    private static final int SECONDS = 180;
    private static final int ROCKETS = 3;
    private static final double TOO_LOW = 12;

    /** How many rings each of them has been through. */
    private final Map<UUID, Integer> rings = new HashMap<>();
    private final Map<UUID, Vector> lastPosition = new HashMap<>();

    RingGame(Plugin plugin, GameManager gameManager, Trial trial, SkyPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome, SECONDS);
    }

    @Override
    protected int slotsNeeded() {
        return 2;
    }

    @Override
    protected Relic borrowed() {
        return Relic.ELYTRA;
    }

    @Override
    boolean allowsGliding() {
        return true;
    }

    @Override
    protected void onStart(List<Player> players) {
        rings.clear();
        lastPosition.clear();
        super.onStart(players);
    }

    @Override
    protected void lend(Player player) {
        lendArmor(player, EquipmentSlot.CHEST, Relic.ELYTRA);
        refill(player);
        player.sendMessage(Component.text("You can borrow an elytra and " + ROCKETS + " rockets. Jump off, and press jump again to glide.", NamedTextColor.GOLD));
    }

    private void refill(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (LentItems.isLent(item) && item.getType() == Material.FIREWORK_ROCKET) item.setAmount(0);
        }
        lend(player, new ItemStack(Material.FIREWORK_ROCKET, ROCKETS));
    }

    private Location middle(Course.Ring ring) {
        return sky.at(ring.center()).getLocation().add(0.5, 0.5, 0.5);
    }

    @Override
    protected void follow(Player player) {
        Location location = player.getLocation();
        Vector now = location.toVector().add(new Vector(0, 0.5, 0));
        Vector before = lastPosition.put(player.getUniqueId(), now);
        int next = rings.getOrDefault(player.getUniqueId(), 0);
        Course.Ring ring = course().rings().get(next);
        Location middle = middle(ring);
        if (!sky.isInRoom(location) || location.getY() < middle.getY() - TOO_LOW) {
            putBack(player);
            return;
        }
        if (player.getTicksLived() % 5 == 0) player.spawnParticle(Particle.END_ROD, middle, 12, 1, 1, 1, 0.02);
        if (before == null || !ring.isCrossed(before.subtract(middle.toVector()), now.clone().subtract(middle.toVector()))) return;

        rings.put(player.getUniqueId(), ++next);
        player.playSound(location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1, 0.6f + next * 0.06f);
        if (next == course().rings().size()) finish(player);
        else if (next % Course.RINGS_PER_SAVE == 0) save(player, next / Course.RINGS_PER_SAVE);
        else player.sendActionBar(Component.text("Ring " + next + " of " + course().rings().size(), NamedTextColor.GREEN));
    }

    @Override
    protected void onPutBack(Player player) {
        player.setGliding(false);
        rings.put(player.getUniqueId(), savedPoint(player) * Course.RINGS_PER_SAVE);
        lastPosition.remove(player.getUniqueId());
        refill(player);
    }
}
