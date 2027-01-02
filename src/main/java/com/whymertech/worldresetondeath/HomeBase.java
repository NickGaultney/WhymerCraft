package com.whymertech.worldresetondeath;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Mob;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.util.BoundingBox;

import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/**
 * The house at the start of a run, if that handicap is on. In the back is a reviver: a closed cell where the zombies of
 * dead players appear. They land on a pressure plate, which makes a dispenser throw a potion at them. A trapdoor keeps
 * them in. Players can open it to get out, and zombies can't.
 *
 * @param center the block in the middle of the floor. North is the back of the house
 */
public record HomeBase(Block center) {

    /** As many as fit in the ender chest, next to the book. */
    public static final int MOST_POTIONS = 26;
    public static final int DEFAULT_POTIONS = 3;
    public static final int OFF = -1;

    private static final int WIDTH = 5;
    private static final int DEPTH = 4;
    private static final int WALL_HEIGHT = 4;
    private static final int RIDGE = WALL_HEIGHT + DEPTH;
    private static final int PORCH = 3;
    private static final int DEEPEST_FOUNDATION = 12;
    /** Space above the roof that's cleared of trees. */
    private static final int HEADROOM = 3;
    /** How far to move at a time if there's already something at spawn, and how often. */
    private static final int MOVE = 24;
    private static final int TRIES = 32;

    // ---------------------------------------------------------------- The places in it

    /** Where players start and come back to life. Never in the reviver, because they would set it off. */
    public Location spawn() {
        Location location = at(0, 1, 1).getLocation().add(0.5, 0, 0.5);
        location.setYaw(180); // Towards the reviver
        return location;
    }

    private Block plate() {
        return at(0, 1, -3);
    }

    /** Holds the potions of the reviver. */
    public Block dispenser() {
        return at(1, 1, -3);
    }

    /** One half of the big one. */
    public Block chest() {
        return at(3, 1, -3);
    }

    public Block enderChest() {
        return at(-2, 1, -3);
    }

    public Location zombieSpot() {
        return plate().getLocation().add(0.5, 0, 0.5);
    }

    /** Everything that {@link #buildReviver} puts there. */
    public List<Block> reviverBlocks() {
        List<Block> blocks = new ArrayList<>(List.of(at(1, 2, -2), at(0, 2, -2), plate(), dispenser()));
        for (int y = 1; y <= 3; y++) {
            for (int x = -1; x <= 1; x++) {
                if (!blocks.contains(at(x, y, -3))) blocks.add(at(x, y, -3));
            }
        }
        return blocks;
    }

    /** Players may have built something else there. */
    public boolean hasRoomForZombie() {
        return plate().isPassable() && !plate().isLiquid() && at(0, 2, -3).isPassable() && !at(0, 2, -3).isLiquid();
    }

    public boolean isInReviver(Location location) {
        return location.getWorld().equals(center.getWorld()) && location.getBlockX() == plate().getX() && location.getBlockZ() == plate().getZ()
            && Math.abs(location.getBlockY() - plate().getY()) <= 1;
    }

    public boolean isLoaded() {
        if (!(dispenser().getState(false) instanceof Dispenser dispenser)) return false;
        for (ItemStack item : dispenser.getInventory()) {
            if (item != null && item.getType() == Material.SPLASH_POTION && item.getItemMeta() instanceof PotionMeta potion
                && potion.getAllEffects().stream().anyMatch(effect -> effect.getType().equals(PotionEffectType.WEAKNESS))) return true;
        }
        return false;
    }

    /** The plate only sets it off once, so this is for when it was loaded after the zombie landed, or had something else in it too. */
    public void fireAgain() {
        if (isLoaded() && dispenser().getState() instanceof Dispenser dispenser) dispenser.dispense();
    }

