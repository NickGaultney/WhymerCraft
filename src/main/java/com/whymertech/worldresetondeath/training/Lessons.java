package com.whymertech.worldresetondeath.training;

import com.destroystokyo.paper.event.player.PlayerElytraBoostEvent;
import com.whymertech.worldresetondeath.roles.RoleCard;
import com.whymertech.worldresetondeath.roles.SkillEvent;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.SmithItemEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerPickupArrowEvent;

/** Starts lessons, and tells them what their players do. */
final class Lessons implements Listener {

    private static final int TICKS = 5;

    private final Training training;

    Lessons(Training training) {
        this.training = training;
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, training.plugin());
        Bukkit.getScheduler().runTaskTimer(training.plugin(), () -> Bukkit.getOnlinePlayers().forEach(player -> {
            Practice practice = training.practiceOf(player);
            if (practice == null) return;
            if (practice.lesson != null) tell(player, Lesson.TICK);
            else if (practice.wantsLesson && practice.area instanceof Yard && practice.area.isReady() && !ControlPanel.isOpenFor(player)) begin(practice);
        }), TICKS, TICKS);
    }

    void begin(Practice practice) {
        stop(practice);
        practice.wantsLesson = false;
        List<Lesson.Task> tasks = LessonPlans.of(practice.role.name());
        if (tasks != null) practice.lesson = new Lesson(practice, tasks);
    }

    void stop(Practice practice) {
        practice.wantsLesson = false;
        if (practice.lesson == null) return;
        practice.lesson.stop();
        practice.lesson = null;
    }

    private void tell(Player player, Object deed) {
        Practice practice = training.practiceOf(player);
        if (practice == null || practice.lesson == null) return;
        if (practice.lesson.tell(deed)) finish(practice);
    }

    private void finish(Practice practice) {
        stop(practice);
        practice.hasLearned = true;
        Player player = practice.player;
        player.showTitle(Title.title(Component.text("Well done!", NamedTextColor.GOLD), Component.text("Now try whatever you want", NamedTextColor.YELLOW)));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1, 1);
        RoleCard card = RoleCard.of(practice.role);
        if (card != null) player.sendMessage(card.describe());
    }

    // ---------------------------------------------------------------- What players do

    private void tellPlayerBehind(Entity entity, Object deed) {
        if (entity instanceof Player player) tell(player, deed);
        else if (entity instanceof Projectile projectile && projectile.getShooter() instanceof Player player) tell(player, deed);
    }

    @EventHandler
    public void onSkill(SkillEvent event) {
        tell(event.getPlayer(), event.getSkill());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        tellPlayerBehind(event.getDamager(), event);
        if (event.getEntity() instanceof Player player) tell(player, event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        if (event.getEntity().getKiller() != null) tell(event.getEntity().getKiller(), event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        tellPlayerBehind(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickUp(PlayerPickupArrowEvent event) {
        tell(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        // Both of these are clicks too, but they're told on their own
        if (!(event instanceof CraftItemEvent) && !(event instanceof SmithItemEvent) && event.getWhoClicked() instanceof Player player) tell(player, event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (event.getWhoClicked() instanceof Player player) tell(player, event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSmith(SmithItemEvent event) {
        if (event.getWhoClicked() instanceof Player player) tell(player, event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player) tell(player, event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        tell(event.getEnchanter(), event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        tell(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBoost(PlayerElytraBoostEvent event) {
        tell(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        tell(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        tell(event.getPlayer(), event);
    }
}
