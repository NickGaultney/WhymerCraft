package com.whymertech.worldresetondeath.training;

import java.util.Arrays;
import java.util.function.Function;
import java.util.function.Supplier;

/** The parts that a training room can have. Each is only built when someone goes there. */
enum Scene {

    YARD("Role yard", "yard", () -> Yard.START, Yard::new),
    GRAVEYARD("Graveyard", "graveyard", () -> Graveyard.START, Graveyard::new),
    STREET("Night street", "street", () -> Street.START, Street::new),
    FIRST_STEPS("First steps", "first", () -> FirstSteps.START, FirstSteps::new),
    TRIAL("Trial ground", "trials", () -> TrialGround.START, TrialGround::new);

    /** So far apart that nobody sees another one. */
    private static final int APART = 256;

    private final String title;
    private final String key;
    private final Supplier<Spot> start;
    private final Function<TrainingRoom, Area> creator;

    Scene(String title, String key, Supplier<Spot> start, Function<TrainingRoom, Area> creator) {
        this.title = title;
        this.key = key;
        this.start = start;
        this.creator = creator;
    }

    String title() {
        return title;
    }

    /** What it's called in the command. */
    String key() {
        return key;
    }

    Spot start() {
        return start.get();
    }

    Area create(TrainingRoom room) {
        return creator.apply(room);
    }

    /** Where it begins, from north to south. */
    int offset() {
        return ordinal() * APART;
    }

    static Scene find(String key) {
        return Arrays.stream(values()).filter(scene -> scene.key.equals(key)).findFirst().orElse(null);
    }

    /** The one that's closest to there, or null if it's outside of all rooms. */
    static Scene near(int z) {
        int index = Math.floorDiv(z + APART / 4, APART);
        return index < 0 ? null : values()[Math.min(index, values().length - 1)];
    }
}
