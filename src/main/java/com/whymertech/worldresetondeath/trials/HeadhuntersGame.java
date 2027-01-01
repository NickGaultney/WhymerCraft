package com.whymertech.worldresetondeath.trials;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.challenges.BossAbility;

/** One small boss after another, and the next one doesn't wait until the last one is dead. */
final class HeadhuntersGame extends TrialGame {

    private record Hunter(String name, EntityType type, double health, double damage, double speed, double size, BossAbility ability) {}

    private static final List<Hunter> HUNTERS = List.of(
        new Hunter("Grix the Quick", EntityType.HUSK, 45, 4, 0.3, 1.1, BossAbility.LEAP),
        new Hunter("Old Rattle", EntityType.STRAY, 45, 4, 0.27, 1.2, BossAbility.VOLLEY),
        new Hunter("Mother Web", EntityType.SPIDER, 50, 4, 0.32, 1.5, BossAbility.WEBS),
        new Hunter("Skarn the Axe", EntityType.VINDICATOR, 55, 4, 0.32, 1.2, BossAbility.CHARGE),
        new Hunter("The Collector", EntityType.WITHER_SKELETON, 60, 5, 0.28, 1.3, BossAbility.SLAM));
    private static final int SECONDS_BETWEEN = 60;
    private static final int SECONDS_TO_BREATHE = 4;
    private static final int SECONDS_PER_ABILITY = 8;

    private final Map<Mob, BossAbility> alive = new HashMap<>();
    private int arrived;
    private int countdown;
    private int seconds;

    HeadhuntersGame(Plugin plugin, GameManager gameManager, Trial trial, TrialPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome);
    }

    @Override
    protected void onStart(List<Player> players) {
        alive.clear();
        arrived = 0;
        seconds = 0;
        countdown = SECONDS_TO_BREATHE;
        updateBar();
    }

    @Override
    protected void onSecond() {
        seconds++;
        alive.keySet().removeIf(hunter -> !hunter.isValid());
        if (alive.isEmpty() && arrived == HUNTERS.size()) {
            win();
            return;
        }
        if (arrived < HUNTERS.size() && --countdown <= 0) sendNext();

        alive.forEach((hunter, ability) -> {
            // Not all at the same moment
            if ((seconds + hunter.getEntityId()) % SECONDS_PER_ABILITY != 0) return;
            Player target = pickFighter();
            if (target != null) ability.use(this, hunter, target);
        });
        updateBar();
    }

    private void sendNext() {
        Hunter next = HUNTERS.get(arrived++);
        countdown = SECONDS_BETWEEN;
        Location location = findSpawn();
        Mob hunter = spawn(next.type(), location);
        promote(hunter, next.name(), next.health() * playerFactor(), next.damage(), next.speed(), next.size());
        alive.put(hunter, next.ability());
        world().spawnParticle(Particle.LARGE_SMOKE, location.clone().add(0, 1, 0), 40, 0.5, 1, 0.5, 0.02);
        world().playSound(location, Sound.ENTITY_RAVAGER_ROAR, 1.5f, 1.3f);
        tellFighters(Component.text(next.name() + " is here! ", NamedTextColor.RED).append(Component.text("(" + arrived + " of " + HUNTERS.size() + ")", NamedTextColor.GRAY)));
    }

    @Override
    public void onMonsterDeath(LivingEntity monster) {
        super.onMonsterDeath(monster);
        if (!(monster instanceof Mob mob) || alive.remove(mob) == null || !isFighting()) return;
        if (alive.isEmpty()) countdown = Math.min(countdown, SECONDS_TO_BREATHE);
    }

    private void updateBar() {
        int beaten = arrived - alive.size();
        String next = arrived == HUNTERS.size() ? "nobody else is coming" : "the next one comes in " + countdown + "s";
        updateBar(trial.title() + ": " + beaten + " of " + HUNTERS.size() + " beaten, " + next, 1 - (double) beaten / HUNTERS.size());
    }
}
