package com.whymertech.worldresetondeath.challenges;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.TileState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.building.BuildingWand;
import com.whymertech.worldresetondeath.building.LentItems;
import com.whymertech.worldresetondeath.building.Supplies;
import com.whymertech.worldresetondeath.roles.BuilderRole;

/**
 * What's different about the Builder's arena. Players borrow a wand and bricks, monsters start to break walls if a wave
 * takes too long, and the boss can only really be hurt after it has run into a thick wall.
 */
class Siege {

    static final int SECONDS_BETWEEN_WAVES = 20;
    private static final Material BRICK = Material.STONE_BRICKS;
    private static final int BRICKS = 640;
    private static final int BRICKS_PER_WAVE = 128;
    private static final int FEWEST_BRICKS = 36; // Two walls that are thick enough
    private static final int EXTRA_BRICKS = 64;
    private static final int PATIENCE_SECONDS = 90;

    private static final double ARMOR = 0.1;
    private static final int STUNS_NEEDED = 3;
    private static final int STUN_TICKS = 100;
    private static final int ROAR_TICKS = 30;
    private static final int CHARGE_TICKS = 32;
    private static final double CHARGE_SPEED = 0.8; // In blocks per tick
    private static final double CHARGE_DAMAGE = 7;
    /** How many blocks it has to hit that have another one behind them. */
    private static final int ENOUGH_FOR_A_WALL = 4;

    private final Arena arena;
    private final BuildingWand wand;
    private final Set<Block> lentBlocks = new HashSet<>();
    private boolean charging = false;
    private boolean stunned = false;
    private double damageLeft;

    Siege(Arena arena, BuildingWand wand) {
        this.arena = arena;
        this.wand = wand;
    }

    private World world() {
        return arena.blueprint.center().getWorld();
    }

    // ---------------------------------------------------------------- Borrowed items

    private static ItemStack bricks(int amount) {
        return LentItems.mark(new ItemStack(BRICK, amount));
    }

    private static void give(Player player, ItemStack item) {
        player.getInventory().addItem(item).values().forEach(rest -> player.getWorld().dropItem(player.getLocation(), rest));
    }

    void lend(Player player) {
        wand.reset(player);
        ItemStack[] stacks = new ItemStack[BRICKS / 64];
        for (int i = 0; i < stacks.length; i++) stacks[i] = bricks(64);
        give(player, LentItems.mark(BuilderRole.createWand()));
        give(player, LentItems.mark(BuilderRole.createShulkerBox(stacks)));
        player.sendMessage(Component.text("You can borrow a building wand and " + BRICKS + " bricks for this fight.", NamedTextColor.GOLD));
        player.sendMessage(Component.text("Left-click the floor for one corner and right-click it for the other. Then right-click the air to build a wall. Press ", NamedTextColor.YELLOW)
            .append(Component.keybind("key.swapOffhand")).append(Component.text(" to change the shape.")));
    }

    void takeBack(Player player) {
        wand.reset(player);
        LentItems.takeBack(player);
    }

    /** Called when a wave is over. */
    void supply(Collection<Player> players) {
        for (Player player : players) {
            give(player, bricks(64));
            give(player, bricks(BRICKS_PER_WAVE - 64));
            player.sendMessage(Component.text("+" + BRICKS_PER_WAVE + " bricks. The next one comes in " + SECONDS_BETWEEN_WAVES + " seconds.", NamedTextColor.YELLOW));
        }
    }

    /** Removes everything borrowed that's still in the arena. */
    void cleanUp() {
        for (Block block : lentBlocks) {
            if (!arena.blueprint.contains(block) || arena.blueprint.isOwnBlock(block)) continue;
            if (block.getState(false) instanceof Container container) container.getInventory().clear();
            block.setType(Material.AIR);
        }
        lentBlocks.clear();
        arena.blueprint.forEachBlock(block -> {
            if (!block.isEmpty() && !arena.blueprint.isOwnBlock(block) && block.getState(false) instanceof Container container) LentItems.removeFrom(container.getInventory());
        });
        for (Item item : world().getEntitiesByClass(Item.class)) {
            if (!arena.blueprint.contains(item.getLocation())) continue;
            ItemStack stack = item.getItemStack();
            if (LentItems.isLent(stack)) item.remove();
            else if (LentItems.removeFromInside(stack)) item.setItemStack(stack);
        }
    }

    void onPlace(Block block, ItemStack item) {
        if (LentItems.isLent(item)) lentBlocks.add(block);
        else lentBlocks.remove(block);
    }

