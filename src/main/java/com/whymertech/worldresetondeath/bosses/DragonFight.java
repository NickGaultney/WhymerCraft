package com.whymertech.worldresetondeath.bosses;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EnderDragonChangePhaseEvent;
import org.bukkit.event.entity.EntityDamageEvent;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.HomeBase;
import com.whymertech.worldresetondeath.Plugin;

/**
 * The Ender Dragon, in three parts: it has a power from every crystal, then it attacks the home base, and then its island
 * falls apart. What it does in each part is in the other classes of this package.
 */
final class DragonFight {

    private enum Part { WAITING, CRYSTALS, HOME, ISLAND, DEAD }

    private static final double HEALTH = 200;
    /** Where the first two parts end, compared to its full health. */
    private static final double HALF = 0.5;
    private static final double QUARTER = 0.25;
    private static final int TICKS_UNTIL_HOME = 60;
    /** After it fled. Until then, it doesn't heal. */
    private static final int SECONDS_OF_REST = 120;
    private static final int SECONDS_PER_PERCENT = 5;
    private static final int SECONDS_BETWEEN_RINGS = 20;
    private static final int SECONDS_BETWEEN_SWEEPS = 14;
    private static final int SECONDS_BETWEEN_LANDINGS = 45;
    private static final int SECONDS_UNTIL_ISLAND_RETURNS = 10;
    private static final int MIDDLE = 26;

    private final Plugin plugin;
    private final GameManager gameManager;
    private final BossRecord record;
    private final Repairs repairs;
    private final Predicate<Block> isOffLimits;
    private final DragonPowers powers;
    private final Island island;
    private final ExplosionLimit explosions = new ExplosionLimit();
    private Part part;
    private HomeAttack attack;
    private BossPortal portal;
    private Sweep sweep;
    /** How many ticks are left before everyone goes to the home base, or 0 if that's over. */
    private int leaving;
    private int secondsAlone;
    private int secondsHere;
    private int secondsDead;
    private int nextLanding;
    private final Set<Player> welcomed = new HashSet<>();

