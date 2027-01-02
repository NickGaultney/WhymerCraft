package com.whymertech.worldresetondeath.trials;

import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Groups of monsters. The next one comes once all of the last one is dead. */
abstract class WavesGame extends TrialGame {

    private static final int SECONDS_TO_BREATHE = 5;

    private final List<List<EntityType>> waves;
    private int wave;
    private int countdown;

    protected WavesGame(Plugin plugin, GameManager gameManager, Trial trial, TrialPlace place, Outcome outcome, List<List<EntityType>> waves) {
        super(plugin, gameManager, trial, place, outcome);
        this.waves = waves;
    }

    protected Location spotFor(EntityType type) {
        return findSpawn();
    }

    /** Called for every monster of a wave, counting from 1. */
    protected void onArrival(Mob monster, int wave, boolean isLast) {}

    /** What else there is to say above the fight. */
    protected String status() {
        return "";
    }

    @Override
    protected void onStart(List<Player> players) {
        wave = 0;
        countdown = SECONDS_TO_BREATHE;
        updateBar();
    }

    @Override
    protected void onSecond() {
        if (monsters.isEmpty()) {
            if (wave == waves.size()) {
                win();
                return;
            }
            if (--countdown <= 0) sendNext();
        }
        updateBar();
    }

    private void sendNext() {
        List<EntityType> types = waves.get(wave++);
        countdown = SECONDS_TO_BREATHE;
        long count = Math.round(types.size() * playerFactor());
        for (int i = 0; i < count; i++) {
            EntityType type = types.get(i % types.size());
            onArrival(spawn(type, spotFor(type)), wave, wave == waves.size());
        }
        forEachFighter(player -> player.playSound(player.getLocation(), Sound.EVENT_RAID_HORN, 0.5f, 1.2f));
        tellFighters(Component.text("Wave " + wave + " of " + waves.size() + "!", NamedTextColor.RED));
    }

    private void updateBar() {
        String now = monsters.isEmpty() ? "the next wave comes in " + countdown + "s" : monsters.size() + " left in wave " + wave + " of " + waves.size();
        updateBar(trial.title() + ": " + now + status(), 1 - (double) (monsters.isEmpty() ? wave : wave - 1) / waves.size());
    }
}
