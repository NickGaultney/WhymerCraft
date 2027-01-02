package com.whymertech.worldresetondeath.trials;

import java.util.HashMap;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.generator.structure.Structure;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.util.StructureSearchResult;

import com.whymertech.worldresetondeath.GameManager;

/** Finds the nearest place that has what the run needs. That can take a moment, so it only looks once. */
final class Seeker {

    /** @param world which of the three it's in */
    private record Goal(String name, World.Environment world, Structure structure) {}

    /** In steps of however far apart such places are. */
    private static final int REACH = 12;

    private static final Goal STRONGHOLD = new Goal("the nearest stronghold", World.Environment.NORMAL, Structure.STRONGHOLD);
    private static final Map<Material, Goal> GOALS = Map.of(
        Material.DRAGON_BREATH, STRONGHOLD,
        Material.DRAGON_EGG, STRONGHOLD,
        Material.NETHER_STAR, new Goal("the nearest fortress", World.Environment.NETHER, Structure.FORTRESS),
        Material.TOTEM_OF_UNDYING, new Goal("the nearest mansion", World.Environment.NORMAL, Structure.MANSION),
        Material.HEAVY_CORE, new Goal("the nearest trial chambers", World.Environment.NORMAL, Structure.TRIAL_CHAMBERS),
        Material.RECOVERY_COMPASS, new Goal("the nearest ancient city", World.Environment.NORMAL, Structure.ANCIENT_CITY));

    private final GameManager gameManager;
    /** What was found in this run, with null for nothing. */
    private final Map<Material, Location> found = new HashMap<>();

    Seeker(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    void forget() {
        found.clear();
    }

    void search(Player player, ItemStack compass) {
        Material objective = gameManager.getObjectiveMaterial();
        Goal goal = GOALS.get(objective);
        if (goal == null) {
            player.sendMessage(Component.text("It doesn't know where to find that.", NamedTextColor.RED));
            return;
        }
        World world = player.getWorld();
        if (world.getEnvironment() == World.Environment.THE_END && goal == STRONGHOLD) {
            point(player, compass, new Location(world, 0.5, 64, 0.5), "the dragon");
            return;
        }
        if (world.getEnvironment() != goal.world()) {
            player.sendMessage(Component.text("What you need is in " + (goal.world() == World.Environment.NETHER ? "the Nether" : "the Overworld") + ". Try again there.", NamedTextColor.YELLOW));
            return;
        }
        if (!found.containsKey(objective)) {
            StructureSearchResult result = world.locateNearestStructure(player.getLocation(), goal.structure(), REACH, false);
            found.put(objective, result == null ? null : result.getLocation());
        }
        Location place = found.get(objective);
        if (place == null) player.sendMessage(Component.text("There isn't any " + goal.name().replace("the nearest ", "") + " around here.", NamedTextColor.RED));
        else point(player, compass, place, goal.name());
    }

    private static void point(Player player, ItemStack compass, Location place, String name) {
        compass.editMeta(CompassMeta.class, meta -> {
            meta.setLodestone(place);
            meta.setLodestoneTracked(false);
        });
        player.sendMessage(Component.text("Your compass points to " + name + ".", NamedTextColor.GOLD));
    }
}
