package com.whymertech.worldresetondeath.training;

import com.whymertech.worldresetondeath.trials.PracticeTrial;
import com.whymertech.worldresetondeath.trials.Trial;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.util.BlockVector;

/** A place for one trial at a time. It works like in a run, but nothing is at stake. */
final class TrialGround extends Area {

    private static final int WIDTH = 41;
    private static final int LENGTH = 48;
    static final Spot START = new Spot(Scene.TRIAL, 20, 1, 42, Spot.NORTH);
    private static final BlockVector EXIT = new BlockVector(WIDTH, 1, 42);
    /** The middle of a room, with its door towards the start. */
    private static final BlockVector ROOM = new BlockVector(20, 0, 13);
    /** The pad that leads to the ones in the sky. */
    private static final BlockVector PAD = new BlockVector(20, 0, 32);
    /** How far the ones in the sky go beyond the ground, at most. */
    private static final int AROUND = 64;

    private static final Blueprint BLUEPRINT = draw();

    private Trial trial;
    private PracticeTrial practice;

    TrialGround(TrainingRoom room) {
        super(room, Scene.TRIAL);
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
    BlockVector from() {
        return PAD.clone().subtract(new BlockVector(AROUND, 0, AROUND)).toBlockVector();
    }

    @Override
    BlockVector to() {
        return PAD.clone().add(new BlockVector(AROUND, 0, AROUND)).toBlockVector();
    }

    @Override
    boolean contains(Location location) {
        return super.contains(location) || practice != null && practice.contains(location);
    }

    @Override
    boolean isFixed(int x, int y, int z) {
        return practice == null || !practice.allowsBuilding(at(x, y, z));
    }

    /** The trial takes care of its own monsters. */
    @Override
    void tidy() {}

    /** The one that's there, or null if nobody has chosen one yet. */
    Trial trial() {
        return trial;
    }

    void choose(Player player, Trial wanted) {
        if (wanted == trial && practice != null) return;
        if (practice != null && practice.isRunning()) {
            player.sendMessage(Component.text(trial.title() + " isn't over yet. To stop it, start the room over with the control panel.", NamedTextColor.RED));
            return;
        }
        trial = wanted;
        room.training.buildAgain(this);
    }

    @Override
    void furnish() {
        label(EXIT, -0.6, 2.6, "Back to the lobby", NamedTextColor.YELLOW);
        if (trial == null) return;
        boolean inSky = trial.place() == Trial.Place.SKY;
        practice = room.training.trials().createPractice(trial, at(inSky ? PAD : ROOM), this::tellAll);
        label(new BlockVector(20, 1, inSky ? 32 : 26), 0, inSky ? 2.6 : 3.6, trial.title(), NamedTextColor.GOLD);
    }

    @Override
    void onRemove() {
        if (practice != null) practice.remove();
        practice = null;
    }

    @Override
    void onArrive(Practice visitor) {
        if (trial == null) return;
        visitor.player.sendMessage(Component.text(trial.title() + ": ", NamedTextColor.GOLD).append(Component.text(trial.goal(), NamedTextColor.YELLOW)).appendNewline()
            .append(Component.text("Good to have: " + trial.bring() + ". Get it from the supplies in the control panel. "
                + (trial.place() == Trial.Place.SKY ? "Step on the glowing pad when you're ready." : "Go in when you're ready."), NamedTextColor.GRAY)));
    }

    @Override
    void onLeave(Practice visitor) {
        if (practice == null) return;
        practice.takeOut(visitor.player);
        if (practicesInside().stream().allMatch(other -> other == visitor)) practice.startOver();
    }

    @Override
    void everySecond() {
        if (practice != null) practice.everySecond();
    }

    private static Blueprint draw() {
        Blueprint blueprint = new Blueprint(new BlockVector(-1, -6, -1), new BlockVector(WIDTH, 16, LENGTH));
        blueprint.box(-1, -6, -1, WIDTH, -6, LENGTH, Material.BEDROCK);
        blueprint.box(0, -5, 0, WIDTH - 1, -1, LENGTH - 1, Material.DIRT);
        blueprint.box(0, 0, 0, WIDTH - 1, 0, LENGTH - 1, Material.GRASS_BLOCK);
        blueprint.box(19, 0, 26, 21, 0, LENGTH - 1, Material.DIRT_PATH);
        blueprint.walls(3, Material.STONE_BRICKS);
        for (String half : new String[] {"lower", "upper"}) {
            blueprint.set(EXIT.getBlockX(), half.equals("lower") ? 1 : 2, EXIT.getBlockZ(), "iron_door[facing=east,half=" + half + "]");
        }
        for (int x : new int[] {16, 24}) {
            for (int z : new int[] {28, 36, 44}) {
                blueprint.set(x, 1, z, Material.COBBLESTONE_WALL);
                blueprint.set(x, 2, z, Material.LANTERN);
            }
        }
        return blueprint;
    }
}