    DragonFight(Plugin plugin, GameManager gameManager, BossRecord record, Repairs repairs, Predicate<Block> isOffLimits) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.record = record;
        this.repairs = repairs;
        this.isOffLimits = isOffLimits;
        this.powers = new DragonPowers(plugin, gameManager, record);
        this.island = new Island(plugin, gameManager.getWorlds());
        this.part = Part.valueOf(record.yaml().getString("dragon.part", Part.WAITING.name()));
        if (part == Part.ISLAND) {
            secondsAlone = -SECONDS_OF_REST;
            openPortal();
        }
    }

    private void enter(Part next) {
        part = next;
        record.set("dragon.part", next.name());
    }

    // ---------------------------------------------------------------- The dragon in The End

    private static World end() {
        return Bukkit.getWorld(GameManager.END_WORLD_NAME);
    }

    /** The real one, or null while The End isn't loaded. */
    private static EnderDragon dragon() {
        World end = end();
        EnderDragon dragon = end == null || end.getEnderDragonBattle() == null ? null : end.getEnderDragonBattle().getEnderDragon();
        return dragon != null && dragon.isValid() && !dragon.isDead() ? dragon : null;
    }

    private List<Player> playersInEnd() {
        World end = end();
        return end == null ? List.of() : end.getPlayers().stream().filter(gameManager::isPlaying).toList();
    }

    private double maxHealth() {
        int players = Math.max(1, record.yaml().getStringList("dragon.players").size());
        return HEALTH * record.yaml().getDouble("dragon.multiplier", 1) * Bosses.playerFactor(players);
    }

    /** More players make it stronger, but only the ones who show up. */
    private void count(List<Player> players, EnderDragon dragon) {
        List<String> known = record.yaml().getStringList("dragon.players");
        List<String> added = players.stream().map(player -> player.getUniqueId().toString()).filter(id -> !known.contains(id)).collect(Collectors.toList());
        if (!added.isEmpty()) {
            known.addAll(added);
            record.set("dragon.players", known);
        }
        double most = dragon.getAttribute(Attribute.MAX_HEALTH).getBaseValue();
        double wanted = maxHealth();
        if (Math.abs(most - wanted) < 0.01) return;
        double share = dragon.getHealth() / most;
        dragon.getAttribute(Attribute.MAX_HEALTH).setBaseValue(wanted);
        dragon.setHealth(Math.clamp(share * wanted, 1, wanted));
    }

    private static void setShare(EnderDragon dragon, double share) {
        double most = dragon.getAttribute(Attribute.MAX_HEALTH).getValue();
        dragon.setHealth(Math.clamp(share * most, 1, most));
    }

    private static double share(EnderDragon dragon) {
        return dragon.getHealth() / dragon.getAttribute(Attribute.MAX_HEALTH).getValue();
    }

    /** It can't change worlds, so it waits where nobody can see it while a copy attacks the home base. */
    private static void hide(EnderDragon dragon, boolean hidden) {
        if (dragon.hasAI() != hidden) return;
        dragon.setAI(!hidden);
        dragon.setInvulnerable(hidden);
        dragon.setInvisible(hidden);
        dragon.setSilent(hidden);
        dragon.teleport(new Location(dragon.getWorld(), 0.5, hidden ? 300 : 110, 0.5));
        if (!hidden) dragon.setPhase(EnderDragon.Phase.CIRCLING);
    }

    // ---------------------------------------------------------------- All the time

    void tick(int tick) {
        if (portal != null && tick % 2 == 0) portal.update();
        switch (part) {
            case CRYSTALS -> {
                if (tick % 5 == 0) aimBeams();
            }
            case HOME -> {
                if (leaving > 0) leave();
                else if (attack != null) attack.tick();
            }
            case ISLAND -> {
                if (tick % 5 == 0) aimBeams();
                island.tick(end());
                if (sweep != null && sweep.tick()) sweep = null;
            }
            case DEAD -> {
                if (secondsDead > SECONDS_UNTIL_ISLAND_RETURNS && island.isBroken() && !end().getPlayers().isEmpty()) island.restoreSome(end());
            }
            case WAITING -> {}
        }
    }

    private void aimBeams() {
        EnderDragon dragon = playersInEnd().isEmpty() ? null : dragon();
        if (dragon != null) powers.aimBeams(dragon);
    }

    void everySecond() {
        List<Player> players = playersInEnd();
        welcomed.removeIf(player -> !players.contains(player));
        switch (part) {
            case WAITING -> {
                EnderDragon dragon = players.isEmpty() || !gameManager.getWorlds().isDragonBack() ? null : dragon();
                if (dragon == null) return;
                record.yaml().set("dragon.multiplier", gameManager.activeMobMultiplier());
                count(players, dragon);
                setShare(dragon, 1);
                powers.deal();
                enter(Part.CRYSTALS);
                warnAboutReviving();
            }
            case CRYSTALS -> fight(players, 1);
            case HOME -> {
                if (leaving == 0) defend(players);
            }
            case ISLAND -> {
                fight(players, HALF);
                if (!players.isEmpty()) breakIsland(players);
            }
            case DEAD -> secondsDead++;
        }
    }

    /** @param healsTo how much of its health it can get back while it's alone */
    private void fight(List<Player> players, double healsTo) {
        if (players.isEmpty()) {
            secondsAlone++;
            sweep = null;
            return;
        }
        EnderDragon dragon = dragon();
        if (dragon == null) return;
        if (!dragon.hasAI()) {
            hide(dragon, false);
            count(players, dragon);
            setShare(dragon, QUARTER);
        }
        count(players, dragon);
        if (secondsAlone >= SECONDS_PER_PERCENT && share(dragon) < healsTo) {
            setShare(dragon, Math.min(healsTo, share(dragon) + secondsAlone / SECONDS_PER_PERCENT * 0.01));
        }
        secondsAlone = Math.min(secondsAlone, 0);
        for (Player player : players) {
            if (welcomed.add(player)) describePowers(player);
        }
        powers.checkCrystals(end(), dragon);
        powers.everySecond(dragon, players, healsTo);
    }

    private void describePowers(Player player) {
        List<Component> names = powers.active().stream().map(power -> (Component) Component.text(power.title(), power.color())
            .hoverEvent(HoverEvent.showText(Component.text(power.description())))).toList();
        if (names.isEmpty()) return;
        player.sendMessage(Component.text("The dragon's crystals give it these powers: ", NamedTextColor.YELLOW)
            .append(Component.join(JoinConfiguration.commas(true), names)).append(Component.text(". Breaking a crystal takes one away, but makes the others stronger.", NamedTextColor.YELLOW)));
    }

    /** Dead players come back at home, and nobody's there during the fight. */
    private void warnAboutReviving() {
        if (!gameManager.isReviveEnabled()) return;
        HomeBase base = gameManager.getHomeBase();
        if (base != null && base.isLoaded()) return;
        String problem = base == null ? "There's no home base with a reviver. If someone dies in here, somebody has to be in the overworld to bring them back."
            : "The reviver at the home base is empty. If someone dies in here, nobody brings them back until there's a splash potion of weakness in it.";
        Bukkit.broadcast(Component.text(problem, NamedTextColor.RED));
    }

    // ---------------------------------------------------------------- The home base

    /** Called when it's down to half of its health. */
    private void goHome(EnderDragon dragon) {
        enter(Part.HOME);
        leaving = TICKS_UNTIL_HOME;
        sweep = null;
        powers.removeEndermen();
        dragon.setInvulnerable(true);
        dragon.getWorld().playSound(dragon.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 10, 0.5f);
        showTitle("It's going for your home", "The dragon tears open a portal");
    }

    private void leave() {
        for (Player player : playersInEnd()) player.getWorld().spawnParticle(Particle.PORTAL, player.getLocation().add(0, 1, 0), 30, 0.5, 1, 0.5, 1);
        if (--leaving > 0) return;
        EnderDragon dragon = dragon();
        if (dragon != null) hide(dragon, true);
        defend(playersInEnd());
    }

    /** @param stranded players in The End, where the dragon isn't */
    private void defend(List<Player> stranded) {
        for (Player player : stranded) {
            player.setFallDistance(0);
            player.teleport(gameManager.getGameSpawnLocation());
            player.playSound(player.getLocation(), Sound.BLOCK_PORTAL_TRAVEL, 0.3f, 0.8f);
        }
        EnderDragon real = dragon();
        if (real != null) hide(real, true);
        List<Player> all = Bukkit.getOnlinePlayers().stream().filter(gameManager::isPlaying).map(Player.class::cast).toList();
        if (all.isEmpty()) {
            stopAttack();
            return;
        }
        if (attack == null) {
            double most = maxHealth();
            attack = new HomeAttack(plugin, gameManager, repairs, record, isOffLimits, most * HALF, most, this::fled);
        }
        List<Player> near = attack.playersNear();
        EnderDragon dragon = attack.dragon();
        if (!dragon.isValid()) { // Something that isn't part of the game killed it
            fled();
            return;
        }
        if (!near.isEmpty()) count(near, dragon);
        else if (!attack.isFleeing() && share(dragon) < HALF) setShare(dragon, Math.min(HALF, share(dragon) + 0.01 / SECONDS_PER_PERCENT));
        attack.everySecond();
    }

    private void stopAttack() {
        if (attack != null) attack.stop();
        attack = null;
    }

    /** It's down to a quarter, and back in The End. */
    private void fled() {
        stopAttack();
        enter(Part.ISLAND);
        secondsAlone = -SECONDS_OF_REST;
        secondsHere = 0;
        openPortal();
        showTitle("It fled to The End", "It left a portal near spawn");
        Bukkit.broadcast(Component.text("The dragon fled, and the portal it left near spawn leads right to it. ", NamedTextColor.LIGHT_PURPLE)
            .append(Component.text("It starts to heal in " + SECONDS_OF_REST / 60 + " minutes, so you can follow it now or repair the reviver first.", NamedTextColor.YELLOW)));
    }

    private void openPortal() {
        HomeBase base = gameManager.getHomeBase();
        Block start = base != null ? base.center().getRelative(4, 0, 10) : gameManager.getGameSpawnLocation().getBlock().getRelative(4, 0, 4);
        Location spot = DragonPowers.surface(start.getWorld(), start.getX(), start.getZ());
        portal = new BossPortal(gameManager, spot, Component.text("To the dragon"), player -> player.teleport(middle()));
    }

    private void closePortal() {
        if (portal != null) portal.remove();
        portal = null;
    }

    // ---------------------------------------------------------------- The island

    private static Location middle() {
        Location spot = DragonPowers.surface(end(), 9, 0);
        spot.setYaw(90);
        return spot;
    }

    private void breakIsland(List<Player> players) {
        secondsHere++;
        island.load(end());
        if (!island.isDone() && secondsHere % SECONDS_BETWEEN_RINGS == SECONDS_BETWEEN_RINGS / 2) {
            island.crack();
            for (Player player : players) {
                player.sendMessage(Component.text(island.isDone() ? "The last ring of the island is breaking off. Only the middle stays." : "The edge of the island is breaking off! Get closer to the middle.", NamedTextColor.RED));
            }
        }
        EnderDragon dragon = dragon();
        if (dragon == null || sweep != null || secondsHere % SECONDS_BETWEEN_SWEEPS != 0 || isLanded(dragon)) return;
        List<Player> close = players.stream().filter(player -> Math.hypot(player.getLocation().getX(), player.getLocation().getZ()) < MIDDLE).toList();
        sweep = new Sweep(dragon, close);
    }

    private static boolean isLanded(EnderDragon dragon) {
        return switch (dragon.getPhase()) {
            case LAND_ON_PORTAL, LEAVE_PORTAL, BREATH_ATTACK, SEARCH_FOR_BREATH_ATTACK_TARGET, ROAR_BEFORE_ATTACK, DYING -> true;
            default -> false;
        };
    }

    void onChangePhase(EnderDragonChangePhaseEvent event) {
        if (part != Part.ISLAND || sweep != null || event.getNewPhase() != EnderDragon.Phase.FLY_TO_PORTAL) return;
        if (secondsHere < nextLanding) event.setNewPhase(EnderDragon.Phase.CIRCLING);
        else nextLanding = secondsHere + SECONDS_BETWEEN_LANDINGS;
    }

    // ---------------------------------------------------------------- Damage

    /** Whether this is the dragon that attacks the home base. */
    boolean isCopy(EnderDragon dragon) {
        return attack != null && attack.dragon().equals(dragon);
    }

    /** Runs after everything else that changes the damage. */
    void onHurt(EnderDragon dragon, EntityDamageEvent event) {
        boolean copy = isCopy(dragon);
        if (part == Part.WAITING || part == Part.DEAD || !copy && !dragon.getWorld().equals(end())) return;
        if (copy ? attack.isFleeing() : part == Part.HOME) {
            event.setCancelled(true);
            return;
        }
        if (!copy) powers.onHurt(dragon, event);
        if (event.isCancelled()) return;
        explosions.apply(event, dragon.getAttribute(Attribute.MAX_HEALTH).getValue());
        if (event.isCancelled()) return;
        if (part == Part.ISLAND) return;
        double floor = dragon.getAttribute(Attribute.MAX_HEALTH).getValue() * (copy ? QUARTER : HALF);
        if (dragon.getHealth() - event.getFinalDamage() > floor) return;
        event.setCancelled(true);
        dragon.setHealth(floor);
        if (copy) attack.flee();
        else goHome(dragon);
    }

    DragonPowers powers() {
        return powers;
    }

    void onDeath(EnderDragon dragon) {
        if (!dragon.getWorld().equals(end()) || part == Part.WAITING || part == Part.DEAD) return;
        stopAttack();
        closePortal();
        sweep = null;
        leaving = 0;
        powers.removeEndermen();
        DragonPowers.removeLabels(end(), null);
        powers.releaseBeams();
        enter(Part.DEAD);
    }

    // ---------------------------------------------------------------- Ways in

    /** Where the portal in the stronghold leads, or null for the usual place, which isn't there anymore later on. */
    Location arrival() {
        return part == Part.ISLAND || part == Part.DEAD && island.isBroken() ? middle() : null;
    }

    boolean isAtHome() {
        return part == Part.HOME;
    }

    // ---------------------------------------------------------------- The end of it

    private void showTitle(String title, String subtitle) {
        Title shown = Title.title(Component.text(title, NamedTextColor.LIGHT_PURPLE), Component.text(subtitle, NamedTextColor.WHITE));
        Bukkit.getOnlinePlayers().stream().filter(gameManager::playerHasJoined).forEach(player -> player.showTitle(shown));
    }

    /** What isn't saved with the world has to go before the server stops, or before another run starts. */
    void stop() {
        stopAttack();
        closePortal();
        sweep = null;
        if (end() == null) return;
        island.stop(end());
        powers.removeEndermen();
        DragonPowers.removeLabels(end(), null);
    }

    /** The run is over, so everything goes back to how it was. */
    void repair() {
        stop();
        if (end() == null) return;
        island.restoreAll(end());
        EnderDragon dragon = dragon();
        if (dragon != null) hide(dragon, false);
    }
}
