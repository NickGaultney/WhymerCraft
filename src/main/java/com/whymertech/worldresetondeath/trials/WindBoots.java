package com.whymertech.worldresetondeath.trials;

import com.whymertech.worldresetondeath.roles.AbilitiesResetEvent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import net.kyori.adventure.util.TriState;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.roles.Role;

/** Jumping in the air. Roles that can do that already get one more jump. */
public final class WindBoots implements Listener {

    private static final int TICKS_BETWEEN = 60;
    private static final double UP = 0.5;
    private static final double FASTEST = 0.6;

    private final GameManager gameManager;
    private final Relics relics;
    private final Map<UUID, Integer> readyAt = new HashMap<>();
    private final Map<UUID, Vector> lastMove = new HashMap<>();
    /** Whoever has used the jump of their role since they were on the ground. */
    private final Set<UUID> usedOwnJump = new HashSet<>();
    /** Whoever could fly if it weren't for {@link #onJump}. The game only tells us about the second jump if they can. */
    private final Set<UUID> allowed = new HashSet<>();

    private final Predicate<Player> isHovering;

    WindBoots(GameManager gameManager, Relics relics, Predicate<Player> isHovering) {
        this.isHovering = isHovering;
        this.gameManager = gameManager;
        this.relics = relics;
    }

    void start(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> Bukkit.getOnlinePlayers().forEach(this::everyTick), 1, 1);
    }

    private boolean canJumpAnyway(Player player) {
        Role role = gameManager.getRole(player);
        return role != null && role.canDoubleJump();
    }

    private boolean isReady(Player player) {
        return Bukkit.getCurrentTick() >= readyAt.getOrDefault(player.getUniqueId(), 0);
    }

    /** Whether this decides if someone can jump now, and not their role. */
    public boolean isInCharge(Player player) {
        return allowed.contains(player.getUniqueId());
    }

    @SuppressWarnings("deprecation") // What the client says is good enough for this
    private void everyTick(Player player) {
        UUID uuid = player.getUniqueId();
        if (isHovering.test(player)) {
            allowed.remove(uuid);
            return;
        }
        if (player.isOnGround()) usedOwnJump.remove(uuid);
        boolean survival = player.getGameMode() == GameMode.SURVIVAL;
        boolean allow = survival && !player.isGliding() && isReady(player) && (!canJumpAnyway(player) || usedOwnJump.contains(uuid)) && relics.isWearing(player, Relic.WIND_BOOTS);
        if (allow) {
            allowed.add(uuid);
            if (!player.getAllowFlight()) player.setAllowFlight(true);
            // Being able to fly normally means that falling doesn't hurt
            if (!canJumpAnyway(player) && player.hasFlyingFallDamage() != TriState.TRUE) player.setFlyingFallDamage(TriState.TRUE);
        } else if (allowed.remove(uuid) && survival) {
            stop(player);
        }
    }

    @EventHandler
    public void onAbilitiesReset(AbilitiesResetEvent event) {
        readyAt.remove(event.getPlayer().getUniqueId());
        usedOwnJump.remove(event.getPlayer().getUniqueId());
    }

    private void stop(Player player) {
        player.setFlyingFallDamage(TriState.NOT_SET);
        player.setAllowFlight(false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!allowed.contains(event.getPlayer().getUniqueId())) return;
        lastMove.put(event.getPlayer().getUniqueId(), event.getTo().toVector().subtract(event.getFrom().toVector()));
    }

    /** Before the roles get to see it. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJump(PlayerToggleFlightEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        if (player.getGameMode() != GameMode.SURVIVAL || !event.isFlying()) return;
        if (!allowed.remove(uuid)) {
            if (canJumpAnyway(player)) usedOwnJump.add(uuid);
            return;
        }
        event.setCancelled(true);
        stop(player);
        readyAt.put(uuid, Bukkit.getCurrentTick() + TICKS_BETWEEN);

        Vector move = lastMove.getOrDefault(uuid, new Vector()).setY(0);
        if (move.length() > FASTEST) move.normalize().multiply(FASTEST);
        player.setVelocity(move.setY(UP));
        player.setFallDistance(0);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 0.7f, 1.4f);
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 12, 0.3, 0.05, 0.3, 0.02);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (allowed.remove(uuid)) stop(event.getPlayer());
        readyAt.remove(uuid);
        lastMove.remove(uuid);
        usedOwnJump.remove(uuid);
    }
}
