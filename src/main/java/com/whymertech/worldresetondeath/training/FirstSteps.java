package com.whymertech.worldresetondeath.training;

import com.whymertech.worldresetondeath.HomeBase;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.util.BlockVector;

/** A few minutes that show a whole run to someone new: pick a role, win a trial, bring someone back, find the objective. */
final class FirstSteps extends Area {

    private enum Step {
        ROLE("Pick a role: right-click one of the three blocks"),
        WALK("Hold the compass, and follow it to the trial"),
        ALTAR("Right-click the lodestone to start the trial"),
        FIGHT("Beat the monsters"),
        REVIVE("Get a potion from the chest, and throw it at Sam's zombie"),
        FIND("Go on, and right-click the objective to take it"),
        BRING("Take it to the ender chest"),
        DONE("That's how we win!");

        private final String text;

        Step(String text) {
            this.text = text;
        }
    }

    private static final int WIDTH = 21;
    private static final int LENGTH = 84;
    static final Spot START = new Spot(Scene.FIRST_STEPS, 10, 1, 3, Spot.SOUTH);
    private static final Spot BEFORE_TRIAL = new Spot(Scene.FIRST_STEPS, 10, 1, 38, Spot.SOUTH);
    private static final Spot BEFORE_OBJECTIVE = new Spot(Scene.FIRST_STEPS, 10, 1, 64, Spot.SOUTH);

    private static final int FIRST_GATE = 14;
    private static final int SECOND_GATE = 61;
    private static final Map<String, BlockVector> ROLES = Map.of("Adventurer", new BlockVector(5, 1, 11), "Archer", new BlockVector(10, 1, 11), "Farmer", new BlockVector(15, 1, 11));
    private static final BlockVector ALTAR = new BlockVector(10, 1, 48);
    private static final BlockVector SAM = new BlockVector(14, 1, 45);
    private static final BlockVector CHEST = new BlockVector(6, 1, 45);
    private static final BlockVector PEDESTAL = new BlockVector(10, 1, 70);
    private static final BlockVector ENDER_CHEST = new BlockVector(10, 1, 79);
    private static final Material OBJECTIVE = Material.HEAVY_CORE;
    private static final int MONSTERS = 3;
    private static final double MONSTER_HEALTH = 10;
    private static final int POTIONS = 5;
    private static final int SECONDS_AFTERWARDS = 8;

    private static final Blueprint BLUEPRINT = draw();

    private final BossBar bar = BossBar.bossBar(Component.empty(), 0, BossBar.Color.GREEN, BossBar.Overlay.NOTCHED_6);
    /** Whoever has picked a role. The others can still do that. */
    private final Set<UUID> ready = new HashSet<>();
    private final List<Mob> attackers = new ArrayList<>();
    private Step step = Step.ROLE;
    private Mannequin sam;
    private Zombie zombie;
    private int secondsDone;

    FirstSteps(TrainingRoom room) {
        super(room, Scene.FIRST_STEPS);
    }

    @Override
    Blueprint blueprint() {
        return BLUEPRINT;
    }

    /** Whoever falls behind doesn't have to do everything again. */
    @Override
    Spot start() {
        if (step.compareTo(Step.ALTAR) < 0) return START;
        return step.compareTo(Step.FIND) < 0 ? BEFORE_TRIAL : BEFORE_OBJECTIVE;
    }

    @Override
    boolean hasPanel() {
        return false;
    }

    // ---------------------------------------------------------------- Setting it up

    @Override
    void furnish() {
        ROLES.forEach((role, place) -> label(place, 0, 1.5, role, NamedTextColor.GREEN));
        label(new BlockVector(10, 1, 9), 0, 3, "Everyone is good at something. This is your role", NamedTextColor.YELLOW);
        label(new BlockVector(10, 1, 24), 0, 2.5, "Trials are near spawn. A compass shows the way", NamedTextColor.YELLOW);
        label(ALTAR, 0, 2.5, "Win a trial, and everyone gets a relic for all runs in this world", NamedTextColor.YELLOW);
        label(new BlockVector(10, 1, 66), 0, 3, "Every run has an objective. Find it, and we win", NamedTextColor.YELLOW);
        label(ENDER_CHEST, 0, 1.6, "Bring it here", NamedTextColor.YELLOW);
        begin();
    }

