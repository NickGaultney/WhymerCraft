package com.whymertech.worldresetondeath.trials;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;

/** A trial in a training room. It can be played again and again, and there's nothing to win or to lose. */
public final class PracticeTrial implements TrialGame.Outcome {

    /** One for each kind of trial. The others have to be faced for real. */
    private static final List<Trial> FOR_EVERYONE = List.of(Trial.HEADHUNTERS, Trial.CLIMB, Trial.HEIST);
    /** It needs a whole world around it. */
    private static final Trial NEVER = Trial.TREASURE_HUNT;

    public static List<Trial> forEveryone() {
        return FOR_EVERYONE;
    }

    /** The ones that this player can start. Operators can test them all. */
    public static List<Trial> allowedFor(Player player) {
        return player.isOp() ? Arrays.stream(Trial.values()).filter(trial -> trial != NEVER).toList() : FOR_EVERYONE;
    }

    private final Trials trials;
    private final Trial trial;
    private final TrialPlace place;
    private final Consumer<Component> tell;
    private TrialGame game;

    /**
     * @param spot the middle of its floor, or of the pad that leads up to it
     * @param tell sends something to everyone who's there
     */
    PracticeTrial(Trials trials, Trial trial, Block spot, Consumer<Component> tell) {
        this.trials = trials;
        this.trial = trial;
        this.tell = tell;
        if (trial.place() == Trial.Place.SKY) {
            long seed = ThreadLocalRandom.current().nextLong();
            place = new SkyPlace(spot, seed, Trials.courseFor(trial, seed));
        } else {
            place = RoomPlace.create(spot, BlockFace.SOUTH, 0, trial.look(), trial.extras());
        }
        place.build(true);
        game = trials.createGame(trial, place, this);
    }

    TrialGame game() {
        return game;
    }

    TrialPlace place() {
        return place;
    }

    public Trial trial() {
        return trial;
    }

    public boolean isRunning() {
        return game.isFighting();
    }

    public boolean contains(Location location) {
        return place.contains(location);
    }

    /** Whether players can put blocks there. What's part of the place is protected on its own. */
    public boolean allowsBuilding(Block block) {
        return place.allowsBuilding() && place.contains(block);
    }

    public void everySecond() {
        if (!game.everySecond()) startOver();
    }

    /** Like nobody has been there. */
    public void startOver() {
        game.empty();
        place.build(false);
        game = trials.createGame(trial, place, this);
    }

    /** For someone who goes somewhere else. They give back what they've borrowed. */
    public void takeOut(Player player) {
        game.takeOut(player);
    }

    public void remove() {
        game.empty();
        trials.removePractice(this);
        place.forEachBlock(block -> block.setType(Material.AIR, false));
        place.clear();
    }

    @Override
    public boolean isPractice() {
        return true;
    }

    @Override
    public void onWin(TrialGame game, List<Player> winners) {
        tell.accept(Component.text("In a run, everyone would have the " + trial.prize().title() + " now. Here, you've only learned how it's done!", NamedTextColor.AQUA));
    }

    @Override
    public void onLoss(TrialGame game) {
        tell.accept(Component.text(trial.title() + " is lost. In a run, that would count as a death. Here, you can just try again.", NamedTextColor.YELLOW));
    }

    @Override
    public void onCalledOff(TrialGame game) {
        tell.accept(Component.text(trial.title() + " is off. You can try again.", NamedTextColor.YELLOW));
    }

    @Override
    public void onPlaceChange(TrialGame game) {}
}
