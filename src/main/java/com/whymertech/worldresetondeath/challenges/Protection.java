package com.whymertech.worldresetondeath.challenges;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.event.world.StructureGrowEvent;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.building.LentItems;

/** Keeps arenas and trials the way they were built. */
public class Protection implements Listener {

    private final GameManager gameManager;
    private final List<Ground> grounds = new ArrayList<>();
    private Predicate<Block> others = block -> false;

    public Protection(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public void add(Ground ground) {
        grounds.add(ground);
    }

    /** Blocks that nobody may change either, although they aren't part of how a place was built. */
    public void alsoProtect(Predicate<Block> blocks) {
        others = blocks;
    }

    public void remove(Ground ground) {
        grounds.remove(ground);
    }

    /** Whether this block is in one of them, and goes when that goes. */
    public boolean contains(Block block) {
        return !grounds.isEmpty() && groundAt(block.getLocation()) != null;
    }

    /** Whether the middle of one is this close, not counting height. */
    public boolean isNear(Location spot, double distance) {
        return grounds.stream().map(Ground::center).filter(center -> center.getWorld().equals(spot.getWorld()))
            .anyMatch(center -> Math.hypot(center.getX() - spot.getX(), center.getZ() - spot.getZ()) < distance);
    }

    private Ground groundAt(Location location) {
        for (Ground ground : grounds) {
            if (ground.contains(location)) return ground;
        }
        return null;
    }

    private boolean isProtected(Block block) {
        Ground ground = grounds.isEmpty() ? null : groundAt(block.getLocation());
        return ground != null && (!ground.allowsBuilding() || ground.isOwnBlock(block) || others.test(block));
    }

    private void protect(Block block, Cancellable event) {
        if (isProtected(block)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!isProtected(event.getBlock())) return;
        event.setCancelled(true);
        event.getPlayer().sendActionBar(Component.text("You can only break blocks you placed yourself in here", NamedTextColor.RED));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        protect(event.getBlock(), event);
        // What's borrowed can't be used anywhere else
        if (LentItems.isLent(event.getItemInHand()) && !(gameManager.isFighting(event.getPlayer()) && contains(event.getBlock()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEmptyBucket(PlayerBucketEmptyEvent event) {
        protect(event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFillBucket(PlayerBucketFillEvent event) {
        protect(event.getBlock(), event);
    }

    /** For example an axe on stripped wood, an enderman, or a ravager running into something. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent event) {
        protect(event.getBlock(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        protect(event.getBlock(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) {
        protect(event.getBlock(), event);
    }

    /** Water from outside would wash things away, and stay when it's gone. */
    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (!grounds.isEmpty() && groundAt(event.getBlock().getLocation()) != groundAt(event.getToBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        shield(event.getLocation(), event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent event) {
        shield(event.getBlock().getLocation(), event.blockList());
    }

    /** What happens in there stays in there, so an explosion can't reach the land around it either. */
    private void shield(Location source, List<Block> blocks) {
        if (grounds.isEmpty()) return;
        Ground inside = groundAt(source);
        blocks.removeIf(block -> isProtected(block) || inside != null && !inside.contains(block));
    }

    @EventHandler(ignoreCancelled = true)
    public void onPush(BlockPistonExtendEvent event) {
        stopPiston(event.getBlocks(), event.getDirection(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPull(BlockPistonRetractEvent event) {
        stopPiston(event.getBlocks(), event.getDirection(), event);
    }

    private void stopPiston(List<Block> blocks, BlockFace direction, Cancellable event) {
        if (!grounds.isEmpty() && blocks.stream().anyMatch(block -> isProtected(block) || isProtected(block.getRelative(direction)))) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPortal(PortalCreateEvent event) {
        if (!grounds.isEmpty() && event.getBlocks().stream().anyMatch(state -> groundAt(state.getLocation()) != null)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onGrow(StructureGrowEvent event) {
        if (!grounds.isEmpty()) event.getBlocks().removeIf(state -> isProtected(state.getBlock()));
    }
}
