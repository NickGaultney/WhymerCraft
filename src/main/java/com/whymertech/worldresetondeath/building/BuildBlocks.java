package com.whymertech.worldresetondeath.building;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.TileState;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;

/**
 * Which blocks the wand can place, and what each of them costs. Everything that isn't about how a block is turned or
 * shaped goes back to normal, so that nobody gets water, grown crops or a full cauldron for free.
 */
public final class BuildBlocks {

    /** What a blueprint remembers about a block. */
    private static final Set<String> KEPT = Set.of("facing", "axis", "rotation", "half", "shape", "type", "part", "hinge", "face",
        "north", "south", "east", "west", "up", "down", "attachment", "orientation", "hanging", "vertical_direction");
    /** These say how many of the same item are in one block, so they also decide what it costs. */
    private static final List<String> AMOUNTS = List.of("candles", "pickles", "layers", "flower_amount", "segment_amount");
    /** Too dangerous, grow by themselves, or hold on to several sides at once. */
    private static final Set<Material> NEVER = Set.of(Material.TNT, Material.SCAFFOLDING, Material.KELP, Material.KELP_PLANT, Material.PITCHER_CROP,
        Material.ATTACHED_MELON_STEM, Material.ATTACHED_PUMPKIN_STEM, Material.VINE, Material.GLOW_LICHEN, Material.SCULK_VEIN, Material.RESIN_CLUMP,
        // Nobody can get these, so a blueprint with one of them could never be built
        Material.BEDROCK, Material.SPAWNER, Material.TRIAL_SPAWNER, Material.VAULT, Material.END_PORTAL_FRAME, Material.REINFORCED_DEEPSLATE, Material.BUDDING_AMETHYST);

    private static final Map<Material, Boolean> buildingBlocks = new HashMap<>();

    private BuildBlocks() {}

    /** Whether the wand can build plain shapes with this: full blocks, glass, leaves and slabs. */
    public static boolean isBuildingBlock(Material type) {
        return buildingBlocks.computeIfAbsent(type, BuildBlocks::checkBuildingBlock);
    }

    private static boolean checkBuildingBlock(Material type) {
        if (!type.isBlock() || !type.isItem() || type.isAir() || type.hasGravity() || NEVER.contains(type)) return false;
        boolean fits = type.isOccluding() || type.name().endsWith("GLASS") || Tag.LEAVES.isTagged(type) || Tag.SLABS.isTagged(type);
        return fits && !(type.createBlockData().createBlockState() instanceof TileState);
    }

    /** The way this block is placed new, or null if it can't be. The second half of a door, bed or tall plant is null too. */
    public static BlockData simplify(BlockData original) {
        if (isSecondHalf(original)) return null;
        Material type = original.getMaterial();
        if (type.name().startsWith("POTTED_")) type = Material.FLOWER_POT;
        else if (Tag.CAULDRONS.isTagged(type)) type = Material.CAULDRON;
        if (type.isAir() || type.hasGravity() || NEVER.contains(type) || Tag.SHULKER_BOXES.isTagged(type) || itemFor(type) == null) return null;

        String kept = type != original.getMaterial() ? "" : properties(original).entrySet().stream()
            .filter(property -> KEPT.contains(property.getKey()) || AMOUNTS.contains(property.getKey()))
            .map(property -> property.getKey() + "=" + property.getValue()).collect(Collectors.joining(","));
        BlockData data = Bukkit.createBlockData(type.getKey() + "[" + kept + "]");
        if (data instanceof Waterlogged wet) wet.setWaterlogged(false);
        if (data instanceof Leaves leaves) leaves.setPersistent(true); // Like ones that are placed by hand
        return data;
    }

    private static Map<String, String> properties(BlockData data) {
        String text = data.getAsString();
        int start = text.indexOf('[');
        if (start < 0) return Map.of();
        return Arrays.stream(text.substring(start + 1, text.length() - 1).split(",")).map(property -> property.split("="))
            .collect(Collectors.toMap(property -> property[0], property -> property[1]));
    }

    /** The item that places this block, or null if there is none. */
    public static Material itemFor(Material type) {
        if (type == Material.FARMLAND || type == Material.DIRT_PATH) return Material.DIRT;
        Material item = type.createBlockData().getPlacementMaterial();
        return item == null || item.isAir() || !item.isItem() || item.name().endsWith("BUCKET") ? null : item;
    }

    public static int cost(BlockData data) {
        if (data instanceof Slab slab && slab.getType() == Slab.Type.DOUBLE) return 2;
        Map<String, String> properties = properties(data);
        for (String amount : AMOUNTS) {
            if (properties.containsKey(amount)) return Integer.parseInt(properties.get(amount));
        }
        return 1;
    }

    // ---------------------------------------------------------------- Doors, beds and tall plants

    private static boolean isTall(BlockData data) {
        return data instanceof Bisected && !(data instanceof Stairs) && !(data instanceof TrapDoor);
    }

    private static boolean isSecondHalf(BlockData data) {
        return data instanceof Bed bed ? bed.getPart() == Bed.Part.HEAD : isTall(data) && ((Bisected) data).getHalf() == Bisected.Half.TOP;
    }

    /** Where the other half of this block goes, or null if it's a normal block. */
    public static Block otherHalf(Block block, BlockData data) {
        if (data instanceof Bed bed) return block.getRelative(bed.getFacing());
        return isTall(data) ? block.getRelative(BlockFace.UP) : null;
    }

    public static BlockData dataOfOtherHalf(BlockData data) {
        BlockData other = data.clone();
        if (other instanceof Bed bed) bed.setPart(Bed.Part.HEAD);
        else ((Bisected) other).setHalf(Bisected.Half.TOP);
        return other;
    }

    // ---------------------------------------------------------------- Space

    /** The same spaces where a block can be placed by hand, apart from lava, because filling in a lake is too easy with this. */
    public static boolean isFree(Block block) {
        if (block.getY() < block.getWorld().getMinHeight() || block.getY() >= block.getWorld().getMaxHeight()) return false;
        return block.isEmpty() || block.isReplaceable() && block.getType() != Material.LAVA;
    }

    public static String nameOf(Material type) {
        return type.name().toLowerCase().replace('_', ' ');
    }
}
