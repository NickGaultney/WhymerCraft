package com.whymertech.worldresetondeath;

import org.bukkit.event.player.PlayerJoinEvent;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Counts what Minecraft's own statistics don't. It's saved with the player, like those are, so it lasts from one run to
 * the next.
 */
public class PlayerStats implements Listener {

    private static final String DEATHS = "deaths";
    private static final String DEATH_CAUSE = "death_cause/";
    private static final String REVIVED = "revived";
    private static final String OBJECTIVES = "objectives";
    private static final String MOST_NIGHTS = "most_nights";
    private static final String HARDEST_HIT = "hardest_hit";

    private final GameManager gameManager;

    public PlayerStats(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public void start(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
    }

    private static NamespacedKey key(String stat) {
        return new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "stats/" + stat);
    }

    private static int get(Player player, String stat) {
        return player.getPersistentDataContainer().getOrDefault(key(stat), PersistentDataType.INTEGER, 0);
    }

    private static void add(Player player, String stat) {
        player.getPersistentDataContainer().set(key(stat), PersistentDataType.INTEGER, get(player, stat) + 1);
    }

    // ---------------------------------------------------------------- Counting

    public static void countDeath(Player player, DamageSource source) {
        add(player, DEATHS);
        Entity killer = source.getCausingEntity();
        String cause = killer != null && !killer.equals(player) ? killer.getType().getKey().getKey() : source.getDamageType().getKey().getKey();
        add(player, DEATH_CAUSE + cause);
    }

    public static void countRevival(Player player) {
        add(player, REVIVED);
    }

    public static void countObjective(Player player) {
        add(player, OBJECTIVES);
    }

    /** Deaths weren't always counted. The ones that ended a run are all in the log though, so those are a start. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player.getPersistentDataContainer().has(key(DEATHS))) return;
        int known = (int) gameManager.getRunsOf(player).stream().filter(run -> run.isEndedBy(player)).count();
        player.getPersistentDataContainer().set(key(DEATHS), PersistentDataType.INTEGER, known);
    }

    private void everySecond() {
        if (!gameManager.isWorldReady()) return;
        int nights = gameManager.nightsPassed();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (gameManager.isPlaying(player) && nights > getMostNights(player)) {
                player.getPersistentDataContainer().set(key(MOST_NIGHTS), PersistentDataType.INTEGER, nights);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamageSource().getCausingEntity() instanceof Player player) || player.equals(event.getEntity()) || !(event.getEntity() instanceof LivingEntity)) return;
        if (event.getFinalDamage() > getHardestHit(player)) {
            player.getPersistentDataContainer().set(key(HARDEST_HIT), PersistentDataType.DOUBLE, event.getFinalDamage());
        }
    }

    // ---------------------------------------------------------------- Reading

    public static int getDeaths(Player player) {
        return get(player, DEATHS);
    }

    /** What killed this player how many times, such as "zombie" or "lava". */
    public static Map<String, Long> getDeathCauses(Player player) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        String prefix = key(DEATH_CAUSE).getKey();
        return data.getKeys().stream()
            .filter(key -> key.getNamespace().equals(Plugin.PLUGIN_NAMESPACE.toLowerCase(Locale.ROOT)) && key.getKey().startsWith(prefix))
            .collect(Collectors.toMap(key -> key.getKey().substring(prefix.length()).replace('_', ' '),
                key -> (long) data.getOrDefault(key, PersistentDataType.INTEGER, 0), Long::sum, LinkedHashMap::new));
    }

    public static int getTimesRevived(Player player) {
        return get(player, REVIVED);
    }

    public static int getObjectives(Player player) {
        return get(player, OBJECTIVES);
    }

    public static int getMostNights(Player player) {
        return get(player, MOST_NIGHTS);
    }

    public static double getHardestHit(Player player) {
        return player.getPersistentDataContainer().getOrDefault(key(HARDEST_HIT), PersistentDataType.DOUBLE, 0.0);
    }
}
