package com.whymertech.worldresetondeath.challenges;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.building.BuildingWand;

/** One arena, and the fight in it: a few waves of monsters and then a boss. It can be tried as often as it takes. */
class Arena extends Fight {

    private enum Phase { WAITING, FIGHTING, WON }

    private static final int SECONDS_BETWEEN_WAVES = 5;
    private static final int SECONDS_UNTIL_GLOWING = 30;
    private static final int SECONDS_TO_LEAVE = 30;
    private static final int SECONDS_PER_ABILITY = 7;
    private static final int SECONDS_PER_ABILITY_WHEN_HURT = 4;
    private static final int MOST_HELPERS = 6;

    final UUID id;
    final UUID owner;
    final String ownerName;
    final Feat feat;
    final ArenaBlueprint blueprint;

    private final Unlocks unlocks;
    private final ArenaTheme theme;
    /** Only the Builder's arena has this. */
    private final Siege siege;
    private final int secondsBetweenWaves;

    private Phase phase = Phase.WAITING;
    private Mob boss;
    private double bossHealth;
    private int wave;
    private int waveSize;
    private int waveSeconds;
    private int countdown;
    private int secondsToAbility;
    private boolean useFirstAbility;

    Arena(Plugin plugin, GameManager gameManager, Unlocks unlocks, BuildingWand wand, UUID id, UUID owner, String ownerName, Feat feat, Block center, BlockFace door) {
        super(plugin, gameManager);
        this.unlocks = unlocks;
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName;
        this.feat = feat;
        this.theme = ArenaTheme.of(feat);
        this.blueprint = new ArenaBlueprint(center, door, theme.look());
        this.siege = theme == ArenaTheme.BUILDER ? new Siege(this, wand) : null;
        this.secondsBetweenWaves = siege == null ? SECONDS_BETWEEN_WAVES : Siege.SECONDS_BETWEEN_WAVES;
    }

    Siege siege() {
        return siege;
    }

    @Override
    public Ground ground() {
        return blueprint;
    }

    @Override
    public boolean isFighting() {
        return phase == Phase.FIGHTING;
    }

    @Override
    protected World world() {
        return blueprint.center().getWorld();
    }

    // ---------------------------------------------------------------- Starting and ending

    /** Called when someone clicks the altar. */
    void tryToStart(Player player) {
        if (phase != Phase.WAITING) return;
        List<Player> inside = world().getPlayers().stream().filter(gameManager::isPlaying)
            .filter(other -> !gameManager.isFighting(other) && blueprint.isInRoom(other.getLocation())).toList(); // Someone could be on a treasure hunt
        if (inside.stream().noneMatch(other -> other.getUniqueId().equals(owner))) {
            player.sendMessage(Component.text("This is " + ownerName + "'s challenge, so they have to be here too.", NamedTextColor.RED));
            return;
        }

        phase = Phase.FIGHTING;
        wave = 0;
        countdown = secondsBetweenWaves;
        addFighters(inside);
        for (Player fighter : inside) {
            fighter.showTitle(Title.title(Component.text(theme.boss().name(), NamedTextColor.DARK_RED), Component.text(theme.waves() + " waves, and then the boss", NamedTextColor.RED)));
            fighter.playSound(fighter.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.2f);
            if (siege != null) siege.lend(fighter);
        }
        // Anything that got in earlier isn't part of this
        for (Enemy enemy : world().getEntitiesByClass(Enemy.class)) {
            if (blueprint.contains(enemy.getLocation())) enemy.remove();
        }
        blueprint.closeDoor();
        tellFighters(Component.text("The door slams shut. If you die in here you only lose the challenge, not the run.", NamedTextColor.GOLD));
        updateBar();
    }

    /** Ends the fight, whatever the outcome, and leaves the arena ready for another one. */
    private void endFight(Phase next) {
        phase = next;
        clearFight();
        boss = null;
        if (siege != null) siege.cleanUp();
        blueprint.openDoor();
    }

