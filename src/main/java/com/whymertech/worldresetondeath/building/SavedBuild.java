package com.whymertech.worldresetondeath.building;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.configuration.ConfigurationSection;

/**
 * A blueprint: something a Builder has built and can build again, if they have the blocks.
 *
 * @param facing which way the player was looking when they saved it, so it can be turned along with them
 */
public record SavedBuild(String name, BlockFace facing, int width, int height, int depth, List<Part> parts) {

    record Part(int x, int y, int z, BlockData data) {}

    private static final List<BlockFace> DIRECTIONS = List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST);

    /** Blocks that can't be rebuilt are left out. */
    static SavedBuild copy(String name, BlockFace facing, Shape.Box box) {
        List<Part> parts = new ArrayList<>();
        for (Block block : Shape.FILL.blocksIn(box)) {
            if (block.isEmpty()) continue;
            BlockData data = BuildBlocks.simplify(block.getBlockData());
            if (data != null) parts.add(new Part(block.getX() - box.min().getX(), block.getY() - box.min().getY(), block.getZ() - box.min().getZ(), data));
        }
        return new SavedBuild(name, facing, box.width(), box.height(), box.depth(), parts);
    }

    public SavedBuild renamed(String newName) {
        return new SavedBuild(newName, facing, width, height, depth, parts);
    }

    private SavedBuild turned() {
        List<Part> turned = parts.stream().map(part -> {
            BlockData data = part.data().clone();
            data.rotate(StructureRotation.CLOCKWISE_90);
            return new Part(depth - 1 - part.z(), part.y(), part.x(), data);
        }).toList();
        return new SavedBuild(name, DIRECTIONS.get((DIRECTIONS.indexOf(facing) + 1) % 4), depth, height, width, turned);
    }

    /** The same build, turned to face another way. */
    SavedBuild facing(BlockFace direction) {
        SavedBuild build = this;
        while (build.facing() != direction) build = build.turned();
        return build;
    }

    /** Where it goes if its front is at this block, with the rest of it behind that. */
    Shape.Box boxAt(Block front) {
        int x = switch (facing) {
            case EAST -> 0;
            case WEST -> 1 - width;
            default -> -(width / 2);
        };
        int z = switch (facing) {
            case SOUTH -> 0;
            case NORTH -> 1 - depth;
            default -> -(depth / 2);
        };
        Block min = front.getRelative(x, 0, z);
        return new Shape.Box(min, min.getRelative(width - 1, height - 1, depth - 1));
    }

    List<Build.Target> targetsIn(Shape.Box box) {
        return parts.stream().sorted(Comparator.comparingInt(Part::y))
            .map(part -> new Build.Target(box.min().getRelative(part.x(), part.y(), part.z()), part.data())).toList();
    }

    static Map<Material, Integer> cost(Collection<BlockData> blocks) {
        Map<Material, Integer> cost = new LinkedHashMap<>();
        blocks.forEach(data -> cost.merge(BuildBlocks.itemFor(data.getMaterial()), BuildBlocks.cost(data), Integer::sum));
        return cost;
    }

    Map<Material, Integer> cost() {
        return cost(parts.stream().map(Part::data).toList());
    }

    // ---------------------------------------------------------------- Saving

    void writeTo(ConfigurationSection section) {
        List<String> palette = new ArrayList<>();
        List<String> blocks = new ArrayList<>();
        for (Part part : parts) {
            String data = part.data().getAsString();
            if (!palette.contains(data)) palette.add(data);
            blocks.add(part.x() + " " + part.y() + " " + part.z() + " " + palette.indexOf(data));
        }
        section.set("name", name);
        section.set("facing", facing.name());
        section.set("size", List.of(width, height, depth));
        section.set("palette", palette);
        section.set("blocks", String.join(",", blocks));
    }

    static SavedBuild readFrom(ConfigurationSection section) {
        List<BlockData> palette = section.getStringList("palette").stream().map(Bukkit::createBlockData).toList();
        List<Part> parts = new ArrayList<>();
        for (String block : section.getString("blocks").split(",")) {
            String[] numbers = block.split(" ");
            parts.add(new Part(Integer.parseInt(numbers[0]), Integer.parseInt(numbers[1]), Integer.parseInt(numbers[2]), palette.get(Integer.parseInt(numbers[3]))));
        }
        List<Integer> size = section.getIntegerList("size");
        return new SavedBuild(section.getString("name"), BlockFace.valueOf(section.getString("facing")), size.get(0), size.get(1), size.get(2), parts);
    }
}
