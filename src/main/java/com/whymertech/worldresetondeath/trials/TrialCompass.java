package com.whymertech.worldresetondeath.trials;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Shows everyone in the run the way to the trial. */
final class TrialCompass implements Listener {

    private static final NamespacedKey KEY = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "trial_compass");
    private static final int UPDATE_TICKS = 5;

    private final GameManager gameManager;
    private final Set<UUID> given = new HashSet<>();
    private Trial trial;
    private Block target;

    TrialCompass(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    void start(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::update, UPDATE_TICKS, UPDATE_TICKS);
    }

    /** @param target null if there's nothing to point to */
    void pointTo(Trial trial, Block target) {
        this.trial = trial;
        this.target = target;
        given.clear();
    }

    private String id() {
        return target == null ? null : trial.name() + target.getX() + "," + target.getZ();
    }

    /** What it's for, or null if it isn't one of these. */
    private static String idOf(ItemStack item) {
        return item == null || item.isEmpty() ? null : item.getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
    }

    private void update() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            boolean mayHave = target != null && gameManager.isWorldReady() && gameManager.isPlaying(player);
            boolean has = removeOld(player);
            if (!mayHave) continue;
            if (!has && !given.contains(player.getUniqueId()) && player.getInventory().firstEmpty() >= 0) give(player);
            given.add(player.getUniqueId());
            boolean holding = id().equals(idOf(player.getInventory().getItemInMainHand())) || id().equals(idOf(player.getInventory().getItemInOffHand()));
            if (holding && !gameManager.isFighting(player)) showDistance(player);
        }
    }

    /** Returns whether they have the right one. */
    private boolean removeOld(Player player) {
        boolean has = false;
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            String id = idOf(player.getInventory().getItem(slot));
            if (id == null) continue;
            if (!has && id.equals(id())) has = true;
            else player.getInventory().setItem(slot, null);
        }
        return has || id() != null && id().equals(idOf(player.getItemOnCursor()));
    }

    /** Gives them one if they don't have it. Returns false if there's nothing to point to or no room. */
    boolean give(Player player) {
        if (target == null || !gameManager.isPlaying(player) || removeOld(player)) return false;
        ItemStack compass = new ItemStack(Material.COMPASS);
        compass.editMeta(CompassMeta.class, meta -> {
            meta.setLodestone(target.getLocation());
            meta.setLodestoneTracked(false);
            meta.displayName(Component.text("Trial: " + trial.title(), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
            meta.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, id());
        });
        return player.getInventory().addItem(compass).isEmpty();
    }

    private void showDistance(Player player) {
        Location from = player.getLocation();
        boolean here = from.getWorld().equals(target.getWorld());
        String distance = here ? Math.round(Math.hypot(target.getX() + 0.5 - from.getX(), target.getZ() + 0.5 - from.getZ())) + " blocks" : "in the overworld";
        player.sendActionBar(Component.text(trial.title() + ": " + distance, NamedTextColor.GOLD));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (idOf(event.getItemDrop().getItemStack()) == null) return;
        event.getItemDrop().remove();
        event.getPlayer().sendActionBar(Component.text("You can get another compass with /trials", NamedTextColor.GRAY));
    }
}
