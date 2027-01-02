package com.whymertech.worldresetondeath.duelists;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.challenges.Arenas;
import com.whymertech.worldresetondeath.challenges.Fight;
import com.whymertech.worldresetondeath.challenges.Ground;

/** One duelist who's here for a day, and the duels with them. Each player gets one try. */
final class Camp extends Fight {

    private enum Phase { WAITING, COUNTDOWN, DUEL }

    private static final int COUNTDOWN_SECONDS = 5;
    private static final int DUEL_SECONDS = 300;
    private static final int SECONDS_OUTSIDE = 5;
    private static final int SECONDS_PER_MOVE = 7;
    /** So that a sword can reach someone who flies. */
    private static final int HIGHEST = 4;
    private static final int TORCHES = 16;
    private static final int EDGE_POINTS = 100;

    final String id;
    final Duelist duelist;
    final Level level;
    final DuelPlace place;
    private final int lastNight;
    private final DuelRecord record;
    private final Set<UUID> tried = new HashSet<>();
    private final List<ItemStack> pot = new ArrayList<>();

    private Phase phase = Phase.WAITING;
    private boolean isBeaten;
    private Mob body;
    private double health;
    private int secondsLeft;
    private int secondsOutside;
    private int secondsToMove;
    private UUID challenger;
    private String challengerName;
    private List<ItemStack> stake = List.of();
    private List<Location> edge = List.of();
    private final List<Entity> torches = new ArrayList<>();

    /** @param lastNight how many nights have passed when they leave */
    Camp(Plugin plugin, GameManager gameManager, DuelRecord record, String id, Duelist duelist, Level level, DuelPlace place, int lastNight) {
        super(plugin, gameManager);
        this.record = record;
        this.id = id;
        this.duelist = duelist;
        this.level = level;
        this.place = place;
        this.lastNight = lastNight;
    }

    // ---------------------------------------------------------------- Saving

    static Camp load(Plugin plugin, GameManager gameManager, DuelRecord record, String id, ConfigurationSection saved) {
        Camp camp = new Camp(plugin, gameManager, record, id, Duelist.valueOf(saved.getString("duelist")), Level.valueOf(saved.getString("level")), placeOf(saved), saved.getInt("lastNight"));
        saved.getStringList("tried").forEach(player -> camp.tried.add(UUID.fromString(player)));
        camp.pot.addAll(DuelRecord.decode(saved.getString("pot")));
        return camp;
    }

    static DuelPlace placeOf(ConfigurationSection saved) {
        List<Integer> center = saved.getIntegerList("center");
        return new DuelPlace(Bukkit.getWorld(GameManager.WORLD_NAME).getBlockAt(center.get(0), center.get(1), center.get(2)));
    }

    /** Also has the stake of a duel that's going on, in case the server doesn't get to finish it. */
    void save() {
        ConfigurationSection saved = new MemoryConfiguration();
        saved.set("duelist", duelist.name());
        saved.set("level", level.name());
        saved.set("center", List.of(place.center().getX(), place.center().getY(), place.center().getZ()));
        saved.set("lastNight", lastNight);
        saved.set("tried", tried.stream().map(UUID::toString).toList());
        saved.set("pot", DuelRecord.encode(pot));
        if (isBeaten) saved.set("beaten", true);
        if (challenger != null) {
            saved.set("challenger", challenger.toString());
            saved.set("stake", DuelRecord.encode(stake));
        }
        record.setCamp(id, saved);
    }

    // ---------------------------------------------------------------- What others ask about it

    @Override
    public Ground ground() {
        return place;
    }

    @Override
    protected World world() {
        return place.center().getWorld();
    }

    @Override
    public boolean isFighting() {
        return phase != Phase.WAITING;
    }

    /** Whether they can hurt each other. */
    boolean hasStarted() {
        return phase == Phase.DUEL;
    }

    boolean isDuelist(Entity entity) {
        return body != null && body.equals(entity);
    }

    boolean hasTried(Player player) {
        return tried.contains(player.getUniqueId());
    }

    List<ItemStack> pot() {
        return pot;
    }