    Location exit() {
        return blueprint.exit();
    }

    private void win() {
        Location reward = boss.getLocation();
        List<Player> winners = onlineFighters();
        Set<UUID> everyone = new HashSet<>(tookPart);
        endFight(Phase.WON);
        countdown = SECONDS_TO_LEAVE;

        world().dropItem(reward, new ItemStack(Material.DIAMOND, 4));
        world().dropItem(reward, new ItemStack(Material.GOLDEN_APPLE, 2));
        for (Player winner : winners) {
            winner.giveExp(200);
            winner.sendMessage(Component.text(theme.boss().name() + " is defeated! The arena disappears in " + SECONDS_TO_LEAVE + " seconds.", NamedTextColor.GREEN));
        }
        unlocks.unlock(owner, ownerName, feat);
        for (UUID helper : everyone) {
            // Friends only get the role if they've done the feat as well
            Player player = Bukkit.getPlayer(helper);
            if (player != null && unlocks.isReady(helper, feat)) unlocks.unlock(helper, player.getName(), feat);
        }
    }

    @Override
    protected void onNobodyLeft() {
        endFight(Phase.WAITING);
    }

    @Override
    protected void onOut(Player player) {
        if (siege != null) siege.takeBack(player);
    }

    @Override
    protected String consolation(boolean over) {
        return over ? "Go back in whenever you want to try again." : "Your team is still fighting!";
    }

    /** Stops the fight because the arena or the whole world is about to go. */
    void shutDown() {
        if (phase == Phase.FIGHTING) endFight(Phase.WAITING);
    }

    // ---------------------------------------------------------------- Every second

    /** Returns false once the arena has done its job and can go. */
    boolean everySecond() {
        switch (phase) {
            case WAITING -> {
                for (Player player : world().getPlayers()) {
                    if (gameManager.isPlaying(player) && blueprint.isInRoom(player.getLocation())) {
                        player.sendActionBar(Component.text("Right-click the altar in the middle to fight " + theme.boss().name(), NamedTextColor.GOLD));
                    }
                }
            }
            case FIGHTING -> fight();
            case WON -> {
                return --countdown > 0;
            }
        }
        return true;
    }

    private void fight() {
        removeWhoLeft();
        if (phase != Phase.FIGHTING) return;
        checkMonsters();

        if (boss != null) {
            if (!boss.isValid()) spawnBoss(bossHealth); // It can't have died, because then the fight would be over
            bossHealth = boss.getHealth();
            if (siege != null) siege.refill(onlineFighters());
            if (siege == null || !siege.isBusy()) useAbilities();
        } else if (monsters.isEmpty()) {
            if (siege != null && wave > 0 && countdown == secondsBetweenWaves) siege.supply(onlineFighters());
            if (--countdown <= 0) startWave();
        } else {
            if (++waveSeconds == SECONDS_UNTIL_GLOWING) monsters.forEach(monster -> monster.setGlowing(true)); // So that nobody has to look for the last one
            if (siege != null) siege.everySecond(List.copyOf(monsters), waveSeconds);
        }
        updateBar();
    }

    private void updateBar() {
        if (boss != null) {
            bar.name(Component.text(theme.boss().name(), NamedTextColor.RED));
            bar.progress((float) Math.clamp(boss.getHealth() / boss.getAttribute(Attribute.MAX_HEALTH).getValue(), 0, 1));
        } else if (monsters.isEmpty()) {
            bar.name(Component.text((wave == theme.waves() ? theme.boss().name() + " is coming" : "Wave " + (wave + 1) + " of " + theme.waves() + " is coming")
                + (siege == null ? "" : " in " + countdown), NamedTextColor.YELLOW));
            bar.progress(1);
        } else {
            bar.name(Component.text("Wave " + wave + " of " + theme.waves() + ": " + monsters.size() + " left", NamedTextColor.YELLOW));
            bar.progress((float) Math.clamp((double) monsters.size() / waveSize, 0, 1));
        }
    }