    private void begin() {
        ready.clear();
        attackers.clear();
        secondsDone = 0;
        gate(FIRST_GATE, true);
        gate(SECOND_GATE, true);
        at(PEDESTAL).getRelative(0, 1, 0).setType(OBJECTIVE, false);
        if (zombie != null) zombie.remove();
        zombie = null;
        putSam();
        show(Step.ROLE);
    }

    private void putSam() {
        if (sam != null) sam.remove();
        sam = StandIn.create(standOn(SAM, Spot.NORTH), "Sam");
    }

    private void gate(int z, boolean closed) {
        for (int x = 9; x <= 11; x++) {
            for (int y = 1; y <= 3; y++) at(x, y, z).setType(closed ? Material.IRON_BARS : Material.AIR, true);
        }
    }

    @Override
    void onRemove() {
        room.practices().forEach(practice -> practice.player.hideBossBar(bar));
        ready.clear();
        attackers.clear();
        sam = null;
        zombie = null;
        step = Step.ROLE;
    }

    @Override
    boolean isFurniture(Entity entity) {
        return super.isFurniture(entity) || entity.equals(zombie);
    }

    // ---------------------------------------------------------------- One step after another

    private void show(Step next) {
        step = next;
        bar.name(Component.text(step.text, NamedTextColor.GREEN));
        bar.progress((float) step.ordinal() / Step.DONE.ordinal());
        for (Player player : playersInside()) {
            if (step != Step.ROLE) player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1, 1.2f);
        }
    }

    @Override
    void onArrive(Practice practice) {
        // What's left from the last time, if everyone had gone
        if (step != Step.ROLE && playersInside().size() == 1) {
            removeMonsters();
            begin();
            practice.player.teleport(startLocation());
        }
        practice.player.showBossBar(bar);
        practice.player.sendMessage(Component.text("This is a whole run in 5 minutes. What to do next is at the top of your screen.", NamedTextColor.YELLOW));
    }

    @Override
    void onLeave(Practice practice) {
        practice.player.hideBossBar(bar);
    }

    @Override
    boolean onClick(Practice practice, Block block) {
        Player player = practice.player;
        for (Map.Entry<String, BlockVector> role : ROLES.entrySet()) {
            Block table = at(role.getValue());
            if (!block.equals(table)) continue;
            pick(practice, role.getKey());
            return true;
        }
        if (block.equals(at(ALTAR))) {
            if (step == Step.WALK || step == Step.ALTAR) startFight();
            return true;
        }
        if (block.equals(at(PEDESTAL).getRelative(0, 1, 0)) && step == Step.FIND) {
            block.setType(Material.AIR, false);
            player.getInventory().addItem(new ItemStack(OBJECTIVE));
            tellAll(Component.text(player.getName() + " has the objective! ", NamedTextColor.GOLD).append(Component.text("In a run, we need something else each time.", NamedTextColor.GRAY)));
            show(Step.BRING);
            return true;
        }
        if (block.equals(at(ENDER_CHEST))) {
            if (step == Step.BRING) win(player);
            return true;
        }
        return false;
    }

    private void pick(Practice practice, String role) {
        room.training.changeRole(practice.player, role);
        ready.add(practice.player.getUniqueId());
        if (step != Step.ROLE) giveCompass(practice.player);
        else if (ready.containsAll(playersInside().stream().map(Player::getUniqueId).toList())) {
            gate(FIRST_GATE, false);
            playersInside().forEach(this::giveCompass);
            show(Step.WALK);
        } else tellAll(Component.text(practice.player.getName() + " is ready. Everyone has to pick a role.", NamedTextColor.YELLOW));
    }

    private void giveCompass(Player player) {
        ItemStack compass = new ItemStack(Material.COMPASS);
        compass.editMeta(CompassMeta.class, meta -> {
            meta.setLodestone(at(ALTAR).getLocation());
            meta.setLodestoneTracked(false);
            meta.displayName(Component.text("To the trial", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        });
        player.getInventory().addItem(compass);
    }

    private void startFight() {
        show(Step.FIGHT);
        world().playSound(standOn(ALTAR, 0), Sound.EVENT_RAID_HORN, 1, 1.2f);
        for (int i = 0; i < MONSTERS; i++) {
            Zombie monster = (Zombie) spawn(EntityType.ZOMBIE, new BlockVector(5 + 5 * i, 1, 56), 1);
            monster.setAdult();
            monster.getAttribute(Attribute.MAX_HEALTH).setBaseValue(MONSTER_HEALTH);
            monster.setHealth(MONSTER_HEALTH);
            attackers.add(monster);
        }
    }

    /** Just when it seems to be over. */
    private void loseSam() {
        Location place = sam == null || !sam.isValid() ? standOn(SAM, Spot.NORTH) : sam.getLocation();
        if (sam != null) sam.remove();
        sam = null;
        world().playSound(place, Sound.ENTITY_PLAYER_DEATH, 1, 1);
        putZombie();
        tellAll(Component.text("We've won the trial, but Sam is dead! ", NamedTextColor.RED)
            .append(Component.text("Dead players leave a zombie with their name. A splash potion of Weakness brings them back. Don't hit it!", NamedTextColor.YELLOW)));
        fillChest();
        show(Step.REVIVE);
    }

    private void putZombie() {
        zombie = world().spawn(standOn(SAM, Spot.NORTH), Zombie.class, false, spawned -> {
            spawned.setAdult();
            spawned.setAware(false);
            spawned.setRemoveWhenFarAway(false);
            spawned.customName(Component.text("Sam"));
            spawned.setCustomNameVisible(true);
        });
    }

    private void fillChest() {
        if (at(CHEST).getState(false) instanceof Container chest) chest.getInventory().setContents(HomeBase.createPotions(POTIONS));
    }

    @Override
    void onWeakened(Zombie weak) {
        if (step != Step.REVIVE || !weak.equals(zombie)) return;
        zombie.remove();
        zombie = null;
        putSam();
        world().playSound(sam.getLocation(), Sound.ENTITY_ZOMBIE_VILLAGER_CONVERTED, 1, 1);
        world().spawnParticle(Particle.HAPPY_VILLAGER, sam.getLocation().add(0, 1, 0), 20, 0.4, 0.8, 0.4);
        tellAll(Component.text("<Sam> Thanks! I thought that was it.", NamedTextColor.GREEN));
        gate(SECOND_GATE, false);
        show(Step.FIND);
    }

    private void win(Player winner) {
        winner.getInventory().remove(OBJECTIVE);
        show(Step.DONE);
        secondsDone = 0;
        for (Player player : playersInside()) {
            player.showTitle(Title.title(Component.text("That's how we win!", NamedTextColor.GOLD), Component.text("Now you know how a run goes", NamedTextColor.YELLOW)));
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1, 1);
        }
    }

    @Override
    void everySecond() {
        switch (step) {
            case WALK -> {
                if (playersInside().stream().anyMatch(player -> player.getLocation().distance(standOn(ALTAR, 0)) < 8)) show(Step.ALTAR);
            }
            case FIGHT -> {
                attackers.removeIf(monster -> !monster.isValid());
                if (attackers.isEmpty()) loseSam();
            }
            case REVIVE -> {
                if (zombie == null || !zombie.isValid()) {
                    putZombie();
                    tellAll(Component.text("That was Sam's zombie! In a run, we would have lost now. Try again.", NamedTextColor.RED));
                }
                if (at(CHEST).getState(false) instanceof Container chest && chest.getInventory().isEmpty()) fillChest();
            }
            case BRING -> {
                // Whoever had it may have left
                if (playersInside().stream().anyMatch(player -> player.getInventory().contains(OBJECTIVE) || player.getItemOnCursor().getType() == OBJECTIVE)) return;
                at(PEDESTAL).getRelative(0, 1, 0).setType(OBJECTIVE, false);
                show(Step.FIND);
            }
            case DONE -> {
                world().spawnParticle(Particle.FIREWORK, standOn(ENDER_CHEST, 0).add(0, 2, 0), 30, 1, 1, 1, 0.1);
                if (++secondsDone < SECONDS_AFTERWARDS) return;
                playersInside().forEach(player -> {
                    player.sendMessage(Component.text("You're ready for a real run! Or talk to The Coach to find out which role suits you.", NamedTextColor.GOLD));
                    Bukkit.getScheduler().runTask(room.plugin, () -> {
                        if (room.training.isIn(player)) room.training.leaveToCoach(player);
                    });
                });
            }
            default -> {}
        }
    }

    // ---------------------------------------------------------------- Drawing it

    private static Blueprint draw() {
        Blueprint blueprint = new Blueprint(new BlockVector(-1, -3, -1), new BlockVector(WIDTH, 14, LENGTH));
        blueprint.box(-1, -3, -1, WIDTH, -3, LENGTH, Material.BEDROCK);
        blueprint.box(0, -2, 0, WIDTH - 1, -1, LENGTH - 1, Material.DIRT);
        blueprint.box(0, 0, 0, WIDTH - 1, 0, LENGTH - 1, Material.GRASS_BLOCK);
        blueprint.walls(4, Material.STONE_BRICKS);
        // Three parts, with a gate between them that opens later
        for (int z : new int[] {FIRST_GATE, SECOND_GATE}) {
            blueprint.box(0, 1, z, WIDTH - 1, 4, z, Material.STONE_BRICKS);
            blueprint.box(0, 5, z, WIDTH - 1, 13, z, Material.BARRIER);
            blueprint.box(9, 1, z, 11, 3, z, Material.IRON_BARS);
        }
        ROLES.forEach((role, place) -> {
            blueprint.set(place.getBlockX(), 1, place.getBlockZ(), role.equals("Adventurer") ? Material.SMITHING_TABLE : role.equals("Archer") ? Material.FLETCHING_TABLE : Material.COMPOSTER);
        });
        // Hedges, so that the compass is of use
        blueprint.box(0, 1, 20, 14, 3, 20, Material.OAK_LEAVES);
        blueprint.box(6, 1, 26, WIDTH - 1, 3, 26, Material.OAK_LEAVES);
        blueprint.box(0, 1, 32, 14, 3, 32, Material.OAK_LEAVES);
        // The trial
        blueprint.box(3, 0, 42, WIDTH - 4, 0, 58, Material.POLISHED_ANDESITE);
        for (int x : new int[] {3, WIDTH - 4}) {
            for (int z : new int[] {42, 50, 58}) {
                blueprint.box(x, 1, z, x, 3, z, Material.STONE_BRICKS);
                blueprint.set(x, 4, z, Material.LANTERN);
            }
        }
        blueprint.set(ALTAR.getBlockX(), 1, ALTAR.getBlockZ(), Material.LODESTONE);
        blueprint.set(CHEST.getBlockX(), 1, CHEST.getBlockZ(), "chest[facing=north]");
        // The objective
        blueprint.box(8, 0, 68, 12, 0, 72, Material.POLISHED_DEEPSLATE);
        blueprint.set(PEDESTAL.getBlockX(), 1, PEDESTAL.getBlockZ(), Material.CHISELED_DEEPSLATE);
        blueprint.set(PEDESTAL.getBlockX(), 2, PEDESTAL.getBlockZ(), OBJECTIVE);
        blueprint.set(ENDER_CHEST.getBlockX(), 1, ENDER_CHEST.getBlockZ(), "ender_chest[facing=north]");
        return blueprint;
    }
}
