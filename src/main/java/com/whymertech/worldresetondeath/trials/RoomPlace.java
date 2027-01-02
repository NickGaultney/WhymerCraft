package com.whymertech.worldresetondeath.trials;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Slab;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.BlockVector;
import org.bukkit.util.BoundingBox;

import com.whymertech.worldresetondeath.challenges.ArenaBlueprint;
import com.whymertech.worldresetondeath.challenges.ArenaTheme;
import com.whymertech.worldresetondeath.challenges.SiteFinder;

/**
 * A room like the ones of arenas, deep under the ground, with a spiral staircase down to it. Where there's no ground
 * to dig in, it has no staircase and stands on the surface.
 *
 * @param depth  how far the floor is below the surface, or 0. Stairs only end up in the right place for 4 times something plus 2
 * @param extras what else is in the room, by how far it is from the middle of the floor
 */
record RoomPlace(ArenaBlueprint room, int depth, Map<BlockVector, Material> extras) implements TrialPlace {

    static final int USUAL_DEPTH = 22;
    /** From the middle of the room to the middle of the staircase. */
    static final int TO_STAIRS = ArenaBlueprint.RADIUS + 3;
    private static final int STAIRS_RADIUS = 2;
    /** How many more steps are level with the last one. With another one, players would bump their head on it on the way down. */
    private static final int LANDING = 2;
    private static final int ROOF = 4;
    private static final BlockVector ROOM_SIZE = new BlockVector(2 * ArenaBlueprint.RADIUS + 1, ArenaBlueprint.TOP - ArenaBlueprint.BOTTOM + 1, 2 * ArenaBlueprint.RADIUS + 1);

    /** Around the pillar, starting at the door of the room. First how far away from the room, then how far to the side. */
    private static final int[][] RING = {{-1, 0}, {-1, 1}, {0, 1}, {1, 1}, {1, 0}, {1, -1}, {0, -1}, {-1, -1}};

    static RoomPlace create(Block center, BlockFace door, int depth, ArenaTheme.Look look, Map<BlockVector, Material> extras) {
        return new RoomPlace(new ArenaBlueprint(center, door, look), depth, extras);
    }

    static RoomPlace load(ConfigurationSection section, org.bukkit.World world, ArenaTheme.Look look, Map<BlockVector, Material> extras) {
        List<Integer> center = section.getIntegerList("center");
        return create(world.getBlockAt(center.get(0), center.get(1), center.get(2)), BlockFace.valueOf(section.getString("door")), section.getInt("depth"), look, extras);
    }

    @Override
    public void save(ConfigurationSection section) {
        Block center = room.center();
        section.set("center", List.of(center.getX(), center.getY(), center.getZ()));
        section.set("door", room.door().name());
        section.set("depth", depth);
    }

    // ---------------------------------------------------------------- The staircase

    private Block stairs() {
        return room.center().getRelative(room.door(), TO_STAIRS);
    }

    /** Everything that the staircase takes up. */
    static BoundingBox stairsBox(Block center, BlockFace door, int depth) {
        Block middle = center.getRelative(door, TO_STAIRS);
        return new BoundingBox(middle.getX() - STAIRS_RADIUS, middle.getY() - 1, middle.getZ() - STAIRS_RADIUS,
            middle.getX() + STAIRS_RADIUS + 1, middle.getY() + depth + ROOF + 2, middle.getZ() + STAIRS_RADIUS + 1);
    }

    static BoundingBox roomBox(Block center) {
        return new BoundingBox(center.getX() - ArenaBlueprint.RADIUS, center.getY() + ArenaBlueprint.BOTTOM, center.getZ() - ArenaBlueprint.RADIUS,
            center.getX() + ArenaBlueprint.RADIUS + 1, center.getY() + ArenaBlueprint.TOP + 1, center.getZ() + ArenaBlueprint.RADIUS + 1);
    }

    private boolean isInStairs(Block block) {
        if (depth == 0) return false;
        Block middle = stairs();
        int y = block.getY() - middle.getY();
        return Math.abs(block.getX() - middle.getX()) <= STAIRS_RADIUS && Math.abs(block.getZ() - middle.getZ()) <= STAIRS_RADIUS && y >= -1 && y <= depth + ROOF + 1;
    }

