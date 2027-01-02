package com.whymertech.worldresetondeath.roles;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.meta.SpawnEggMeta;
import org.bukkit.plugin.Plugin;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.MobTargets;
import com.whymertech.worldresetondeath.challenges.Arenas;

/** Mobs that a Trapper let out, and that fight on their side for a while. */
public class TrapperAllies implements Listener {

    private static final int FIGHTS_FOR = 60 * 20;
    private static final double SIGHT = 16;
    private static final double STAYS_WITHIN = 6;

    private record Ally(Mob mob, UUID trapper, int until) {}

    private final GameManager gameManager;
    /** By the Trapper they fight for, who can only have one at a time. */
    private final Map<UUID, Ally> allies = new HashMap<>();

    private UUID lastUser;
    private int lastUse = -1;

    public TrapperAllies(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public void start(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, this::update, 10, 10);
    }

    /** The mob appears right after this, without saying who let it out. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onUseEgg(PlayerInteractEvent event) {
        if (event.getItem() == null || !(event.getItem().getItemMeta() instanceof SpawnEggMeta) || !event.getAction().isRightClick()) return;
        lastUser = event.getPlayer().getUniqueId();
        lastUse = Bukkit.getCurrentTick();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLetOut(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.SPAWNER_EGG || lastUse != Bukkit.getCurrentTick()) return;
        if (!(event.getEntity() instanceof Mob mob) || !mob.getPersistentDataContainer().has(TrapperRole.TRAPPED) || !canFight(mob)) return;
        Player trapper = Bukkit.getPlayer(lastUser);
        if (trapper == null || !(gameManager.getRole(trapper) instanceof TrapperRole)) return;

        Ally current = allies.get(lastUser);
        if (current != null && isFighting(current)) {
            trapper.sendActionBar(Component.text("Only one mob can fight for you at a time", NamedTextColor.RED));
            return;
        }
        allies.put(lastUser, new Ally(mob, lastUser, Bukkit.getCurrentTick() + FIGHTS_FOR));
        trapper.sendActionBar(mob.name().color(NamedTextColor.GREEN).append(Component.text(" fights for you for 60 seconds")));
        SkillEvent.call(trapper, SkillEvent.Skill.LET_OUT);
    }

    @EventHandler
    public void onAbilitiesReset(AbilitiesResetEvent event) {
        Ally ally = allies.remove(event.getPlayer().getUniqueId());
        if (ally != null && ally.mob().isValid()) MobTargets.forget(ally.mob());
    }

    private static boolean canFight(Mob mob) {
        return mob instanceof Enemy || mob.getAttribute(Attribute.ATTACK_DAMAGE) != null;
    }

    private static boolean isFighting(Ally ally) {
        return ally.mob().isValid() && Bukkit.getCurrentTick() < ally.until();
    }

    private boolean isAlly(Entity entity) {
        return entity instanceof Mob && allies.values().stream().anyMatch(ally -> ally.mob().equals(entity) && isFighting(ally));
    }

    private void update() {
        for (Iterator<Ally> iterator = allies.values().iterator(); iterator.hasNext(); ) {
            Ally ally = iterator.next();
            Player trapper = Bukkit.getPlayer(ally.trapper());
            if (isFighting(ally) && trapper != null && gameManager.getRole(trapper) instanceof TrapperRole) {
                command(ally.mob(), trapper);
                continue;
            }
            iterator.remove();
            if (!ally.mob().isValid()) continue;
            MobTargets.forget(ally.mob());
            if (trapper != null) trapper.sendMessage(ally.mob().name().color(NamedTextColor.RED).append(Component.text(" no longer fights for you")));
        }
    }

    private void command(Mob mob, Player trapper) {
        LivingEntity target = mob.getTarget();
        if (target != null && target.isValid() && canAttack(target)) return;

        LivingEntity enemy = mob.getNearbyEntities(SIGHT, SIGHT, SIGHT).stream()
            .filter(this::canAttack).map(LivingEntity.class::cast).filter(mob::hasLineOfSight)
            .min(Comparator.comparingDouble(other -> other.getLocation().distanceSquared(mob.getLocation()))).orElse(null);
        if (enemy != null) {
            MobTargets.attack(mob, enemy);
        } else if (mob.getWorld().equals(trapper.getWorld()) && mob.getLocation().distance(trapper.getLocation()) > STAYS_WITHIN) {
            mob.getPathfinder().moveTo(trapper);
        }
    }

    private boolean canAttack(Entity entity) {
        return entity instanceof Enemy && entity instanceof Mob && !isAlly(entity) && !Arenas.isArenaMob(entity) && !TrapperRole.isPlayerZombie(entity);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (event.getTarget() != null && isAlly(event.getEntity()) && !canAttack(event.getTarget())) event.setCancelled(true);
    }

    /** Arrows and explosions can still hit someone they weren't meant for. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Object attacker = event.getDamager() instanceof Projectile projectile ? projectile.getShooter() : event.getDamager();
        boolean isFriend = event.getEntity() instanceof Player || TrapperRole.isPlayerZombie(event.getEntity());
        if (isFriend && attacker instanceof Entity entity && isAlly(entity)) event.setCancelled(true);
    }
}