    // ---------------------------------------------------------------- Monsters

    private void startWave() {
        countdown = secondsBetweenWaves;
        waveSeconds = 0;
        if (wave == theme.waves()) {
            spawnBoss(0);
            return;
        }
        wave++;
        waveSize = ArenaTheme.countIn(wave, tookPart.size());
        List<EntityType> types = theme.monstersIn(wave);
        for (int i = 0; i < waveSize; i++) {
            // Each wave of the siege brings something new that the walls have to deal with
            EntityType type = siege != null && i == 0 ? types.getLast() : types.get(ThreadLocalRandom.current().nextInt(types.size()));
            spawn(type, findSpawn());
        }
        world().playSound(blueprint.center().getLocation(), Sound.EVENT_RAID_HORN, 2.0f, 1.0f);
    }

    @Override
    protected void summonHelpers() {
        for (int i = 0; i <= tookPart.size() && monsters.size() <= MOST_HELPERS; i++) { // The boss is one of them
            spawn(theme.monstersIn(1).getFirst(), findSpawn());
        }
    }

    /** Starts with full health if the health is 0. */
    private void spawnBoss(double health) {
        ArenaTheme.Boss type = theme.boss();
        boolean first = health <= 0;
        double maxHealth = theme.bossHealth(tookPart.size());
        boss = spawn(type.type(), findSpawn());
        promote(boss, type.name(), maxHealth, type.damage(), type.speed(), type.size());
        if (siege != null) siege.onBossSpawn();
        if (!first) boss.setHealth(Math.min(health, maxHealth));
        bossHealth = boss.getHealth();
        secondsToAbility = SECONDS_PER_ABILITY;

        if (!first) return;
        for (Player player : onlineFighters()) {
            player.showTitle(Title.title(Component.text(type.name(), NamedTextColor.DARK_RED), isProjectileProof(boss)
                ? Component.text("Arrows bounce right off", NamedTextColor.RED)
                : siege != null ? Component.text("Make it run into a wall that's 2 blocks thick", NamedTextColor.RED) : Component.empty()));
        }
        world().playSound(boss.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 1.2f);
    }

    /** The Warlord has to be fought up close, like a Barbarian would. */
    @Override
    protected boolean isProjectileProof(LivingEntity mob) {
        return feat == Feat.BARBARIAN && mob.equals(boss);
    }

    @Override
    void onHurt(LivingEntity mob, EntityDamageEvent event) {
        if (siege != null && mob.equals(boss)) siege.onBossHurt(mob, event);
    }

    private void useAbilities() {
        if (--secondsToAbility > 0) return;
        boolean hurt = boss.getHealth() < boss.getAttribute(Attribute.MAX_HEALTH).getValue() / 2;
        secondsToAbility = hurt ? SECONDS_PER_ABILITY_WHEN_HURT : SECONDS_PER_ABILITY;
        Player target = boss.getTarget() instanceof Player player ? player : pickFighter();
        if (target == null) return;
        useFirstAbility = !useFirstAbility;
        (useFirstAbility ? theme.boss().first() : theme.boss().second()).use(this, boss, target);
    }

    @Override
    public void onMonsterDeath(LivingEntity monster) {
        super.onMonsterDeath(monster);
        if (monster.equals(boss) && phase == Phase.FIGHTING) {
            // Not in the middle of the event, because this removes the other monsters
            later(1, () -> {
                if (phase == Phase.FIGHTING) win();
            });
        }
    }

    void duringFight(int ticks, Runnable action) {
        duringFight(boss, ticks, action);
    }

    // ---------------------------------------------------------------- Taking it down

    /** Gets everything out that shouldn't disappear along with the arena. */
    void empty() {
        shutDown();
        rescueBelongings();
    }
}
