package com.whymertech.worldresetondeath.training;

import com.whymertech.worldresetondeath.HomeBase;
import java.util.HashMap;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Zombie;
import org.bukkit.util.BlockVector;

/** Where players find out how to bring someone back, with a reviver like the one at the home base and with their own hands. */
final class Graveyard extends Area {

    static final Spot START = new Spot(Scene.GRAVEYARD, 14, 1, 22, Spot.NORTH);
    private static final BlockVector EXIT = new BlockVector(28, 1, 22);
    /** The middle of the floor of a home base that would have its reviver here. */
    private static final BlockVector BASE = new BlockVector(7, 0, 9);
    private static final BlockVector GRAVE = new BlockVector(21, 1, 7);
    private static final BlockVector CHEST = new BlockVector(14, 1, 12);
    private static final int POTIONS = 9;
    private static final int SECONDS_UNTIL_NEXT = 8;

    private static final Blueprint BLUEPRINT = draw();

    /** Someone who's dead, or was just revived. */
    private static final class Dead {
        private final String name;
        private final BlockVector grave;
        /** Where they stand when they're back. */
        private final BlockVector life;
        private Zombie zombie;
        private Mannequin body;
        private int secondsAlive;

        private Dead(String name, BlockVector grave, BlockVector life) {
            this.name = name;
            this.grave = grave;
            this.life = life;
        }
    }

    private final Map<String, Dead> dead = new HashMap<>();

    Graveyard(TrainingRoom room) {
        super(room, Scene.GRAVEYARD);
    }

    @Override
    Blueprint blueprint() {
        return BLUEPRINT;
    }

    @Override
    Spot start() {
        return START;
    }

    @Override
    boolean isAlwaysNight() {
        return true;
    }

    private HomeBase base() {
        return new HomeBase(at(BASE));
    }

    @Override
    void furnish() {
        base().buildReviver();
        fillChest();
        label(EXIT, -0.6, 2.6, "Back to the lobby", NamedTextColor.YELLOW);
        label(BASE, 0, 4.2, "With a home base: put a splash potion of Weakness in the dispenser", NamedTextColor.GREEN);
        label(GRAVE, 0, 3.6, "Without one: throw the potion at the zombie", NamedTextColor.GREEN);
        label(CHEST, 0, 1.4, "Splash potions of Weakness", NamedTextColor.WHITE);
        for (Dead one : new Dead[] {new Dead("Alex", new BlockVector(7, 1, 6), new BlockVector(4, 1, 9)), new Dead("Robin", GRAVE, new BlockVector(18, 1, 9))}) {
            dead.put(one.name, one);
            die(one);
        }
    }

    @Override
    void onRemove() {
        dead.clear();
    }

    private void fillChest() {
        if (at(CHEST).getState(false) instanceof Container chest) chest.getInventory().setContents(HomeBase.createPotions(POTIONS));
    }

    private void die(Dead one) {
        if (one.body != null) one.body.remove();
        one.body = null;
        one.zombie = world().spawn(standOn(one.grave, Spot.SOUTH), Zombie.class, false, zombie -> {
            zombie.setAdult();
            zombie.setAware(false); // Hitting back would only get in the way here
            zombie.setRemoveWhenFarAway(false);
            zombie.customName(Component.text(one.name));
            zombie.setCustomNameVisible(true);
        });
    }

    @Override
    boolean isFurniture(Entity entity) {
        return super.isFurniture(entity) || dead.values().stream().anyMatch(one -> entity.equals(one.zombie));
    }

    @Override
    void onArrive(Practice practice) {
        practice.player.sendMessage(Component.text("When someone dies in a run, they leave a zombie with their name. Alex died at the home base, and Robin out there. Bring them back!", NamedTextColor.YELLOW));
    }

