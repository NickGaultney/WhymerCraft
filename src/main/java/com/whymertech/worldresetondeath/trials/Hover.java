package com.whymertech.worldresetondeath.trials;

import com.whymertech.worldresetondeath.roles.AbilitiesResetEvent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.roles.TheHatRole;

/** What The Hat learns in worlds where the Ring Race is won: stopping in the air. */
public final class Hover implements Listener {

    private static final NamespacedKey HOVERING = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "hovering");
    private static final int TICKS = 200;
    private static final int TICKS_TO_RECHARGE = 400;
    private static final float SLOW = 0.035f;
    private static final float USUAL_SPEED = 0.1f;

    private final GameManager gameManager;
    private final Relics relics;
    private final Trials trials;
    /** When each of them has to stop. */
    private final Map<UUID, Integer> until = new HashMap<>();
    /** Whoever hasn't landed since they hovered. */
    private final Set<UUID> spent = new HashSet<>();
    private final Map<UUID, Integer> readyAt = new HashMap<>();

    Hover(GameManager gameManager, Relics relics, Trials trials) {
        this.gameManager = gameManager;
        this.relics = relics;
        this.trials = trials;
    }

    void start(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::everyTick, 1, 1);
    }

    boolean isHovering(Player player) {
        return until.containsKey(player.getUniqueId());
    }

    private boolean canHover(Player player) {
        return gameManager.canUseAbilities(player) && gameManager.getRole(player) instanceof TheHatRole && !gameManager.isFighting(player)
            && !trials.isInSky(player) && relics.isWonFor(player, Relic.ELYTRA);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        Player player = event.getPlayer();
        if (!event.isSneaking()) return;
        if (isHovering(player)) {
            stop(player, true);
            return;
        }
        if (!player.isGliding() || !canHover(player)) return;
        int wait = readyAt.getOrDefault(player.getUniqueId(), 0) - Bukkit.getCurrentTick();
        if (spent.contains(player.getUniqueId()) || wait > 0) {
            player.sendActionBar(Component.text(wait > 0 ? "You can hover again in " + (wait + 19) / 20 + "s" : "Land first to hover again", NamedTextColor.RED));
            return;
        }
        until.put(player.getUniqueId(), Bukkit.getCurrentTick() + TICKS);
        player.getPersistentDataContainer().set(HOVERING, PersistentDataType.BOOLEAN, true);
        player.setGliding(false);
        player.setVelocity(new Vector());
        player.setAllowFlight(true);
        player.setFlySpeed(SLOW);
        player.setFlying(true);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.6f);
    }

    /** @param glide whether to go on with the elytra, if they still can */
    private void stop(Player player, boolean glide) {
        if (until.remove(player.getUniqueId()) == null) return;
        spent.add(player.getUniqueId());
        land(player);
        if (glide && player.getGameMode() == GameMode.SURVIVAL && !player.isDead() && !player.isOnGround()) player.setGliding(true);
    }

    private static void land(Player player) {
        player.getPersistentDataContainer().remove(HOVERING);
        player.setFlySpeed(USUAL_SPEED);
        if (player.getGameMode() != GameMode.SURVIVAL) return;
        player.setFlying(false);
        player.setAllowFlight(false);
        player.setFallDistance(0);
    }

    @SuppressWarnings("deprecation") // What the client says is good enough for this
    private void everyTick() {
        int tick = Bukkit.getCurrentTick();
        for (UUID uuid : List.copyOf(until.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null) until.remove(uuid);
            else if (!canHover(player)) stop(player, false);
            else if (player.isOnGround() || tick >= until.get(uuid)) stop(player, true);
            else {
                int left = until.get(uuid) - tick;
                if (left % 5 != 0) continue;
                player.sendActionBar(Component.text("Hovering for " + (left + 19) / 20 + "s. Sneak to glide again", NamedTextColor.AQUA));
                player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 3, 0.2, 0, 0.2, 0.01);
            }
        }
        spent.removeIf(uuid -> {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && !player.isOnGround()) return false;
            readyAt.put(uuid, tick + TICKS_TO_RECHARGE);
            return true;
        });
    }

    /** Pressing jump twice would make them fall. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onStopFlying(PlayerToggleFlightEvent event) {
        if (event.isFlying() || !isHovering(event.getPlayer())) return;
        event.setCancelled(true);
        stop(event.getPlayer(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (event.getFinalDamage() > 0 && event.getEntity() instanceof Player player && isHovering(player)) stop(player, true);
    }

    @EventHandler
    public void onAbilitiesReset(AbilitiesResetEvent event) {
        stop(event.getPlayer(), false);
        spent.remove(event.getPlayer().getUniqueId());
        readyAt.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stop(event.getPlayer(), false);
    }

    /** After a crash, the game still remembers that they could fly. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (event.getPlayer().getPersistentDataContainer().has(HOVERING)) land(event.getPlayer());
    }

    void stopAll() {
        for (UUID uuid : List.copyOf(until.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) stop(player, false);
        }
    }
}