    public static ItemStack[] createPotions(int count) {
        return IntStream.range(0, count).mapToObj(i -> {
            ItemStack potion = new ItemStack(Material.SPLASH_POTION);
            potion.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(PotionType.WEAKNESS));
            return potion;
        }).toArray(ItemStack[]::new);
    }

    // ---------------------------------------------------------------- Building it

    /** Builds one around the world's spawn, and moves the ender chest inside. It goes next to anything players have built there. */
    public static HomeBase build(World world, WorldKeeper worlds) {
        Block spawn = world.getSpawnLocation().getBlock();
        for (int step = 1; isBuiltUp(spawn, worlds) && step <= TRIES; step++) {
            int distance = (step + 7) / 8 * MOVE;
            double angle = step * Math.PI / 4;
            spawn = world.getSpawnLocation().getBlock().getRelative((int) Math.round(Math.cos(angle)) * distance, 0, (int) Math.round(Math.sin(angle)) * distance);
        }
        if (spawn.getType() == Material.ENDER_CHEST) spawn.setType(Material.AIR, false);

        HomeBase base = new HomeBase(world.getBlockAt(spawn.getX(), findFloor(spawn), spawn.getZ()));
        base.clear();
        base.buildHouse();
        base.furnish();
        base.buildReviver();
        base.forEachBlock(block -> {
            if (!block.isEmpty() && !block.isLiquid()) worlds.markBuilt(block);
        });
        return base;
    }

    private static boolean isBuiltUp(Block spawn, WorldKeeper worlds) {
        for (int x = spawn.getX() - WIDTH - 1 >> 4; x <= spawn.getX() + WIDTH + 1 >> 4; x++) {
            for (int z = spawn.getZ() - DEPTH - 1 >> 4; z <= spawn.getZ() + DEPTH + PORCH >> 4; z++) {
                if (worlds.isBuiltUp(x, z)) return true;
            }
        }
        return false;
    }

    private void forEachBlock(Consumer<Block> action) {
        for (int x = -WIDTH - 1; x <= WIDTH + 1; x++) {
            for (int y = 0; y <= RIDGE + 1; y++) {
                for (int z = -DEPTH - 1; z <= DEPTH + PORCH; z++) action.accept(at(x, y, z));
            }
        }
    }

    /** In a world that was played in before, something may have happened to it. The rest of the house stays how it is. */
    public void repairReviver() {
        boolean works = dispenser().getType() == Material.DISPENSER && plate().getType() == Material.STONE_PRESSURE_PLATE && at(0, 2, -3).isEmpty();
        if (works) buildReviverDoor(); // Without touching what's in the dispenser. Older ones had glass there, and no way out
        else buildReviver();
    }

    /** Usually level with the ground. On a slope, half of it is higher and half is lower. */
    private static int findFloor(Block spawn) {
        World world = spawn.getWorld();
        int[] heights = IntStream.rangeClosed(-WIDTH, WIDTH).flatMap(x -> IntStream.rangeClosed(-DEPTH, DEPTH)
            .map(z -> world.getHighestBlockYAt(spawn.getX() + x, spawn.getZ() + z, HeightMap.MOTION_BLOCKING_NO_LEAVES))).sorted().toArray();
        int middle = heights[heights.length / 2];
        if (middle <= world.getMinHeight()) middle = spawn.getY() - 1; // There's nothing below
        return Math.min(middle, world.getMaxHeight() - RIDGE - HEADROOM - 2);
    }

    private void clear() {
        fill(-WIDTH - 1, 1, -DEPTH - 1, WIDTH + 1, RIDGE + 1 + HEADROOM, DEPTH + PORCH, "air");
        // An animal in the reviver would waste the potions
        BoundingBox house = BoundingBox.of(at(-WIDTH, 0, -DEPTH), at(WIDTH, RIDGE, DEPTH));
        center.getWorld().getNearbyEntities(house, entity -> entity instanceof Mob).forEach(entity -> entity.remove());
    }

    private void buildHouse() {
        for (int x = -WIDTH; x <= WIDTH; x++) {
            for (int z = -DEPTH; z <= DEPTH + PORCH; z++) {
                if (z > DEPTH && Math.abs(x) > 1) continue;
                boolean edge = Math.abs(x) == WIDTH || Math.abs(z) >= DEPTH;
                set(x, 0, z, edge ? "cobblestone" : "spruce_planks");
                for (int y = -1; y >= -DEEPEST_FOUNDATION && !at(x, y, z).isSolid(); y--) set(x, y, z, "cobblestone");
            }
        }

        fill(-WIDTH, 1, -DEPTH, WIDTH, WALL_HEIGHT, -DEPTH, "oak_planks");
        fill(-WIDTH, 1, DEPTH, WIDTH, WALL_HEIGHT, DEPTH, "oak_planks");
        for (int side : new int[] {-1, 1}) {
            for (int z = -DEPTH; z <= DEPTH; z++) fill(side * WIDTH, 1, z, side * WIDTH, RIDGE - Math.abs(z), z, "oak_planks");
            fill(side * WIDTH, 1, -DEPTH, side * WIDTH, WALL_HEIGHT, -DEPTH, "oak_log");
            fill(side * WIDTH, 1, DEPTH, side * WIDTH, WALL_HEIGHT, DEPTH, "oak_log");
            fill(side * WIDTH, 2, -1, side * WIDTH, 2, 1, "glass");
            fill(side * 3, 2, DEPTH, side * 3, 2, DEPTH, "glass");
            set(side, 2, DEPTH + 1, "wall_torch[facing=south]");
        }
        set(0, 1, DEPTH, "oak_door[facing=north,half=lower]");
        set(0, 2, DEPTH, "oak_door[facing=north,half=upper]");

        for (int z = 1; z <= DEPTH + 1; z++) {
            fill(-WIDTH - 1, RIDGE + 1 - z, -z, WIDTH + 1, RIDGE + 1 - z, -z, "spruce_stairs[facing=south]");
            fill(-WIDTH - 1, RIDGE + 1 - z, z, WIDTH + 1, RIDGE + 1 - z, z, "spruce_stairs[facing=north]");
        }
        fill(-WIDTH - 1, RIDGE, 0, WIDTH + 1, RIDGE, 0, "spruce_planks");
        fill(-WIDTH - 1, RIDGE + 1, 0, WIDTH + 1, RIDGE + 1, 0, "spruce_slab");
    }

    private void furnish() {
        set(-4, 1, -3, "furnace[facing=south]");
        set(-3, 1, -3, "crafting_table");
        set(-2, 1, -3, "ender_chest[facing=south]");
        set(3, 1, -3, "chest[facing=south,type=right]");
        set(4, 1, -3, "chest[facing=south,type=left]");
        set(-4, 3, 0, "wall_torch[facing=east]");
        set(4, 3, 0, "wall_torch[facing=west]");
    }

    /** Also for practice, where there's no house around it. */
    public void buildReviver() {
        set(0, 0, -3, "stone_bricks");
        fill(-1, 1, -3, 1, 3, -3, "stone_bricks");
        set(0, 2, -3, "air");
        set(0, 1, -3, "stone_pressure_plate");
        set(1, 1, -3, "dispenser[facing=west]");
        buildReviverDoor();

        set(1, 2, -2, "oak_wall_sign[facing=south]");
        if (at(1, 2, -2).getState() instanceof Sign sign) {
            String[] lines = {"Zombie reviver", "Put splash", "potions of", "weakness below"};
            for (int line = 0; line < lines.length; line++) sign.getSide(Side.FRONT).line(line, Component.text(lines[line]));
            sign.setWaxed(true); // Otherwise clicking on it edits it
            sign.update(true, false);
        }
    }

    /**
     * Only the upper half is closed, which is enough to keep a zombie in. Once it's folded up, the gap is high enough for a
     * player but still too low for a zombie. The plate doesn't reach it, so only players open and close it.
     */
    private void buildReviverDoor() {
        set(0, 1, -2, "air");
        set(0, 2, -2, "oak_trapdoor[facing=south,half=top,open=true]");
    }

    private Block at(int x, int y, int z) {
        return center.getRelative(x, y, z);
    }

    private void set(int x, int y, int z, String block) {
        at(x, y, z).setBlockData(Bukkit.createBlockData("minecraft:" + block), false);
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        var data = Bukkit.createBlockData("minecraft:" + block);
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    if (!at(x, y, z).getBlockData().equals(data)) at(x, y, z).setBlockData(data, false);
                }
            }
        }
    }
}
