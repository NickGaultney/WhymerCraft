package com.whymertech.worldresetondeath.bosses;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wither;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.challenges.Protection;

/** The Wither takes everyone to its arena and splits into three. */
final class WitherFight {

    private enum Part { COUNTDOWN, FIGHT, WON, OVER }

    /** All three together. */
    private static final double HEALTH = 300;
    private static final int COUNTDOWN_SECONDS = 10;
    private static final int SECONDS_TO_LEAVE = 25;
    private static final int SECONDS_BETWEEN_THEFTS = 12;
    private static final int SECONDS_BETWEEN_GRAVES = 25;
    private static final int MOST_GRAVES = 6;
    private static final int SECONDS_PER_PERCENT = 5;
    /** In the ordinary fight it lasts 40 seconds, which is fine for one Wither but not for three. */
    private static final int WITHERING_TICKS = 6 * 20;
    private static final double SKELETON_HEALTH = 20;
    private static final int SECONDS_BETWEEN_SKELETONS = 10;
    /** What the others heal when a ghost wins because there was nobody to help. */
    private static final double HEALS_PER_EXTRA_DUEL = 0.05;
    private static final double ENTRANCE = 20;

    private final Plugin plugin;
    private final GameManager gameManager;
    private final Protection protection;
    private final BossRecord record;
    private final Location origin;
    private final BossPortal portal;
    private final List<WitherHead> heads = new ArrayList<>();
    private final List<Head> dead = new ArrayList<>();
    private final ExplosionLimit explosions = new ExplosionLimit();
    private final Map<UUID, Location> cameFrom = new HashMap<>();
    private final Map<Player, Location> lastSeen = new HashMap<>();
    private final List<Possession> possessions = new ArrayList<>();
    /** Heads that died and still need someone to possess. */
    private final List<Head> ghosts = new ArrayList<>();
    private final Set<UUID> werePossessed = new HashSet<>();
    private final Map<Player, Vector> movement = new HashMap<>();
    private Part part = Part.COUNTDOWN;
    private WitherArena arena;
    private Graves graves;
    private boolean isBuilt;
    private int seconds;
    private int secondsLeft = COUNTDOWN_SECONDS;

