package com.whymertech.worldresetondeath.challenges;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;

/**
 * Where every block of an arena goes. It always gives the same answer for the same place, so it also tells the arena's
 * own blocks apart from the ones players put there.
 *
 * @param center the block in the middle of the floor
 * @param door   the side with the entrance
 */
public record ArenaBlueprint(Block center, BlockFace door, ArenaTheme.Look look) implements Ground {

    public static final int RADIUS = 11;
    public static final int BOTTOM = -3;
    public static final int TOP = 10;
    private static final int CEILING = 9;
    private static final int DOOR_HEIGHT = 3;
    private static final int PILLARS = 6;
    private static final Material ALTAR = Material.LODESTONE;

    public boolean contains(World world, double x, double y, double z) {
        return world.equals(center.getWorld())
            && x >= center.getX() - RADIUS && x < center.getX() + RADIUS + 1
            && y >= center.getY() + BOTTOM && y < center.getY() + TOP + 1
            && z >= center.getZ() - RADIUS && z < center.getZ() + RADIUS + 1;
    }

    @Override
    public boolean contains(Location location) {
        return contains(location.getWorld(), location.getX(), location.getY(), location.getZ());
    }

    @Override
    public boolean contains(Block block) {
        return contains(block.getWorld(), block.getX(), block.getY(), block.getZ());
    }

    /** Whether this is in the room itself, not in a wall or the doorway. */
    @Override
    public boolean isInRoom(Location location) {
        return contains(location) && Math.abs(location.getBlockX() - center.getX()) < RADIUS && Math.abs(location.getBlockZ() - center.getZ()) < RADIUS
            && location.getY() >= center.getY() + 0.5 && location.getY() < center.getY() + CEILING;
    }

    @Override
    public Location exit() {
        return ArenaFinder.exit(this);
    }

    /** All of the floor. */
    @Override
    public List<Location> spawnSpots() {
        List<Location> spots = new ArrayList<>();
        for (int x = 2 - RADIUS; x <= RADIUS - 2; x++) {
            for (int z = 2 - RADIUS; z <= RADIUS - 2; z++) spots.add(center.getLocation().add(x + 0.5, 1, z + 0.5));
        }
        return spots;
    }

    public boolean isAltar(Block block) {
        return block.equals(center.getRelative(BlockFace.UP));
    }

    public boolean isDoor(Block block) {
        int x = block.getX() - center.getX();
        int y = block.getY() - center.getY();
        int z = block.getZ() - center.getZ();
        int outward = x * door.getModX() + z * door.getModZ();
        int sideways = x * door.getModZ() + z * door.getModX();
        return outward == RADIUS && Math.abs(sideways) <= 1 && y >= 1 && y <= DOOR_HEIGHT;
    }

    /** Whether this block belongs to the arena, including the doorway. Only ask this about blocks that are inside it. */
    @Override
    public boolean isOwnBlock(Block block) {
        return isDoor(block) || materialAt(block) != null;
    }

    /** The arena's own block at this place, or null if it's empty. */
    private Material materialAt(Block block) {
        int x = Math.abs(block.getX() - center.getX());
        int y = block.getY() - center.getY();
        int z = Math.abs(block.getZ() - center.getZ());
        int ring = Math.max(x, z);
        if (isDoor(block)) return null;

        if (y < 0) return look.walls();
        if (y == 0) return ring == RADIUS ? look.walls() : ring % 4 == 0 ? look.accent() : look.floor();
        if (y == TOP) return ring <= RADIUS - 4 ? look.walls() : ring == RADIUS && (x + z) % 2 == 0 ? look.accent() : null;
        if (y == CEILING) return x % 5 == 0 && z % 5 == 0 && ring < RADIUS ? look.light() : look.walls();
        if (ring == RADIUS) {
            if (x == z) return look.accent();
            return y == 5 && Math.min(x, z) % 4 == 0 ? look.light() : look.walls();
        }
        if (ring == 0 && y == 1) return ALTAR;
        if (x == PILLARS && z == PILLARS) return y == 4 ? look.light() : look.accent();
        return switch (look.decoration()) {
            case NONE -> null;
            case COBWEBS -> x + z >= 2 * RADIUS - 4 && y >= 6 ? Material.COBWEB : null;
            // Steps that go up and around, one jump at a time
            case PLATFORMS -> (x == 9 && (y == 1 && z == 2 || y == 2 && z == 5 || y == 3 && z == 8))
                || (z == 9 && (y == 4 && (x == 5 || x == 6) || y == 5 && x <= 2)) ? look.accent() : null;
        };
    }

    /**
     * Puts every block of the arena in place.
     *
     * @param clearRoom whether to also empty the room, which is only right the first time
     */
    public void build(boolean clearRoom) {
        forEachBlock(block -> {
            Material material = materialAt(block);
            if (material != null) {
                if (block.getType() != material) block.setType(material, false);
            } else if ((clearRoom || isDoor(block)) && !block.isEmpty()) {
                block.setType(Material.AIR, false);
            }
        });
    }

    public void closeDoor() {
        BlockData bars = Material.IRON_BARS.createBlockData(data -> {
            MultipleFacing sides = (MultipleFacing) data;
            boolean alongX = door.getModX() == 0;
            sides.setFace(alongX ? BlockFace.EAST : BlockFace.NORTH, true);
            sides.setFace(alongX ? BlockFace.WEST : BlockFace.SOUTH, true);
        });
        forEachDoorBlock(block -> block.setBlockData(bars, false));
    }

    public void openDoor() {
        forEachDoorBlock(block -> block.setType(Material.AIR, false));
    }

    private void forEachDoorBlock(java.util.function.Consumer<Block> action) {
        for (int sideways = -1; sideways <= 1; sideways++) {
            for (int y = 1; y <= DOOR_HEIGHT; y++) {
                action.accept(center.getRelative(door.getModX() * RADIUS + door.getModZ() * sideways, y, door.getModZ() * RADIUS + door.getModX() * sideways));
            }
        }
    }

    @Override
    public void forEachBlock(java.util.function.Consumer<Block> action) {
        for (int y = BOTTOM; y <= TOP; y++) {
            for (int x = -RADIUS; x <= RADIUS; x++) {
                for (int z = -RADIUS; z <= RADIUS; z++) {
                    action.accept(center.getRelative(x, y, z));
                }
            }
        }
    }
}