    @Override
    void onWeakened(Zombie zombie) {
        dead.values().stream().filter(one -> zombie.equals(one.zombie)).findFirst().ifPresent(one -> {
            zombie.remove();
            one.zombie = null;
            one.secondsAlive = 0;
            one.body = StandIn.create(standOn(one.life, Spot.SOUTH), one.name);
            Location place = one.body.getLocation();
            world().spawnParticle(Particle.HAPPY_VILLAGER, place.clone().add(0, 1, 0), 20, 0.4, 0.8, 0.4);
            world().playSound(place, Sound.ENTITY_ZOMBIE_VILLAGER_CONVERTED, 1, 1);
            tellAll(Component.text("<" + one.name + "> Thanks! I'm back.", NamedTextColor.GREEN)
                .append(Component.text(" That's all it takes. In a run, hurry: after 5 minutes, monsters go after the zombie.", NamedTextColor.GRAY)));
        });
    }

    @Override
    void everySecond() {
        for (Dead one : dead.values()) {
            if (one.body != null) {
                if (++one.secondsAlive >= SECONDS_UNTIL_NEXT) {
                    die(one);
                    tellAll(Component.text(one.name + " died again. Sorry about that!", NamedTextColor.GRAY));
                }
            } else if (one.zombie == null || !one.zombie.isValid()) {
                die(one);
                tellAll(Component.text("Don't kill the zombie! In a run, " + one.name + " would be gone for good, and the run would be over.", NamedTextColor.RED));
            } else if (one.zombie.getLocation().distance(standOn(one.grave, 0)) > 2 && !base().isInReviver(one.zombie.getLocation())) {
                one.zombie.teleport(standOn(one.grave, Spot.SOUTH)); // Someone pushed it away
            }
        }
        // The plate only sets it off when the zombie lands on it
        boolean waiting = dead.values().stream().anyMatch(one -> one.zombie != null && one.zombie.isValid() && base().isInReviver(one.zombie.getLocation()));
        if (waiting) base().fireAgain();
        if (at(CHEST).getState(false) instanceof Container chest && chest.getInventory().isEmpty()) fillChest();
    }

    private static Blueprint draw() {
        Blueprint blueprint = new Blueprint(new BlockVector(-1, -3, -1), new BlockVector(28, 14, 26));
        blueprint.box(-1, -3, -1, 28, -3, 26, Material.BEDROCK);
        blueprint.box(0, -2, 0, 27, -1, 25, Material.DIRT);
        blueprint.box(0, 0, 0, 27, 0, 25, Material.GRASS_BLOCK);
        blueprint.walls(3, Material.MOSSY_STONE_BRICKS);
        for (String half : new String[] {"lower", "upper"}) {
            blueprint.set(EXIT.getBlockX(), half.equals("lower") ? 1 : 2, EXIT.getBlockZ(), "iron_door[facing=east,half=" + half + "]");
        }
        // The back of a house, around the reviver
        int x = BASE.getBlockX();
        int z = BASE.getBlockZ();
        blueprint.box(x - 5, 0, z - 4, x + 5, 0, z + 2, Material.SPRUCE_PLANKS);
        blueprint.box(x - 5, 1, z - 4, x + 5, 4, z - 4, Material.OAK_PLANKS);
        for (int side : new int[] {-5, 5}) blueprint.box(x + side, 1, z - 4, x + side, 4, z - 4, Material.OAK_LOG);
        for (int side : new int[] {-3, 3}) blueprint.set(x + side, 1, z - 3, Material.LANTERN);
        // Graves
        for (int[] grave : new int[][] {{17, 3}, {21, 3}, {25, 3}, {25, 8}, {17, 15}, {21, 15}, {25, 15}, {3, 18}, {7, 18}}) {
            blueprint.set(grave[0], 1, grave[1], "stone_brick_stairs[facing=north]");
            blueprint.box(grave[0], 0, grave[1] + 1, grave[0], 0, grave[1] + 2, Material.PODZOL);
        }
        for (int[] light : new int[][] {{14, 4}, {23, 11}, {11, 17}, {17, 22}, {23, 5}}) {
            blueprint.set(light[0], 1, light[1], Material.COBBLESTONE_WALL);
            blueprint.set(light[0], 2, light[1], Material.SOUL_LANTERN);
        }
        blueprint.set(CHEST.getBlockX(), 1, CHEST.getBlockZ(), "chest[facing=south]");
        return blueprint;
    }
}
