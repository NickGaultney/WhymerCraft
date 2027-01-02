package com.whymertech.worldresetondeath;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.stream.Collectors;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

/** Picks new {@link Augment}s every morning and tells players about them. */
public class Augments {

    public static final int MAX_PER_DAY = 3;

    /** What Augment.ONE_OF_A_KIND can pick from. */
    private static final List<EntityType> KINDS = List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER,
        EntityType.CAVE_SPIDER, EntityType.HUSK, EntityType.STRAY, EntityType.BOGGED, EntityType.WITCH, EntityType.VINDICATOR,
        EntityType.PILLAGER, EntityType.BLAZE, EntityType.SILVERFISH);

    private static final List<EntityType> BABY_KINDS = List.of(EntityType.ZOMBIE, EntityType.HUSK, EntityType.ZOMBIE_VILLAGER);

    private final GameManager gameManager;
    private final AugmentEffects effects;

    private List<Augment> current = List.of();
    private int currentGame = -1;
    private int currentDay = -1;

    public Augments(GameManager gameManager) {
        this.gameManager = gameManager;
        this.effects = new AugmentEffects(gameManager, this);
    }

    public void start(Plugin plugin) {
        effects.start(plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            update();
            effects.everySecond();
        }, 1, 20);
    }

    /** Today's augments. Empty if they're turned off, or during a {@link Handicap#CALM} start. */
    public List<Augment> getCurrent() {
        return current;
    }

    public boolean has(Augment augment) {
        return current.contains(augment) || gameManager.getCurses().stream().anyMatch(curse -> curse.augment() == augment);
    }

    /** Switches to today's augments if they aren't active yet. */
    public void update() {
        if (!gameManager.isWorldReady()) return;

        int game = gameManager.getGameNumber();
        int day = gameManager.nightsPassed();
        boolean isNewDay = game != currentGame || day != currentDay;
        boolean isNewMorning = game == currentGame && day > currentDay;
        currentGame = game;
        currentDay = day;

        int perDay = gameManager.isActive(Handicap.CALM) ? 0 : gameManager.getAugmentsPerDay();
        boolean hasExtra = perDay > 0 && gameManager.hasExtraAugment(day);
        if (!isNewDay && current.size() == perDay + (hasExtra ? 1 : 0)) return;

        current = perDay == 0 ? List.of() : withoutCurses(pick(game, day, perDay), game, day);
        if (hasExtra) current = withOneMore(current, day == 0 ? List.of() : pick(game, day - 1, perDay), game, day);
        effects.applyToAllMobs();
        if (isNewMorning && !current.isEmpty()) {
            GameManager.gameWorlds().forEach(world -> world.getPlayers().forEach(this::announce));
        }
    }

    /**
     * The augments for one day of a run. They're drawn from a shuffled pile without putting them back, and never
     * include one from the day before. It's always the same for the same day, so restarting the server doesn't
     * change them.
     */
    public static List<Augment> pick(int game, int day, int perDay) {
        Random random = new Random(game * 7919L);
        List<Augment> pile = new ArrayList<>();
        List<Augment> today = List.of();

        for (int i = 0; i <= day; i++) {
            List<Augment> yesterday = today;
            today = draw(pile, yesterday, perDay, i == 0);
            if (today.size() < perDay) {
                pile = new ArrayList<>(List.of(Augment.values()));
                Collections.shuffle(pile, random);
                today = draw(pile, yesterday, perDay, i == 0);
            }
            pile.removeAll(today);
        }
        return today;
    }

    /** Swaps any that are already permanent for the rest of the run. */
    private List<Augment> withoutCurses(List<Augment> picked, int game, int day) {
        List<Augment> permanent = gameManager.getCurses().stream().map(Curse::augment).toList();
        List<Augment> others = new ArrayList<>(List.of(Augment.values()));
        others.removeAll(permanent);
        Collections.shuffle(others, new Random(game * 7919L + day));

        List<Augment> result = new ArrayList<>(picked);
        result.removeAll(permanent);
        for (Augment other : others) {
            if (result.size() == picked.size()) break;
            if (result.stream().allMatch(other::fitsWith)) result.add(other);
        }
        return List.copyOf(result);
    }

    /** On top of the usual ones, so that those stay the same. */
    private List<Augment> withOneMore(List<Augment> today, List<Augment> yesterday, int game, int day) {
        List<Augment> permanent = gameManager.getCurses().stream().map(Curse::augment).toList();
        List<Augment> others = new ArrayList<>(List.of(Augment.values()));
        others.removeAll(permanent);
        others.removeAll(today);
        others.removeAll(yesterday);
        Collections.shuffle(others, new Random(game * 7919L - day));
        List<Augment> result = new ArrayList<>(today);
        others.stream().filter(other -> today.stream().allMatch(other::fitsWith)).findFirst().ifPresent(result::add);
        return List.copyOf(result);
    }

    /** Brings every mob in line right away, after something changed in the middle of the day. */
    public void refresh() {
        effects.applyToAllMobs();
    }

    /** The first ones in the pile that can go together. */
    private static List<Augment> draw(List<Augment> pile, List<Augment> yesterday, int count, boolean isFirstDay) {
        List<Augment> drawn = new ArrayList<>();
        for (Augment augment : pile) {
            if (drawn.size() == count) break;
            if (yesterday.contains(augment) || (isFirstDay && !augment.canBeFirst())) continue;
            if (drawn.stream().allMatch(augment::fitsWith)) drawn.add(augment);
        }
        return drawn;
    }

    /** The monster for today's Augment.ONE_OF_A_KIND. */
    public EntityType todaysKind() {
        return KINDS.get(new Random(currentGame * 7919L + currentDay * 104729L).nextInt(KINDS.size()));
    }

    /** The only monsters that may spawn in the overworld today, or an empty list if all of them can. */
    public List<EntityType> onlyKinds() {
        if (has(Augment.CREEPERS_ONLY)) return List.of(EntityType.CREEPER);
        if (has(Augment.ONE_OF_A_KIND)) return List.of(todaysKind());
        if (has(Augment.BABY_BOOM)) return BABY_KINDS;
        return List.of();
    }

    /** What an augment does, including which monster it is for the one that has one. */
    public String describe(Augment augment) {
        if (augment != Augment.ONE_OF_A_KIND) return augment.description();
        return augment.description() + " " + todaysKind().getKey().getKey().replace('_', ' ').toLowerCase(Locale.ROOT) + ".";
    }

    private void announce(Player player) {
        boolean single = current.size() == 1;
        String names = current.stream().map(Augment::title).collect(Collectors.joining(" + "));
        player.showTitle(Title.title(
            Component.text(single ? names : "New augments", NamedTextColor.GOLD),
            Component.text(single ? describe(current.getFirst()) : names, NamedTextColor.YELLOW)));
        player.playSound(player.getLocation(), Sound.BLOCK_BELL_USE, 1.0f, 0.7f);
        describe(player);
    }

    /** Tells a player what today's augments are, if there are any. */
    public void describe(Player player) {
        update();
        for (Augment augment : current) {
            player.sendMessage(Component.text("Today's augment: " + augment.title() + ". ", NamedTextColor.GOLD)
                .append(Component.text(describe(augment), NamedTextColor.YELLOW)));
        }
        for (Curse curse : gameManager.getCurses()) {
            player.sendMessage(Component.text("Curse: " + curse.title() + ". ", NamedTextColor.DARK_RED)
                .append(Component.text(curse.description(), NamedTextColor.GRAY)));
        }
    }
}
