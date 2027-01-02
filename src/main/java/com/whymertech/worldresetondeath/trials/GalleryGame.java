package com.whymertech.worldresetondeath.trials;

import java.util.Collections;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.BlockVector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.challenges.ArenaBlueprint;

/** Archers on ledges that are too high to reach. */
final class GalleryGame extends WavesGame {

    private static final int LEDGE_HEIGHT = 4;
    private static final List<List<EntityType>> WAVES = List.of(
        List.of(EntityType.SKELETON, EntityType.SKELETON, EntityType.SKELETON),
        List.of(EntityType.SKELETON, EntityType.BOGGED, EntityType.SKELETON, EntityType.BOGGED),
        List.of(EntityType.STRAY, EntityType.SKELETON, EntityType.STRAY, EntityType.SKELETON, EntityType.STRAY),
        List.of(EntityType.STRAY, EntityType.BOGGED, EntityType.SKELETON, EntityType.STRAY, EntityType.BOGGED, EntityType.SKELETON));

    private final Map<Mob, Location> posts = new HashMap<>();

    GalleryGame(Plugin plugin, GameManager gameManager, Trial trial, TrialPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome, WAVES);
    }

    /** One block each, all around the room. */
    static Map<BlockVector, Material> ledges() {
        Map<BlockVector, Material> ledges = new LinkedHashMap<>();
        int out = ArenaBlueprint.RADIUS - 1;
        for (int along : new int[] {-8, -3, 3, 8}) {
            for (int side : new int[] {-out, out}) {
                ledges.put(new BlockVector(side, LEDGE_HEIGHT, along), Material.POLISHED_BLACKSTONE);
                ledges.put(new BlockVector(along, LEDGE_HEIGHT, side), Material.POLISHED_BLACKSTONE);
            }
        }
        return ledges;
    }

    @Override
    protected int slotsNeeded() {
        return 2;
    }

    @Override
    protected void onStart(List<Player> players) {
        posts.clear();
        for (Player player : players) {
            lend(player, Relic.ENDLESS_BOW);
            player.sendMessage(Component.text("You can borrow the Endless Bow.", NamedTextColor.GOLD));
        }
        super.onStart(players);
    }

    @Override
    protected Location spotFor(EntityType type) {
        List<BlockVector> ledges = new ArrayList<>(ledges().keySet());
        Collections.shuffle(ledges);
        return ledges.stream().map(ledge -> place.center().getLocation().add(ledge).add(0.5, 1, 0.5))
            .filter(spot -> posts.entrySet().stream().noneMatch(post -> post.getKey().isValid() && post.getValue().equals(spot))).findFirst()
            .orElseGet(() -> place.center().getLocation().add(ledges.getFirst()).add(0.5, 1, 0.5));
    }

    @Override
    protected void onArrival(Mob monster, int wave, boolean isLast) {
        posts.put(monster, monster.getLocation());
        setBase(monster, Attribute.MOVEMENT_SPEED, 0);
        setBase(monster, Attribute.JUMP_STRENGTH, 0);
        setBase(monster, Attribute.KNOCKBACK_RESISTANCE, 1);
    }

    @Override
    protected void onSecond() {
        posts.keySet().removeIf(archer -> !archer.isValid());
        posts.forEach((archer, post) -> {
            if (archer.getLocation().getY() < post.getY() - 0.5) archer.teleport(post);
        });
        super.onSecond();
    }
}
