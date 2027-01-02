package com.whymertech.worldresetondeath.building;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.roles.SkillEvent;

/** Something the wand is building right now, a few blocks at a time. */
class Build {

    /** A block that should be there once it's done. */
    record Target(Block block, BlockData data) {}

    /** A block the wand has placed, which can be undone. */
    record Placed(Block block, Material type, boolean lent) {}

    private static final int BLOCKS_PER_TICK = 2;
    private static final int TRIES_PER_TICK = 50;
    private static final double RANGE = 64;
    /**
     * Blocks that were taken for a blueprint but aren't placed yet. Saved with the player, not in a file of ours, so
     * that after a crash they can't have both the blocks they handed in and the ones they get back.
     */
    private static final NamespacedKey UNFINISHED = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "unfinished_build");

    private final GameManager gameManager;
    final Player player;
    private Deque<Target> todo;
    /** Ones that need another block to hold on to, which may still be coming. */
    private Deque<Target> later = new ArrayDeque<>();
    /** What was paid up front, or null if each block is taken when it's placed. */
    private final Map<Material, Integer> paid;
    private final boolean startedInFight;
    private final int gameNumber;
    private final List<Placed> placed = new ArrayList<>();
    private int placedInThisRound = 0;
    private int skipped = 0;

    Build(GameManager gameManager, Player player, List<Target> targets, Map<Material, Integer> paid) {
        this.gameManager = gameManager;
        this.player = player;
        this.todo = new ArrayDeque<>(targets);
        this.paid = paid;
        this.startedInFight = gameManager.isFighting(player);
        this.gameNumber = gameManager.getGameNumber();
        rememberPaid();
    }

    List<Placed> placed() {
        return placed;
    }

    /** Returns false once it's done. */
    boolean tick() {
        if (!gameManager.canUseAbilities(player) || gameManager.isFighting(player) != startedInFight) {
            finish(null);
            return false;
        }
        int before = placed.size();
        for (int tries = 0; tries < TRIES_PER_TICK && placed.size() - before < BLOCKS_PER_TICK; tries++) {
            if (todo.isEmpty()) {
                if (later.isEmpty() || placedInThisRound == 0) {
                    skipped += later.size();
                    finish(Component.text("Built " + placed.size() + (placed.size() == 1 ? " block." : " blocks.") + (skipped == 0 ? "" : " " + skipped + " didn't fit."), NamedTextColor.GREEN));
                    if (!placed.isEmpty()) SkillEvent.call(player, paid == null ? SkillEvent.Skill.BUILD_SHAPE : SkillEvent.Skill.BUILD_BLUEPRINT);
                    return false;
                }
                todo = later;
                later = new ArrayDeque<>();
                placedInThisRound = 0;
            }
            Target target = todo.peek();
            if (!target.block().getWorld().equals(player.getWorld()) || target.block().getLocation().distance(player.getLocation()) > RANGE) {
                finish(Component.text("You went too far away, so the building stopped.", NamedTextColor.RED));
                return false;
            }
            if (!place(todo.poll())) {
                int missing = 1 + todo.size() + later.size();
                finish(Component.text("You're out of " + BuildBlocks.nameOf(BuildBlocks.itemFor(target.data().getMaterial())) + ". " + missing + (missing == 1 ? " block is" : " blocks are") + " missing.", NamedTextColor.RED));
                return false;
            }
        }
        if (placed.size() > before) {
            rememberPaid();
            Block last = placed.getLast().block();
            last.getWorld().playSound(last.getLocation(), last.getBlockData().getSoundGroup().getPlaceSound(), SoundCategory.BLOCKS, 0.6f, 1.0f);
        }
        return true;
    }

    /** Returns false if there's nothing left to build with. Anything in the way is just skipped. */
    private boolean place(Target target) {
        Block block = target.block();
        BlockData data = target.data();
        Block other = BuildBlocks.otherHalf(block, data);
        if (!hasRoom(block) || other != null && !hasRoom(other)) {
            skipped++;
            return true;
        }
        if (!data.isSupported(block)) {
            later.add(target);
            return true;
        }

        Material type = BuildBlocks.itemFor(data.getMaterial());
        int cost = BuildBlocks.cost(data);
        ItemStack item = paid == null ? Supplies.take(player, type, cost) : new ItemStack(type, cost);
        if (item == null) return false;

        BlockState before = block.getState();
        BlockState otherBefore = other == null ? null : other.getState();
        block.setBlockData(data, false);
        if (other != null) other.setBlockData(BuildBlocks.dataOfOtherHalf(data), false);
        // Just like a block that's placed by hand, so that protection and everything that counts blocks still works
        if (!isAllowed(block, before, item) || other != null && !isAllowed(other, otherBefore, item)) {
            if (other != null) otherBefore.update(true, false);
            before.update(true, false);
            if (paid == null) Supplies.give(player, type, cost, LentItems.isLent(item));
            skipped++;
            return true;
        }
        if (other == null) {
            // Once more, but now with everything around it noticing
            before.update(true, false);
            block.setBlockData(data, true);
        }
        if (paid != null) paid.merge(type, -cost, (left, used) -> left + used == 0 ? null : left + used);
        placed.add(new Placed(block, data.getMaterial(), LentItems.isLent(item)));
        placedInThisRound++;
        return true;
    }

    private static boolean hasRoom(Block block) {
        return BuildBlocks.isFree(block) && block.getWorld().getNearbyEntities(BoundingBox.of(block).expand(-0.01), LivingEntity.class::isInstance).stream()
            .allMatch(entity -> entity instanceof Player player && player.getGameMode() == GameMode.SPECTATOR);
    }

    private boolean isAllowed(Block block, BlockState before, ItemStack item) {
        BlockPlaceEvent event = new BlockPlaceEvent(block, before, block.getRelative(BlockFace.DOWN), item, player, true, EquipmentSlot.HAND);
        return event.callEvent() && event.canBuild();
    }

    /** Ends it, whether it's done or not, and gives back what wasn't used. */
    void finish(Component message) {
        boolean sameRun = gameManager.isTraining(player)
            || gameManager.isWorldReady() && gameNumber == gameManager.getGameNumber() && gameManager.playerHasJoined(player);
        if (paid != null) {
            if (sameRun) paid.forEach((type, amount) -> Supplies.give(player, type, amount, false));
            paid.clear();
            rememberPaid();
        }
        if (message != null) player.sendMessage(message);
        if (sameRun && !startedInFight && !placed.isEmpty()) HomeTurf.remember(placed.stream().map(Placed::block).toList());
        todo.clear();
    }

    // ---------------------------------------------------------------- After a crash

    private void rememberPaid() {
        if (paid == null) return;
        if (paid.isEmpty()) {
            player.getPersistentDataContainer().remove(UNFINISHED);
            return;
        }
        StringBuilder text = new StringBuilder().append(gameManager.getGameNumber());
        paid.forEach((type, amount) -> text.append(';').append(type.name()).append('=').append(amount));
        player.getPersistentDataContainer().set(UNFINISHED, PersistentDataType.STRING, text.toString());
    }

    /** Gives back blocks from a blueprint that the server never got to finish. */
    static void giveBackUnfinished(GameManager gameManager, Player player) {
        String text = player.getPersistentDataContainer().get(UNFINISHED, PersistentDataType.STRING);
        if (text == null) return;
        player.getPersistentDataContainer().remove(UNFINISHED);
        String[] parts = text.split(";");
        if (Integer.parseInt(parts[0]) != gameManager.getGameNumber() || !gameManager.playerHasJoined(player)) return;
        for (int i = 1; i < parts.length; i++) {
            String[] entry = parts[i].split("=");
            Material type = Material.getMaterial(entry[0]);
            if (type != null) Supplies.give(player, type, Integer.parseInt(entry[1]), false);
        }
        player.sendMessage(Component.text("Your blueprint wasn't finished, so you got the rest of the blocks back.", NamedTextColor.YELLOW));
    }
}