    /** What was borrowed stays borrowed, so the item that drops has to be marked again. */
    void onBreak(BlockBreakEvent event) {
        if (!lentBlocks.remove(event.getBlock())) return;
        event.setDropItems(false);
        event.getBlock().getDrops(event.getPlayer().getInventory().getItemInMainHand(), event.getPlayer())
            .forEach(drop -> world().dropItemNaturally(event.getBlock().getLocation(), LentItems.mark(drop)));
    }

    void onExplode(List<Block> blocks) {
        for (Block block : List.copyOf(blocks)) {
            if (!lentBlocks.contains(block)) continue;
            blocks.remove(block);
            smash(block);
        }
    }

    // ---------------------------------------------------------------- Breaking walls

    private boolean isPlayerBlock(Block block) {
        return arena.blueprint.contains(block) && !arena.blueprint.isOwnBlock(block) && !block.isPassable();
    }

    private void smash(Block block) {
        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        world().spawnParticle(Particle.BLOCK, center, 15, 0.3, 0.3, 0.3, block.getBlockData());
        world().playSound(center, block.getBlockData().getSoundGroup().getBreakSound(), 0.8f, 0.8f);
        if (!lentBlocks.remove(block)) {
            block.breakNaturally();
        } else {
            if (block.getState(false) instanceof TileState) block.getDrops().forEach(drop -> world().dropItem(center, LentItems.mark(drop)));
            if (block.getState(false) instanceof Container container) container.getInventory().clear();
            block.setType(Material.AIR);
        }
    }

    void everySecond(Collection<Mob> monsters, int waveSeconds) {
        if (waveSeconds == PATIENCE_SECONDS) {
            arena.tellFighters(Component.text("The monsters have had enough of your walls!", NamedTextColor.RED));
        }
        if (waveSeconds < PATIENCE_SECONDS) return;
        for (Mob monster : monsters) {
            if (monster.getTarget() instanceof Player target) digTowards(monster, target.getLocation());
        }
    }

    private void digTowards(Mob monster, Location target) {
        Location from = monster.getLocation();
        Vector direction = target.toVector().subtract(from.toVector()).setY(0);
        if (direction.lengthSquared() > 1) {
            direction.normalize();
            for (double distance : new double[] {0.8, 1.6}) {
                Block feet = from.clone().add(direction.clone().multiply(distance)).getBlock();
                boolean found = false;
                for (Block block : List.of(feet, feet.getRelative(0, 1, 0))) {
                    if (!isPlayerBlock(block)) continue;
                    smash(block);
                    found = true;
                }
                if (found) return;
            }
        }
        // They're on top of something
        if (direction.length() > 3 || target.getY() < from.getY() + 1.5) return;
        for (int y = from.getBlockY(); y < target.getBlockY(); y++) {
            Block block = world().getBlockAt(target.getBlockX(), y, target.getBlockZ());
            if (!isPlayerBlock(block)) continue;
            smash(block);
            return;
        }
    }

    // ---------------------------------------------------------------- The Wrecker

    /** Also when it had to be put back in the middle of something. */
    void onBossSpawn() {
        charging = false;
        stunned = false;
    }

    boolean isBusy() {
        return charging || stunned;
    }

    /** Nobody gets stuck because they're out of bricks. */
    void refill(Collection<Player> players) {
        int left = players.stream().mapToInt(player -> Supplies.count(player).getOrDefault(BRICK, 0)).sum();
        for (Item item : world().getEntitiesByClass(Item.class)) {
            if (item.getItemStack().getType() == BRICK && arena.blueprint.contains(item.getLocation())) left += item.getItemStack().getAmount();
        }
        if (left >= FEWEST_BRICKS) return;
        world().dropItem(arena.blueprint.center().getLocation().add(0.5, 2.5, 0.5), bricks(EXTRA_BRICKS));
        arena.tellFighters(Component.text("More bricks have dropped in the middle.", NamedTextColor.YELLOW));
    }

    /** Roars, and then runs in the direction where the player was. That's the moment to put something in the way. */
    void charge(Mob boss, Player target) {
        Vector direction = target.getLocation().toVector().subtract(boss.getLocation().toVector()).setY(0);
        if (direction.lengthSquared() < 0.01) direction = new Vector(1, 0, 0);
        direction.normalize();
        Vector ahead = direction;
        charging = true;
        boss.setAI(false); // So that it doesn't walk off in the meantime
        Location facing = boss.getLocation().setDirection(ahead);
        boss.setRotation(facing.getYaw(), 0);
        world().playSound(boss.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 2.0f, 0.7f);
        showPath(boss, ahead);
        arena.duringFight(ROAR_TICKS / 2, () -> showPath(boss, ahead));
        arena.duringFight(ROAR_TICKS, () -> run(boss, ahead, 0, new HashSet<>()));
    }

