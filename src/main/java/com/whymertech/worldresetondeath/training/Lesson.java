package com.whymertech.worldresetondeath.training;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BlockVector;

/** A few small tasks in the yard that show what's special about a role, one after the other. */
final class Lesson {

    /** Whether something that happened is what they were supposed to do. It can be an event, a skill, or {@link #TICK}. */
    interface Check {
        boolean counts(Lesson lesson, Object deed);
    }

    /**
     * @param times how often it has to be done
     * @param setup puts what's needed there, or null
     * @param monster the kind that always has to be there while this goes on, or null
     */
    record Task(String text, int times, Check check, Consumer<Lesson> setup, EntityType monster) {

        static Task of(String text, int times, Check check) {
            return new Task(text, times, check, null, null);
        }

        Task with(Consumer<Lesson> setup) {
            return new Task(text, times, check, setup, monster);
        }

        Task against(EntityType monster) {
            return new Task(text, times, check, setup, monster);
        }
    }

    /** Happens 4 times each second. */
    static final Object TICK = new Object();
    private static final int TICKS_BEFORE_NEXT = 30;

    final Practice practice;
    final Player player;
    private final List<Task> tasks;
    private final BossBar bar = BossBar.bossBar(Component.empty(), 0, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
    private final List<Mob> monsters = new ArrayList<>();
    /** For tasks that have to remember something. Starts empty with each of them. */
    final Set<Object> notes = new HashSet<>();
    private int current = -1;
    private int count;
    private int goOnAt;

    Lesson(Practice practice, List<Task> tasks) {
        this.practice = practice;
        this.player = practice.player;
        this.tasks = tasks;
        player.showBossBar(bar);
        next();
    }

    Yard yard() {
        return (Yard) practice.area;
    }

    private Task task() {
        return tasks.get(current);
    }

    private void next() {
        removeMonsters();
        current++;
        count = 0;
        goOnAt = 0;
        notes.clear();
        if (task().setup() != null) task().setup().accept(this);
        show();
    }

    private void show() {
        String progress = task().times() == 1 ? "" : " (" + Math.min(count, task().times()) + " of " + task().times() + ")";
        bar.name(Component.text(current + 1 + " of " + tasks.size() + ": ", NamedTextColor.GOLD).append(Component.text(task().text() + progress, NamedTextColor.YELLOW)));
        bar.progress(Math.min(1, (current + (float) count / task().times()) / tasks.size()));
    }

    /** Returns true once all tasks are done. */
    boolean tell(Object deed) {
        if (goOnAt > 0) {
            // A moment to see what they've done
            if (deed != TICK || Bukkit.getCurrentTick() < goOnAt) return false;
            if (current == tasks.size() - 1) return true;
            next();
            return false;
        }
        if (deed == TICK) keepMonster();
        int before = count;
        if (task().check().counts(this, deed)) count++;
        if (count == before) return false;
        show();
        if (count < task().times()) return false;
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1, 1.5f);
        bar.name(Component.text("Done: ", NamedTextColor.GREEN).append(Component.text(task().text(), NamedTextColor.GRAY)));
        goOnAt = Bukkit.getCurrentTick() + TICKS_BEFORE_NEXT;
        return false;
    }

    /** For tasks that are about an amount instead of a number of times. */
    void setCount(int count) {
        this.count = count;
    }

    int count() {
        return count;
    }

    void stop() {
        player.hideBossBar(bar);
        removeMonsters();
    }

    // ---------------------------------------------------------------- Setting things up

    private void keepMonster() {
        if (task().monster() == null) return;
        monsters.removeIf(monster -> !monster.isValid());
        if (monsters.isEmpty()) call(task().monster(), Yard.MONSTERS, 1);
    }

    private void removeMonsters() {
        monsters.forEach(Mob::remove);
        monsters.clear();
    }

    /** They disappear with the next task. */
    void call(EntityType type, BlockVector place, int amount) {
        for (int i = 0; i < amount; i++) monsters.add(yard().spawn(type, place, amount == 1 ? 0.5 : 3));
    }

    /** Only if they don't have that many. */
    void give(Material type, int amount) {
        int has = Arrays.stream(player.getInventory().getContents()).filter(item -> item != null && item.getType() == type).mapToInt(ItemStack::getAmount).sum();
        if (has < amount) player.getInventory().addItem(new ItemStack(type, amount - has));
    }

    /** Without healing on its own, because then it wouldn't be clear what helped. */
    void hurt(double part, int food) {
        player.setHealth(Math.min(player.getHealth(), player.getAttribute(Attribute.MAX_HEALTH).getValue() * part));
        player.setFoodLevel(Math.min(player.getFoodLevel(), food));
        player.setSaturation(0);
    }
}
