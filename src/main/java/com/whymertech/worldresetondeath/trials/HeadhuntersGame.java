package com.whymertech.worldresetondeath.trials;

import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** One small boss after another, and the next one doesn't wait until the last one is dead. */
final class HeadhuntersGame extends TrialGame {

    private static final int SECONDS_BETWEEN = 60;
    private static final int SECONDS_TO_BREATHE = 4;

    private int arrived;
    private int countdown;

    HeadhuntersGame(Plugin plugin, GameManager gameManager, Trial trial, TrialPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome);
    }

    @Override
    protected void onStart(List<Player> players) {
        arrived = 0;
        countdown = SECONDS_TO_BREATHE;
        updateBar();
    }

    @Override
    protected void onSecond() {
        hunters.keySet().removeIf(hunter -> !hunter.isValid());
        if (hunters.isEmpty() && arrived == Hunter.ALL.size()) {
            win();
            return;
        }
        if (arrived < Hunter.ALL.size() && --countdown <= 0) sendNext();
        updateBar();
    }

    private void sendNext() {
        Hunter next = Hunter.ALL.get(arrived++);
        countdown = timeLimit(SECONDS_BETWEEN);
        sendHunter(next, findSpawn());
        tellFighters(Component.text(next.name() + " is here! ", NamedTextColor.RED).append(Component.text("(" + arrived + " of " + Hunter.ALL.size() + ")", NamedTextColor.GRAY)));
    }

    @Override
    public void onMonsterDeath(LivingEntity monster) {
        boolean isHunter = monster instanceof Mob mob && hunters.containsKey(mob);
        super.onMonsterDeath(monster);
        if (isHunter && hunters.isEmpty() && isFighting()) countdown = Math.min(countdown, SECONDS_TO_BREATHE);
    }

    private void updateBar() {
        int beaten = arrived - hunters.size();
        String next = arrived == Hunter.ALL.size() ? "nobody else is coming" : "the next one comes in " + countdown + "s";
        updateBar(trial.title() + ": " + beaten + " of " + Hunter.ALL.size() + " beaten, " + next, 1 - (double) beaten / Hunter.ALL.size());
    }
}