    private void showPath(Mob boss, Vector direction) {
        for (double distance = 1; distance < 22; distance += 0.5) {
            Location spot = boss.getLocation().add(direction.clone().multiply(distance)).add(0, 0.2, 0);
            if (!arena.blueprint.isInRoom(spot)) return;
            world().spawnParticle(Particle.FLAME, spot, 1, 0.3, 0, 0.3, 0);
        }
    }

    private void run(Mob boss, Vector direction, int tick, Set<UUID> hit) {
        Vector step = direction.clone().multiply(CHARGE_SPEED);
        BoundingBox next = boss.getBoundingBox().shift(step);
        List<Block> blocks = blocksIn(next);
        if (tick == CHARGE_TICKS || blocks.stream().anyMatch(block -> arena.blueprint.isOwnBlock(block) && !block.isPassable())) {
            charging = false;
            boss.setAI(true);
            return;
        }

        List<Block> walls = blocks.stream().filter(this::isPlayerBlock).toList();
        BoundingBox now = boss.getBoundingBox();
        if (walls.stream().filter(block -> isPlayerBlock(behind(block, now, direction))).count() >= ENOUGH_FOR_A_WALL) {
            Set<Block> shattered = new HashSet<>(walls);
            walls.forEach(block -> shattered.add(behind(block, now, direction)));
            shattered.stream().filter(this::isPlayerBlock).forEach(this::smash);
            stun(boss);
            return;
        }
        walls.forEach(this::smash); // Too thin to even slow it down

        for (Player player : arena.fightersNear(boss.getLocation(), 6)) {
            if (!player.getBoundingBox().overlaps(next.clone().expand(0.3)) || !hit.add(player.getUniqueId())) continue;
            player.damage(CHARGE_DAMAGE, boss);
            player.setVelocity(direction.clone().multiply(1.1).setY(0.5));
        }
        boss.teleport(boss.getLocation().add(step));
        if (tick % 4 == 0) world().playSound(boss.getLocation(), Sound.ENTITY_HOGLIN_STEP, 2.0f, 0.6f);
        arena.duringFight(1, () -> run(boss, direction, tick + 1, hit));
    }

    /** The block on the other side of the one it runs into, depending on which face of it that is. */
    private static Block behind(Block block, BoundingBox from, Vector direction) {
        boolean hitsX = block.getX() + 1 <= from.getMinX() || block.getX() >= from.getMaxX();
        boolean hitsZ = block.getZ() + 1 <= from.getMinZ() || block.getZ() >= from.getMaxZ();
        boolean alongX = hitsX == hitsZ ? Math.abs(direction.getX()) > Math.abs(direction.getZ()) : hitsX;
        return alongX ? block.getRelative((int) Math.signum(direction.getX()), 0, 0) : block.getRelative(0, 0, (int) Math.signum(direction.getZ()));
    }

    private List<Block> blocksIn(BoundingBox box) {
        List<Block> blocks = new ArrayList<>();
        for (int x = (int) Math.floor(box.getMinX()); x <= Math.floor(box.getMaxX()); x++) {
            for (int y = (int) Math.floor(box.getMinY() + 0.1); y <= Math.floor(box.getMaxY()); y++) {
                for (int z = (int) Math.floor(box.getMinZ()); z <= Math.floor(box.getMaxZ()); z++) {
                    blocks.add(world().getBlockAt(x, y, z));
                }
            }
        }
        return blocks;
    }

    private void stun(Mob boss) {
        charging = false;
        stunned = true;
        damageLeft = boss.getAttribute(Attribute.MAX_HEALTH).getValue() / STUNS_NEEDED + 0.01; // So that the last one is enough
        Location head = boss.getLocation().add(0, boss.getHeight(), 0);
        world().playSound(head, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 2.0f, 0.6f);
        world().spawnParticle(Particle.CRIT, head, 60, 0.8, 0.4, 0.8, 0.3);
        boss.setGlowing(true);
        arena.forEachFighter(player -> player.showTitle(Title.title(Component.empty(), Component.text("It's stunned. Hit it now!", NamedTextColor.GREEN))));
        arena.duringFight(STUN_TICKS, () -> {
            stunned = false;
            boss.setGlowing(false);
            boss.setAI(true);
        });
    }

    /** Its armor only opens up while it's stunned, and then it still takes a few times to bring it down. */
    void onBossHurt(Entity boss, EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        if (stunned && damageLeft > 0) {
            double damage = event.getFinalDamage();
            if (damage > damageLeft) event.setDamage(event.getDamage() * damageLeft / damage);
            damageLeft -= event.getFinalDamage();
            return;
        }
        event.setDamage(event.getDamage() * ARMOR);
        if (event instanceof EntityDamageByEntityEvent) world().playSound(boss.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 0.7f);
    }
}