    /** What a player paid for the duel that's going on. */
    List<ItemStack> stake() {
        return stake;
    }

    String challengerName() {
        return challengerName;
    }

    /** Such as "4 iron ingots". */
    static String describe(List<ItemStack> items) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ItemStack item : items) counts.merge(item.getType().getKey().getKey().replace('_', ' '), item.getAmount(), Integer::sum);
        return String.join(", ", counts.entrySet().stream().map(entry -> {
            boolean isPlural = entry.getValue() > 1 && !entry.getKey().startsWith("cooked"); // Meat has no plural
            return entry.getValue() + " " + entry.getKey() + (isPlural ? "s" : "");
        }).toList());
    }

    // ---------------------------------------------------------------- Between duels

    /** Returns false once they've left. */
    boolean everySecond() {
        if (isBeaten) return false;
        if (phase != Phase.WAITING) {
            duelEverySecond();
            return !isBeaten;
        }
        if (gameManager.nightsPassed() >= lastNight) {
            Bukkit.broadcast(Component.text(duelist.title() + " has packed up and left.", NamedTextColor.GRAY));
            return false;
        }
        if (!place.isLoaded()) return true;
        if (body == null || !body.isValid()) body = appear();
        else if (body.getLocation().distanceSquared(place.home()) > 0.1) body.teleport(place.home());
        return true;
    }

    /** Stands there without doing anything, and nothing can happen to them. */
    private Mob appear() {
        Mob mob = spawn(duelist.type(), place.home());
        makeDuelist(mob);
        setCalm(mob, true);
        return mob;
    }

    private void makeDuelist(Mob mob) {
        promote(mob, duelist.title(), level.health(), level.damage(), duelist.speed(), 1);
        mob.customName(Component.text(duelist.title(), NamedTextColor.GOLD));
    }

    private static void setCalm(Mob mob, boolean calm) {
        mob.setAI(!calm);
        mob.setInvulnerable(calm);
        mob.setCollidable(!calm);
    }

    /** As much as other monsters. */
    @Override
    protected double strength() {
        return gameManager.activeMobMultiplier();
    }

    @Override
    protected void prepare(Mob monster) {
        super.prepare(monster);
        monster.getPersistentDataContainer().set(Arenas.DUELIST, PersistentDataType.BOOLEAN, true);
    }

    // ---------------------------------------------------------------- Starting

    /** Why this player can't duel them right now, or null if they can. */
    String whyNot(Player player) {
        if (phase != Phase.WAITING) return duelist.title() + " is in a duel with " + challengerName + " right now.";
        if (hasTried(player)) return "You've had your try. Your friends can still have theirs.";
        if (!gameManager.isPlaying(player) || gameManager.isFighting(player) || body == null || !body.isValid()) return "That's not possible right now.";
        return null;
    }

    /** Takes the stake and starts the countdown. */
    void accept(Player player, Stake paid) {
        if (whyNot(player) != null || !paid.isCarriedBy(player.getInventory())) return;
        List<Location> sides = place.sides(player.getLocation());
        if (sides.isEmpty()) {
            player.sendMessage(Component.text("There's no room for a duel here. Something must be in the way.", NamedTextColor.RED));
            return;
        }

        challenger = player.getUniqueId();
        challengerName = player.getName();
        stake = paid.takeFrom(player.getInventory());
        tried.add(challenger);
        phase = Phase.COUNTDOWN;
        secondsLeft = COUNTDOWN_SECONDS + 1;
        secondsOutside = 0;
        save();

        player.leaveVehicle();
        player.setGliding(false);
        addFighters(List.of(player));
        place.close();
        player.teleport(sides.getFirst());
        makeDuelist(body); // There may have been deaths since they came
        health = body.getHealth();
        body.teleport(sides.getLast());
        sendOthersAway(player);
        showEdge();
        world().playSound(place.home(), Sound.EVENT_RAID_HORN, 2, 1.2f);
        Bukkit.broadcast(Component.text(challengerName + " duels " + duelist.title() + "! The stake: " + describe(stake) + ".", NamedTextColor.GOLD));
        player.sendMessage(Component.text("Stay inside the ring of torches. Losing costs you the stake, but it isn't a death.", NamedTextColor.YELLOW));
        duelEverySecond();
    }

    /** Ordinary monsters have no business in the ring, and the ones around it leave the player alone. */
    private void sendOthersAway(Player player) {
        for (Mob mob : world().getNearbyEntitiesByType(Mob.class, place.home(), 2 * DuelPlace.RADIUS)) {
            if (isDuelist(mob)) continue;
            if (player.equals(mob.getTarget())) mob.setTarget(null);
            if (mob instanceof Enemy && place.isInRing(mob.getLocation()) && mob.getRemoveWhenFarAway() && mob.customName() == null && !Arenas.isArenaMob(mob)) mob.remove();
        }
    }

    private void showEdge() {
        edge = place.edge(EDGE_POINTS);
        for (Location spot : place.edge(TORCHES)) {
            torches.add(world().spawn(spot.clone().subtract(0.5, 0, 0.5), BlockDisplay.class, torch -> {
                torch.setBlock(Material.TORCH.createBlockData());
                torch.setBrightness(new Display.Brightness(15, 15));
                torch.setPersistent(false);
            }));
        }
    }

    // ---------------------------------------------------------------- The duel

    private void duelEverySecond() {
        removeWhoLeft();
        Player player = pickFighter();
        if (phase == Phase.WAITING || player == null || !isInRing(player)) return;

        if (phase == Phase.COUNTDOWN) {
            if (--secondsLeft > 0) {
                player.showTitle(Title.title(Component.text(secondsLeft, NamedTextColor.GOLD), Component.text(duelist.title(), NamedTextColor.RED),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ZERO)));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1, 1);
                updateBar(COUNTDOWN_SECONDS + DUEL_SECONDS);
                return;
            }
            phase = Phase.DUEL;
            secondsLeft = DUEL_SECONDS;
            secondsToMove = SECONDS_PER_MOVE;
            setCalm(body, false);
            player.showTitle(Title.title(Component.text("Fight!", NamedTextColor.RED), Component.empty(), Title.Times.times(Duration.ZERO, Duration.ofSeconds(1), Duration.ofMillis(300))));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 1, 0.8f);
        } else if (--secondsLeft <= 0) {
            draw();
            return;
        }

        if (!body.isValid()) { // They can't have died, because then it would be over
            body = appear();
            setCalm(body, false);
            body.setHealth(Math.clamp(health, 1, body.getAttribute(Attribute.MAX_HEALTH).getValue()));
        }
        health = body.getHealth();
        checkMonsters();
        if (--secondsToMove <= 0) {
            secondsToMove = SECONDS_PER_MOVE;
            duelist.move().use(this, body, player);
        }
        updateBar(secondsLeft);
    }

    private void updateBar(int seconds) {
        bar.name(Component.text(duelist.title() + ", " + level.title() + "  " + seconds / 60 + ":" + String.format("%02d", seconds % 60), NamedTextColor.GOLD));
        bar.progress((float) Math.clamp(body.getHealth() / body.getAttribute(Attribute.MAX_HEALTH).getValue(), 0, 1));
    }

    /** Leaving the ring for a moment is no problem. Returns false if the duel is lost because of it. */
    private boolean isInRing(Player player) {
        if (place.isInRing(player.getLocation())) {
            secondsOutside = 0;
            return true;
        }
        if (++secondsOutside > SECONDS_OUTSIDE) {
            player.sendMessage(Component.text("You were out of the ring for too long.", NamedTextColor.RED));
            removeFighter(challenger);
            return false;
        }
        player.sendActionBar(Component.text("Go back into the ring! " + (SECONDS_OUTSIDE + 1 - secondsOutside), NamedTextColor.RED));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1, 0.7f);
        return true;
    }

    /** The ring is only checked once a second, with a warning. */
    @Override
    protected boolean isStillIn(Player player) {
        return player.getWorld().equals(world());
    }

    void everyTick() {
        if (phase == Phase.WAITING) return;
        if (Bukkit.getCurrentTick() % 10 == 0) edge.forEach(point -> world().spawnParticle(Particle.FLAME, point, 1, 0, 0, 0, 0));
        if (phase == Phase.DUEL && body.isValid() && isTooHigh(body.getLocation())) {
            Vector velocity = body.getVelocity();
            if (velocity.getY() > -0.2) body.setVelocity(velocity.setY(-0.2));
        }
    }

    private static boolean isTooHigh(Location location) {
        for (int i = 1; i <= HIGHEST; i++) {
            if (!location.clone().subtract(0, i, 0).getBlock().isPassable()) return false;
        }
        return true;
    }

    /** None of them calls for help yet. */
    @Override
    protected void summonHelpers() {}

    // ---------------------------------------------------------------- Ending

    /** Puts everything back to how it was before the duel. Whatever was at stake has to be somewhere else by then. */
    private void endDuel() {
        phase = Phase.WAITING;
        for (Projectile shot : world().getEntitiesByClass(Projectile.class)) {
            if (isDuelist(shot.getShooter() instanceof Entity shooter ? shooter : null)) shot.remove();
        }
        forEachFighter(player -> player.setFireTicks(0)); // From here on, dying would be real
        clearFight();
        torches.forEach(Entity::remove);
        torches.clear();
        edge = List.of();
        place.open();
        challenger = null;
        stake = List.of();
        body = null;
    }

    @Override
    public void onMonsterDeath(LivingEntity monster) {
        super.onMonsterDeath(monster);
        if (phase == Phase.DUEL && monster.equals(body)) win();
    }

    private void win() {
        Player winner = Bukkit.getPlayer(challenger);
        Location spot = body.getLocation();
        List<ItemStack> won = new ArrayList<>(List.of(duelist.prize()));
        won.addAll(stake);
        won.addAll(pot);
        String extra = pot.isEmpty() ? "" : ", and " + describe(pot) + " from the pot";
        pot.clear();
        isBeaten = true;
        endDuel();
        save(); // Nothing of it should come back if the server stops now

        Duels.give(winner, won);
        say(winner, "Well fought. A deal is a deal.");
        winner.sendMessage(Component.text("You got " + duelist.describePrize() + extra + ", and your stake back.", NamedTextColor.GREEN));
        winner.showTitle(Title.title(Component.text("You won!", NamedTextColor.GREEN), Component.text(duelist.describePrize(), NamedTextColor.GOLD)));
        winner.playSound(winner.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1, 1);
        world().spawnParticle(Particle.TOTEM_OF_UNDYING, spot.add(0, 1, 0), 60, 0.5, 0.8, 0.5, 0.3);
        Bukkit.broadcast(Component.text(winner.getName() + " beat " + duelist.title() + " and won " + duelist.describePrize() + "!", NamedTextColor.GOLD));
    }

    /** They lost, or gave up. */
    @Override
    protected void onNobodyLeft() {
        String loser = challengerName;
        pot.addAll(stake);
        endDuel();
        save();
        Bukkit.broadcast(Component.text(loser + " lost a duel against " + duelist.title() + ". In the pot for whoever wins: " + describe(pot) + ".", NamedTextColor.YELLOW));
    }

    @Override
    protected String consolation(boolean over) {
        return "Better luck next time. Your friends can try to win that back.";
    }

    /** Nobody won, so the stake goes back. */
    private void draw() {
        forEachFighter(player -> player.sendMessage(Component.text("It's a draw, so you get your stake back.", NamedTextColor.YELLOW)));
        Bukkit.broadcast(Component.text("The duel between " + challengerName + " and " + duelist.title() + " is a draw.", NamedTextColor.YELLOW));
        callOff();
    }

    /** For when the server stops or the run is over in the middle of a duel. */
    void callOff() {
        if (phase == Phase.WAITING) return;
        record.owe(challenger, stake);
        endDuel();
        save();
    }

    /** They're gone from the world, along with everything that was there for them. */
    void disappear() {
        callOff();
        clearFight();
        body = null;
    }

    void say(Player player, String text) {
        player.sendMessage(Component.text(duelist.title() + ": ", NamedTextColor.GOLD).append(Component.text("\"" + text + "\"", NamedTextColor.WHITE)));
    }
}