    /** What's at this place in the staircase, or null for air. */
    private BlockData stairsAt(Block block) {
        BlockFace door = room.door();
        Block middle = stairs();
        int x = block.getX() - middle.getX();
        int z = block.getZ() - middle.getZ();
        int y = block.getY() - middle.getY();
        int outward = x * door.getModX() + z * door.getModZ();
        int sideways = x * door.getModZ() + z * door.getModX();

        BlockData walls = room.look().walls().createBlockData();
        if (y == -1 || y == 0 || y == depth + ROOF + 1) return walls;
        if (outward == 0 && sideways == 0) return (y % 4 == 2 ? room.look().light() : room.look().accent()).createBlockData();
        if (Math.max(Math.abs(outward), Math.abs(sideways)) == STAIRS_RADIUS) {
            boolean toRoom = outward == -STAIRS_RADIUS && sideways == 0 && y <= 3;
            boolean outside = outward == STAIRS_RADIUS && sideways == 0 && y > depth && y <= depth + 3;
            return toRoom || outside ? null : walls;
        }

        int cell = 0;
        while (RING[cell][0] != outward || RING[cell][1] != sideways) cell++;
        int last = 2 * depth; // Every step is half a block
        for (int step = cell; step <= last + LANDING; step += RING.length) {
            int height = Math.min(step, last);
            if (height == 0 || y != (height + 1) / 2) continue;
            Slab slab = (Slab) Material.SMOOTH_STONE_SLAB.createBlockData();
            slab.setType(height % 2 == 0 ? Slab.Type.TOP : Slab.Type.BOTTOM);
            return slab;
        }
        return null;
    }

    private void forEachStairsBlock(Consumer<Block> action) {
        if (depth == 0) return;
        for (int y = -1; y <= depth + ROOF + 1; y++) {
            for (int x = -STAIRS_RADIUS; x <= STAIRS_RADIUS; x++) {
                for (int z = -STAIRS_RADIUS; z <= STAIRS_RADIUS; z++) action.accept(stairs().getRelative(x, y, z));
            }
        }
    }

    // ---------------------------------------------------------------- The place

    @Override
    public Block center() {
        return room.center();
    }

    @Override
    public boolean contains(Location location) {
        return room.contains(location) || location.getWorld().equals(center().getWorld()) && isInStairs(location.getBlock());
    }

    @Override
    public boolean isInRoom(Location location) {
        return room.isInRoom(location);
    }

    @Override
    public boolean isOwnBlock(Block block) {
        if (isInStairs(block)) return true; // Nobody should fill it up either
        return room.isOwnBlock(block) || extras.containsKey(offset(block));
    }

    private BlockVector offset(Block block) {
        return new BlockVector(block.getX() - center().getX(), block.getY() - center().getY(), block.getZ() - center().getZ());
    }

    @Override
    public Location exit() {
        if (depth == 0) return room.exit();
        Block outside = stairs().getRelative(room.door(), STAIRS_RADIUS + 2).getRelative(0, depth, 0);
        Block ground = SiteFinder.ground(outside.getWorld(), outside.getX(), outside.getZ());
        int y = ground != null && Math.abs(ground.getY() - outside.getY()) <= 3 ? ground.getY() : outside.getY();
        Location exit = new Location(outside.getWorld(), outside.getX() + 0.5, y + 1, outside.getZ() + 0.5);
        return exit.setDirection(room.door().getOppositeFace().getDirection());
    }

    @Override
    public List<Location> spawnSpots() {
        return room.spawnSpots();
    }

    @Override
    public Block entrance() {
        return depth == 0 ? center() : stairs().getRelative(0, depth, 0);
    }

    @Override
    public boolean isAltar(Block block) {
        return room.isAltar(block);
    }

    @Override
    public void close() {
        room.closeDoor();
    }

    @Override
    public void open() {
        room.openDoor();
    }

    @Override
    public void forEachBlock(Consumer<Block> action) {
        room.forEachBlock(action);
        forEachStairsBlock(action);
    }

    @Override
    public List<Piece> land() {
        List<Piece> pieces = new ArrayList<>();
        pieces.add(new Piece(center().getLocation().add(-ArenaBlueprint.RADIUS, ArenaBlueprint.BOTTOM, -ArenaBlueprint.RADIUS), ROOM_SIZE));
        if (depth > 0) {
            BoundingBox box = stairsBox(center(), room.door(), depth);
            pieces.add(new Piece(box.getMin().toLocation(center().getWorld()), new BlockVector(box.getWidthX(), box.getHeight(), box.getWidthZ())));
        }
        return pieces;
    }

    @Override
    public void build(boolean first) {
        room.build(first);
        extras.forEach((offset, material) -> center().getRelative(offset.getBlockX(), offset.getBlockY(), offset.getBlockZ()).setType(material, false));
        forEachStairsBlock(block -> {
            BlockData data = stairsAt(block);
            if (data == null) data = Material.AIR.createBlockData();
            if (!block.getBlockData().equals(data)) block.setBlockData(data, false);
        });
        if (first && depth > 0) clearWayOut();
    }

    /** Plants and leaves in front of the door, also above someone who has to step up. They're not worth putting back. */
    private void clearWayOut() {
        Block outside = stairs().getRelative(room.door(), STAIRS_RADIUS + 1).getRelative(0, depth, 0);
        for (Block column : List.of(outside, exit().getBlock().getRelative(0, -1, 0))) {
            for (int y = 1; y <= 3; y++) {
                Block block = column.getRelative(0, y, 0);
                if (block.isReplaceable() && !block.isLiquid() || Tag.LEAVES.isTagged(block.getType())) block.setType(Material.AIR);
            }
        }
    }
}
