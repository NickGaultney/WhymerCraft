package com.whymertech.worldresetondeath.trials;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CompassMeta;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.building.LentItems;
import com.whymertech.worldresetondeath.challenges.Protection;
import com.whymertech.worldresetondeath.challenges.SiteFinder;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/** From one guarded chest to the next. Each one only tells them roughly where the next one is. */
final class HuntGame extends TrialGame {

    private static final int CHESTS = 4;
    /** How often it looks for a place for a chest before giving up. */
    private static final int SEARCHES = 4;
    private static final int SECONDS = 360;
    private static final double NEAREST = 70;
    private static final double FARTHEST = 130;
    private static final double REACH = 300;
    /** How far the compass is off, to both sides. */
    private static final int ROUGHLY = 14;
    private static final double AREA = 24;
    private static final double GUARDS_COME = 18;
    private static final double GUARDS_STAY = 40;
    /** For half of them. The others are the same. */
    private static final List<List<EntityType>> GUARDS = List.of(
        List.of(EntityType.HUSK, EntityType.HUSK),
        List.of(EntityType.SPIDER, EntityType.HUSK, EntityType.SPIDER),
        List.of(EntityType.PILLAGER, EntityType.HUSK, EntityType.PILLAGER),
        List.of(EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.VINDICATOR));

    private final CampPlace camp;
    private final Protection protection;
    private int found;
    private int secondsLeft;
    private int seconds;
    /** The one they're looking for now, or null while there isn't one yet. */
    private Block chest;
    private Location area;
    private boolean guarded;

    HuntGame(Plugin plugin, GameManager gameManager, Trial trial, CampPlace place, Outcome outcome, Protection protection) {
        super(plugin, gameManager, trial, place, outcome);
        this.camp = place;
        this.protection = protection;
    }

    @Override
    protected int slotsNeeded() {
        return 1;
    }

    /** It's all over the place. */
    @Override
    protected boolean isStillIn(Player player) {
        return player.getWorld().equals(world()) && player.getLocation().distance(camp.exit()) <= REACH + NEAREST;
    }

    @Override
    protected String ending() {
        return "The camp and the chests disappear in a moment.";
    }

    @Override
    protected void onStart(List<Player> players) {
        found = 0;
        seconds = timeLimit(SECONDS);
        secondsLeft = seconds;
        hideNext(camp.camp().getLocation());
        updateBar();
    }

    private void hideNext(Location near) {
        hideNext(near, SEARCHES);
    }

    private void hideNext(Location near, int searches) {
        chest = null;
        area = null;
        guarded = false;
        Location middle = camp.camp().getLocation();
        WorldKeeper worlds = gameManager.getWorlds();
        int number = found;
        new SpotFinder(gameManager, worlds, protection, NEAREST, FARTHEST, spot -> Math.hypot(spot.getX() - middle.getX(), spot.getZ() - middle.getZ()) <= REACH)
            .find(near, ground -> {
                if (!isFighting() || found != number || chest != null) return;
                if (ground == null) {
                    // Somewhere with a lot of water or houses. Around the camp there may be more room
                    if (searches > 1) {
                        hideNext(middle, searches - 1);
                        return;
                    }
                    tellFighters(Component.text("There's nowhere left to hide a chest around here.", NamedTextColor.YELLOW));
                    callOff();
                    return;
                }
                hide(ground.getRelative(0, 1, 0));
            });
    }

    private void hide(Block spot) {
        chest = spot;
        camp.chests().add(spot);
        outcome.onPlaceChange(this); // Before it's there, so that it can't stay behind
        spot.setType(Material.CHEST);
        area = spot.getLocation().add(0.5 + ThreadLocalRandom.current().nextInt(-ROUGHLY, ROUGHLY + 1), 0, 0.5 + ThreadLocalRandom.current().nextInt(-ROUGHLY, ROUGHLY + 1));
        forEachFighter(this::giveCompass);
        tellFighters(Component.text("Chest " + (found + 1) + " of " + CHESTS + " is somewhere around " + area.getBlockX() + " " + area.getBlockZ() + ". Your compass points to that area.", NamedTextColor.GOLD));
    }

