package com.whymertech.worldresetondeath.training;

import com.whymertech.worldresetondeath.roles.UndeadRole;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BlockVector;

/** A dark street that shows where ambushes come from, and how torches keep them away. */
final class Street extends Area {

    private static final int LENGTH = 47;
    private static final int WIDTH = 25;
    private static final int ROOF = 12;

    static final Spot START = new Spot(Scene.STREET, 23, 1, 12, Spot.SOUTH);
    private static final BlockVector EXIT = new BlockVector(LENGTH, 1, 12);
    private static final BlockVector BELL = new BlockVector(23, 1, 15);
    private static final int TORCHES = 32;

    private static final Blueprint BLUEPRINT = draw();

    Street(TrainingRoom room) {
        super(room, Scene.STREET);
    }

    @Override
    Blueprint blueprint() {
        return BLUEPRINT;
    }

    @Override
    Spot start() {
        return START;
    }

    @Override
    boolean isAlwaysNight() {
        return true;
    }

    @Override
    BlockVector monsterSpot() {
        return new BlockVector(8, 1, 12);
    }

    /** Only torches and so on, but it doesn't matter if they fill it with something else. */
    @Override
    boolean isFixed(int x, int y, int z) {
        return BLUEPRINT.contains(x, y, z) && BLUEPRINT.at(x, y, z) != null || !BLUEPRINT.contains(x, y, z);
    }

    @Override
    void furnish() {
        label(EXIT, -0.6, 2.6, "Back to the lobby", NamedTextColor.YELLOW);
        label(BELL, 0, 1.6, "Ring the bell for an ambush", NamedTextColor.GOLD);
    }

    @Override
    void onArrive(Practice practice) {
        Player player = practice.player;
        if (!player.getInventory().contains(Material.TORCH)) player.getInventory().addItem(new ItemStack(Material.TORCH, TORCHES));
        player.sendMessage(Component.text("Hold a torch in your hand: monsters can come from the red spots. Ring the bell for an ambush. Then put down torches until there are no spots left, and ring it again.", NamedTextColor.YELLOW));
    }

    @Override
    boolean onClick(Practice practice, Block block) {
        if (!block.equals(at(BELL))) return false;
        Player player = practice.player;
        world().playSound(block.getLocation(), Sound.BLOCK_BELL_USE, 1, 1);
        if (practice.role instanceof UndeadRole) {
            player.sendMessage(Component.text("Monsters leave the Undead alone, so there are no ambushes for you. Try it with another role.", NamedTextColor.YELLOW));
            return true;
        }
        if (monsters().size() >= MOST_MONSTERS) {
            player.sendMessage(Component.text("There are enough monsters already.", NamedTextColor.RED));
            return true;
        }
        switch (room.training.ambushes().send(player, 1)) {
            case SENT -> {
                player.playSound(player.getLocation(), Sound.AMBIENT_CAVE, 1, 1);
                player.sendMessage(Component.text("Something comes out of the dark! In a run, you hear that sound 3 seconds before.", NamedTextColor.RED));
            }
            case PREVENTED -> player.sendMessage(Component.text("Nothing comes, because there's light everywhere around you. That's how you stay safe!", NamedTextColor.GREEN));
            case NOWHERE -> player.sendMessage(Component.text("Nothing can get to you here. Walls keep you safe, too.", NamedTextColor.GREEN));
        }
        return true;
    }

    private static Blueprint draw() {
        Blueprint blueprint = new Blueprint(new BlockVector(-1, -3, -1), new BlockVector(LENGTH, ROOF, WIDTH));
        blueprint.box(-1, -3, -1, LENGTH, 0, WIDTH, Material.BEDROCK);
        blueprint.box(0, -1, 0, LENGTH - 1, 0, WIDTH - 1, Material.STONE);
        blueprint.box(0, 0, 9, LENGTH - 1, 0, 15, Material.COBBLESTONE);
        // No light from the sky
        blueprint.walls(ROOF, Material.BLACK_CONCRETE);
        blueprint.box(-1, ROOF, -1, LENGTH, ROOF, WIDTH, Material.BLACK_CONCRETE);
        for (String half : new String[] {"lower", "upper"}) {
            blueprint.set(EXIT.getBlockX(), half.equals("lower") ? 1 : 2, EXIT.getBlockZ(), "iron_door[facing=east,half=" + half + "]");
        }
        for (int x : new int[] {2, 13, 27, 38}) {
            house(blueprint, x, 2, 7, true);
            house(blueprint, x, 17, 22, false);
        }
        blueprint.set(BELL.getBlockX(), BELL.getBlockY(), BELL.getBlockZ(), "bell[attachment=floor,facing=north]");
        return blueprint;
    }

    /** An empty one with an open door, so that they can come from inside too. */
    private static void house(Blueprint blueprint, int x, int z1, int z2, boolean doorInSouth) {
        blueprint.box(x, 1, z1, x + 7, 4, z2, Material.SPRUCE_PLANKS);
        blueprint.box(x + 1, 1, z1 + 1, x + 6, 3, z2 - 1, Material.AIR);
        for (int corner : new int[] {x, x + 7}) {
            blueprint.box(corner, 1, z1, corner, 4, z1, Material.DARK_OAK_LOG);
            blueprint.box(corner, 1, z2, corner, 4, z2, Material.DARK_OAK_LOG);
        }
        int front = doorInSouth ? z2 : z1;
        blueprint.box(x + 3, 1, front, x + 4, 2, front, Material.AIR);
        blueprint.box(x + 1, 5, z1 + 1, x + 6, 5, z2 - 1, Material.DARK_OAK_PLANKS);
    }
}
