package com.whymertech.worldresetondeath.trials;

/** How much time there is for trials, and how many monsters. How strong those are depends on the run. */
public enum TrialDifficulty {
    EASY("easy", 1.3, 0.7), NORMAL("normal", 1, 1), HARD("hard", 0.8, 1.4);

    private final String title;
    private final double time;
    private final double monsters;

    TrialDifficulty(String title, double time, double monsters) {
        this.title = title;
        this.time = time;
        this.monsters = monsters;
    }

    public String title() {
        return title;
    }

    double monsters() {
        return monsters;
    }

    /** In steps of 5, because that looks better. */
    int seconds(int normally) {
        return (int) Math.round(normally * time / 5) * 5;
    }
}