    private void giveCompass(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isHuntCompass(item)) item.setAmount(0);
        }
        ItemStack compass = new ItemStack(Material.COMPASS);
        compass.editMeta(CompassMeta.class, meta -> {
            meta.displayName(Component.text("Hunter's Compass", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
            meta.setLodestone(area);
            meta.setLodestoneTracked(false);
        });
        lend(player, compass);
    }

    private static boolean isHuntCompass(ItemStack item) {
        return item != null && item.getType() == Material.COMPASS && LentItems.isLent(item);
    }

    @Override
    boolean onClick(Player player, Block block) {
        if (!camp.chests().contains(block)) return false;
        if (!block.equals(chest)) player.sendActionBar(Component.text("You already have what was in this one", NamedTextColor.GRAY));
        else if (!guarded) sendGuards();
        else if (!monsters.isEmpty()) player.sendActionBar(Component.text("Beat its guards first. " + monsters.size() + " left", NamedTextColor.RED));
        else {
            world().playSound(block.getLocation(), Sound.BLOCK_CHEST_OPEN, 1, 1);
            world().spawnParticle(Particle.WAX_ON, block.getLocation().add(0.5, 1, 0.5), 30, 0.4, 0.4, 0.4);
            foundOne(block.getLocation());
        }
        return true;
    }

    private void foundOne(Location where) {
        found++;
        if (found >= CHESTS) {
            win();
            return;
        }
        tellFighters(Component.text("Got it! There's a clue in there about the next one...", NamedTextColor.GREEN));
        hideNext(where);
    }

    private void sendGuards() {
        guarded = true;
        List<EntityType> types = GUARDS.get(Math.min(found, GUARDS.size() - 1));
        int count = scaled(2 * types.size());
        for (int i = 0; i < count; i++) spawn(types.get(i % types.size()), guardPost());
        world().playSound(chest.getLocation(), Sound.EVENT_RAID_HORN, 0.5f, 1.3f);
        if (found < CHESTS - 1) {
            tellFighters(Component.text("Someone is guarding this chest!", NamedTextColor.RED));
            return;
        }
        Hunter hunter = Hunter.pickForOutside();
        sendHunter(hunter, guardPost());
        tellFighters(Component.text(hunter.name() + " guards the last chest!", NamedTextColor.RED));
    }

    private Location guardPost() {
        for (int i = 0; i < 20; i++) {
            int x = chest.getX() + ThreadLocalRandom.current().nextInt(-5, 6);
            int z = chest.getZ() + ThreadLocalRandom.current().nextInt(-5, 6);
            Block ground = SiteFinder.ground(world(), x, z);
            if (ground == null || Math.abs(ground.getY() - chest.getY()) > 4 || ground.getX() == chest.getX() && ground.getZ() == chest.getZ()) continue;
            if (ground.getRelative(0, 1, 0).isPassable() && ground.getRelative(0, 2, 0).isPassable()) return ground.getLocation().add(0.5, 1, 0.5);
        }
        return chest.getLocation().add(1.5, 0, 0.5);
    }

    /** They stay with their chest instead of in a room. */
    @Override
    protected void checkMonsters() {
        monsters.removeIf(monster -> !monster.isValid());
        for (Mob guard : monsters) {
            if (chest != null && guard.getLocation().distance(chest.getLocation()) > GUARDS_STAY) guard.teleport(guardPost());
            if (!isGoodTarget(guard.getTarget())) sendAfter(guard, pickTarget());
        }
    }

    @Override
    protected void onSecond() {
        // Finding a place for the next one can take a moment
        if (chest != null && --secondsLeft <= 0) {
            tellFighters(Component.text("Time's up!", NamedTextColor.RED));
            lose();
            return;
        }
        if (chest != null && (secondsLeft == 120 || secondsLeft == 30)) tellFighters(Component.text(secondsLeft + " seconds left!", NamedTextColor.RED));
        if (chest != null) forEachFighter(this::guide);
        updateBar();
    }

    private void guide(Player player) {
        double distance = Math.hypot(player.getX() - chest.getX() - 0.5, player.getZ() - chest.getZ() - 0.5);
        double toArea = Math.hypot(player.getX() - area.getX(), player.getZ() - area.getZ());
        if (!guarded && distance < GUARDS_COME) sendGuards();
        if (distance < 7) player.sendActionBar(Component.text("It's right here!", NamedTextColor.RED));
        else if (distance < 14) player.sendActionBar(Component.text("Hot", NamedTextColor.GOLD));
        else if (toArea < AREA) player.sendActionBar(Component.text("Warm. It's somewhere around here", NamedTextColor.YELLOW));
        else player.sendActionBar(Component.text((int) toArea + " blocks to the area", NamedTextColor.AQUA));
    }

    private void updateBar() {
        updateBar(trial.title() + ": " + found + " of " + CHESTS + " chests, " + time(secondsLeft) + " left", (double) secondsLeft / seconds);
    }
}