    /** @param origin where the skulls were */
    WitherFight(Plugin plugin, GameManager gameManager, Protection protection, BossRecord record, Location origin) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.protection = protection;
        this.record = record;
        this.origin = origin;
        this.portal = new BossPortal(gameManager, origin, Component.text("To the Wither"), this::enter);
    }

    static WitherFight start(Plugin plugin, GameManager gameManager, Protection protection, BossRecord record, Location origin) {
        WitherFight fight = new WitherFight(plugin, gameManager, protection, record, origin);
        record.yaml().set("wither", null);
        record.set("wither.origin", origin); // The skulls are gone already, so a restart can't just forget about it
        World nether = Bukkit.getWorld(GameManager.NETHER_WORLD_NAME);
        WitherArena.find(nether, gameManager.getWorlds()).thenAccept(center -> {
            if (fight.part != Part.COUNTDOWN) return;
            if (center == null) { // The roof of the Nether would have to be completely built over
                plugin.getLogger().warning("There's no room for the Wither's arena, so this is an ordinary one");
                fight.part = Part.OVER;
                record.set("wither", null);
                origin.getWorld().spawn(origin, Wither.class);
                return;
            }
            fight.setArena(center);
            record.yaml().set("wither.center", List.of(center.getX(), center.getY(), center.getZ()));
            record.save(); // Before it's built, so that it's always taken down again
        });
        Bukkit.broadcast(Component.text("The Wither is coming for all of you. In " + COUNTDOWN_SECONDS + " seconds it pulls everyone into its arena!", NamedTextColor.DARK_RED));
        return fight;
    }

    /** Takes down what an earlier run or a crash has left. */
    static void cleanUp(Plugin plugin, GameManager gameManager, Protection protection, BossRecord record) {
        if (record.yaml().contains("wither.center")) resume(plugin, gameManager, protection, record).stop(true);
    }

    /** Continues one that the server stopped in the middle of, or returns null if there wasn't any. The heads are healthy again. */
    static WitherFight resume(Plugin plugin, GameManager gameManager, Protection protection, BossRecord record) {
        List<Integer> center = record.yaml().getIntegerList("wither.center");
        Location origin = record.yaml().getLocation("wither.origin");
        if (origin == null) return null;
        if (center.size() != 3) return start(plugin, gameManager, protection, record, origin);
        WitherFight fight = new WitherFight(plugin, gameManager, protection, record, origin);
        fight.setArena(Bukkit.getWorld(GameManager.NETHER_WORLD_NAME).getBlockAt(center.get(0), center.get(1), center.get(2)));
        fight.arena.buildAll(); // Right away, because someone could log back in there
        fight.isBuilt = true;
        List<Head> gone = record.yaml().getStringList("wither.dead").stream().map(Head::valueOf).toList();
        if (gone.size() == Head.values().length) {
            fight.part = Part.WON;
            fight.secondsLeft = SECONDS_TO_LEAVE;
        } else if (record.yaml().contains("wither.players")) {
            fight.begin(gone);
        } // Or nobody has been pulled in yet, so the countdown starts over
        return fight;
    }

    private void setArena(Block center) {
        arena = new WitherArena(center, origin, this::playersInside);
        arena.keepLoaded(plugin, true);
        protection.add(arena);
        graves = new Graves(() -> arena.spotAt(ThreadLocalRandom.current().nextDouble(2 * Math.PI), ThreadLocalRandom.current().nextDouble(6, WitherArena.RADIUS - 3)), arena.middle(),
            SKELETON_HEALTH * gameManager.activeMobMultiplier(), SECONDS_BETWEEN_SKELETONS, 7);
    }

    boolean isOver() {
        return part == Part.OVER;
    }

    boolean contains(Location location) {
        return arena != null && arena.contains(location);
    }

    WitherArena arena() {
        return arena;
    }

    List<WitherHead> heads() {
        return heads;
    }

    // ---------------------------------------------------------------- Going in

    private boolean canEnter(Player player) {
        return gameManager.isPlaying(player) && !gameManager.isFighting(player) && !gameManager.isTraining(player);
    }

    private void enter(Player player) {
        if (!isBuilt || part == Part.COUNTDOWN) return;
        player.teleport(findEntrance());
    }

    private Location findEntrance() {
        return arena.spotAt(Math.random() * 2 * Math.PI, ENTRANCE);
    }

    private void pullEveryone() {
        List<Player> players = Bukkit.getOnlinePlayers().stream().filter(this::canEnter).map(Player.class::cast).toList();
        for (int i = 0; i < players.size(); i++) {
            Player player = players.get(i);
            cameFrom.put(player.getUniqueId(), player.getLocation());
            player.leaveVehicle();
            if (player.isSleeping()) player.wakeup(false);
            player.setFallDistance(0);
            player.teleport(arena.spotAt(2 * Math.PI * i / players.size(), ENTRANCE));
            player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.7f, 1);
        }
        record.yaml().set("wither.players", Math.max(1, players.size()));
        record.save();
    }

    /** Everyone who is fighting in there, which doesn't include who is possessed. */
    private List<Player> playersInside() {
        if (arena == null) return List.of();
        return arena.center().getWorld().getPlayers().stream().filter(gameManager::isPlaying)
            .filter(player -> arena.isInHall(player.getLocation()) && possessionOf(player) == null).toList();
    }

    private void tell(Component message) {
        playersInside().forEach(player -> player.sendMessage(message));
    }

    // ---------------------------------------------------------------- All the time

    void tick(int tick) {
        if (part != Part.OVER && tick % 2 == 0) portal.update();
        if (part == Part.COUNTDOWN && arena != null && !isBuilt) isBuilt = arena.buildSome();
        if (part != Part.FIGHT) return;
        Map<Player, Vector> targets = new HashMap<>();
        List<Player> players = playersInside();
        movement.keySet().retainAll(players);
        lastSeen.keySet().retainAll(players);
        for (Player player : players) {
            Location now = player.getLocation();
            Location before = lastSeen.put(player, now);
            if (before == null || before.distanceSquared(now) > 4) before = now; // A pearl isn't a direction
            Vector moved = now.toVector().subtract(before.toVector());
            // Averaged, or a single step to the side would throw it off completely
            targets.put(player, movement.merge(player, moved, (old, latest) -> old.multiply(0.8).add(latest.clone().multiply(0.2))));
        }
        for (WitherHead head : List.copyOf(heads)) {
            head.tick(targets);
            if (!arena.isInHall(head.wither().getLocation())) head.wither().teleport(arena.middle().add(0, 4, 0));
        }
        for (Possession possession : possessions) possession.tick(players);
        possessions.removeIf(Possession::isOver);
    }

    void everySecond() {
        seconds++;
        switch (part) {
            case COUNTDOWN -> {
                if (secondsLeft > 0) count();
                if (secondsLeft > 0) secondsLeft--;
                else if (isBuilt) {
                    pullEveryone();
                    begin(List.of());
                }
            }
            case FIGHT -> fight(playersInside());
            case WON -> {
                if (--secondsLeft <= 0) stop(true);
            }
            case OVER -> {}
        }
    }

    private void count() {
        Title title = Title.title(Component.text(secondsLeft, NamedTextColor.DARK_RED), Component.text("The Wither is coming for you", NamedTextColor.GRAY), 0, 25, 5);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!canEnter(player)) continue;
            player.showTitle(title);
            player.playSound(player.getLocation(), Sound.BLOCK_BELL_RESONATE, 0.6f, 0.5f + 0.1f * (COUNTDOWN_SECONDS - secondsLeft));
        }
        origin.getWorld().spawnParticle(Particle.LARGE_SMOKE, origin.clone().add(0, 1, 0), 40, 0.6, 1, 0.6, 0.05);
    }

    /** @param gone the ones that were beaten before the server was restarted */
    private void begin(List<Head> gone) {
        part = Part.FIGHT;
        seconds = 0;
        double health = HEALTH / Head.values().length * gameManager.activeMobMultiplier() * Bosses.playerFactor(Math.max(1, record.yaml().getInt("wither.players", 1)));
        for (Head head : Head.values()) {
            if (gone.contains(head)) continue;
            heads.add(new WitherHead(head, arena.spotAt(2 * Math.PI * head.ordinal() / Head.values().length, 6).add(0, 5, 0), health));
        }
        for (Head head : gone) passOn(head);
        if (!gone.contains(Head.GRAVEDIGGER)) {
            for (int i = 0; i < 3; i++) graves.add();
        }
        if (gone.isEmpty()) {
            Title title = Title.title(Component.text("The Wither", NamedTextColor.DARK_RED), Component.text("It splits into three", NamedTextColor.GRAY));
            playersInside().forEach(player -> player.showTitle(title));
            for (Head head : Head.values()) tell(Component.text(head.title(), head.color()).append(Component.text(" " + head.description() + ".", NamedTextColor.GRAY)));
            tell(Component.text("When one dies, the others get faster and learn from it.", NamedTextColor.YELLOW));
        }
    }

    private boolean isAlive(Head head) {
        return heads.stream().anyMatch(other -> other.head() == head);
    }

    private void fight(List<Player> players) {
        for (WitherHead head : List.copyOf(heads)) {
            if (!head.wither().isValid()) onDeath(head.wither()); // Something else removed it
        }
        graves.everySecond(players);
        for (Possession possession : possessions) {
            if (possession.everySecond(players)) heads.forEach(head -> head.heal(HEALS_PER_EXTRA_DUEL));
        }
        if (!ghosts.isEmpty() && !players.isEmpty()) {
            possess(players, ghosts.removeFirst());
            return;
        }
        if (players.isEmpty() && !possessions.isEmpty()) return; // They're busy, and not gone
        if (players.isEmpty()) {
            if (seconds % SECONDS_PER_PERCENT == 0) heads.forEach(head -> head.heal(0.01));
            return;
        }
        List<Player> shuffled = new ArrayList<>(players);
        Collections.shuffle(shuffled);
        if (isAlive(Head.THIEF)) {
            if (seconds % SECONDS_BETWEEN_THEFTS == 0) heads.stream().filter(head -> head.head() == Head.THIEF).forEach(head -> head.steal(shuffled, Integer.MAX_VALUE));
        } else if (seconds % (2 * SECONDS_BETWEEN_THEFTS) == 0) {
            heads.forEach(head -> head.steal(shuffled, 1));
        }
        if (isAlive(Head.GRAVEDIGGER)) {
            if (seconds % SECONDS_BETWEEN_GRAVES == 0 && graves.count() < MOST_GRAVES) graves.add();
        } else if (seconds % SECONDS_BETWEEN_GRAVES == 0 && graves.count() < 1) {
            graves.add();
        }
    }

    // ---------------------------------------------------------------- Possession

    private Possession possessionOf(Entity player) {
        return possessions.stream().filter(possession -> possession.player().equals(player)).findFirst().orElse(null);
    }

    /** Someone else than last time, if there is anyone. */
    private void possess(List<Player> players, Head head) {
        List<Player> candidates = players.stream().filter(player -> !werePossessed.contains(player.getUniqueId())).toList();
        if (candidates.isEmpty()) candidates = players;
        WitherArena.Room room = arena.rooms().stream().filter(free -> possessions.stream().noneMatch(possession -> possession.room().equals(free))).findFirst().orElse(null);
        if (room == null) return;
        Player player = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        werePossessed.add(player.getUniqueId());
        possessions.add(new Possession(gameManager, arena, room, player, head));
        tell(Component.text(head.title() + "'s ghost has taken over " + player.getName() + "'s body! ", head.color())
            .append(Component.text("Splash Weakness on it or beat it to free them. That doesn't hurt them.", NamedTextColor.YELLOW)));
    }

    void onWeakness(Entity entity) {
        for (Possession possession : possessions) {
            if (possession.isBody(entity)) possession.onWeakness();
        }
    }

    void onQuit(Player player) {
        Possession possession = possessionOf(player);
        if (possession != null) possession.free(null);
    }

    private void freeEveryone() {
        possessions.forEach(possession -> possession.free(null));
        possessions.clear();
        ghosts.clear();
    }

    // ---------------------------------------------------------------- What happens to them

    private WitherHead headOf(Entity entity) {
        return heads.stream().filter(head -> head.wither().equals(entity)).findFirst().orElse(null);
    }

    void onHurt(Entity entity, EntityDamageEvent event) {
        for (Possession possession : possessions) {
            if (possession.isBody(entity)) {
                possession.onBodyHurt(event);
                return;
            }
            if (possession.duel() != null && possession.duel().isGhost(entity)) {
                possession.duel().onGhostHurt(event);
                return;
            }
            if (possession.player().equals(entity)) {
                if (possession.duel() == null) event.setCancelled(true);
                else possession.duel().onPlayerHurt(event);
                return;
            }
            if (event instanceof EntityDamageByEntityEvent hit && possession.isBody(hit.getDamager())) possession.onBodyHits(hit);
        }
        WitherHead head = headOf(entity);
        if (head == null) return;
        event.setDamage(event.getDamage() * head.toughness());
        explosions.apply(event, head.wither().getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue());
    }

    /** One of them hit someone. */
    void onHit(Entity shooter, Entity victim, EntityDamageEvent event) {
        WitherHead head = headOf(shooter);
        if (head == null) return;
        event.setDamage(event.getDamage() * head.damageFactor());
        if (victim instanceof Player player) Bukkit.getScheduler().runTask(plugin, () -> shortenWithering(player));
    }

    private static void shortenWithering(Player player) {
        var effect = player.getPotionEffect(org.bukkit.potion.PotionEffectType.WITHER);
        if (effect == null || effect.getDuration() <= WITHERING_TICKS) return;
        player.removePotionEffect(effect.getType());
        player.addPotionEffect(effect.withDuration(WITHERING_TICKS));
    }

    void onDeath(Entity entity) {
        WitherHead head = headOf(entity);
        if (head == null || part != Part.FIGHT) return;
        heads.remove(head);
        dead.add(head.head());
        record.set("wither.dead", dead.stream().map(Head::name).toList());
        Location at = entity.getLocation();
        if (!arena.isInRoom(at)) at = arena.middle();
        if (heads.isEmpty()) {
            win(at);
            return;
        }
        tell(Component.text(head.head().title() + " is dead. ", head.head().color()).append(Component.text("The others are faster now, and have learned from it.", NamedTextColor.YELLOW)));
        heads.forEach(WitherHead::getAngrier);
        passOn(head.head());
        ghosts.add(head.head());
    }

    /** What the others get from one that's dead, apart from being faster. */
    private void passOn(Head head) {
        if (!dead.contains(head)) { // After a restart
            dead.add(head);
            heads.forEach(WitherHead::getAngrier);
        }
        if (head == Head.GUNNER) heads.forEach(WitherHead::learnToLead);
        if (head == Head.GRAVEDIGGER) graves.removeAll();
    }

    /** Returns whether it was a grave, which is the only thing that can be broken in there. */
    boolean breakGrave(Block block) {
        return arena != null && arena.contains(block) && (graves.breakAt(block) || possessions.stream().anyMatch(possession -> possession.duel() != null && possession.duel().breakGrave(block)));
    }

    // ---------------------------------------------------------------- The end

    private void win(Location at) {
        part = Part.WON;
        freeEveryone();
        secondsLeft = SECONDS_TO_LEAVE;
        graves.removeAll();
        at.getWorld().dropItem(at, new ItemStack(Material.NETHER_STAR)).setInvulnerable(true);
        at.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, at, 3, 1, 1, 1);
        Title title = Title.title(Component.text("The Wither is dead", NamedTextColor.GREEN), Component.text("Get its star. You go back in " + SECONDS_TO_LEAVE + " seconds", NamedTextColor.WHITE));
        playersInside().forEach(player -> player.showTitle(title));
    }

    /**
     * Takes everything down.
     *
     * @param over whether that's the end of it, and not just of the server
     */
    void stop(boolean over) {
        part = Part.OVER;
        freeEveryone();
        portal.remove();
        heads.forEach(head -> head.wither().remove());
        heads.clear();
        if (arena == null) return;
        graves.removeAll();
        if (over) {
            for (Player player : arena.center().getWorld().getPlayers()) {
                Location back = cameFrom.get(player.getUniqueId());
                if (!arena.contains(player.getLocation()) || back == null || !back.isWorldLoaded()) continue;
                player.setFallDistance(0);
                player.teleport(back);
            }
            arena.remove();
            record.set("wither", null);
        }
        protection.remove(arena);
        arena.keepLoaded(plugin, false);
    }
}
