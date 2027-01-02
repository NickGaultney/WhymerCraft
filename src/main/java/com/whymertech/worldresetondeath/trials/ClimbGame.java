package com.whymertech.worldresetondeath.trials;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.BlockVector;
import org.bukkit.util.BoundingBox;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Up a tower, with boots that can jump twice. The steps don't last long once someone is on them. */
final class ClimbGame extends CourseGame {

    private static final int SECONDS = 150;
    private static final int SKELETONS = 2;
    private static final int CRACKS = 30;
    private static final int GONE = 60;
    private static final int BACK = 160;

    /** How many ticks ago someone got on each step. */
    private final Map<BlockVector, Integer> steppedOn = new HashMap<>();

    ClimbGame(Plugin plugin, GameManager gameManager, Trial trial, SkyPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome, SECONDS);
    }

    @Override
    protected int slotsNeeded() {
        return 1;
    }

    @Override
    protected Relic borrowed() {
        return Relic.WIND_BOOTS;
    }

    @Override
    protected EntityType guard() {
        return EntityType.SKELETON;
    }

    @Override
    protected int guardsPerStage() {
        return scaled(SKELETONS);
    }

    @Override
    protected void lend(Player player) {
        lendArmor(player, EquipmentSlot.FEET, Relic.WIND_BOOTS);
        player.sendMessage(Component.text("You can borrow the Wind Boots. Press jump again in the air for the blue blocks. It works every 3 seconds. Don't wait on the steps, they crumble!", NamedTextColor.GOLD));
    }

    private boolean isStep(BlockVector offset) {
        return course().path().contains(offset) && course().platforms().stream().noneMatch(platform -> platform.center().equals(offset));
    }

    @Override
    void onTick() {
        super.onTick();
        if (!isFighting()) return;
        for (Player player : onlineFighters()) {
            BoundingBox feet = player.getBoundingBox();
            int y = (int) Math.floor(feet.getMinY() - 0.1);
            for (double x : new double[] {feet.getMinX(), feet.getMaxX()}) {
                for (double z : new double[] {feet.getMinZ(), feet.getMaxZ()}) {
                    Block block = world().getBlockAt((int) Math.floor(x), y, (int) Math.floor(z));
                    if (block.isEmpty()) continue;
                    BlockVector offset = new BlockVector(block.getX() - sky.center().getX(), block.getY() - sky.center().getY(), block.getZ() - sky.center().getZ());
                    if (!steppedOn.containsKey(offset) && isStep(offset)) steppedOn.put(offset, 0);
                }
            }
        }
        for (BlockVector offset : List.copyOf(steppedOn.keySet())) {
            int ticks = steppedOn.merge(offset, 1, Integer::sum);
            if (ticks == CRACKS) {
                sky.at(offset).setType(Material.RED_CONCRETE, false);
                world().playSound(sky.at(offset).getLocation(), Sound.BLOCK_DECORATED_POT_SHATTER, 1, 0.8f);
            } else if (ticks == GONE) {
                sky.at(offset).setType(Material.AIR, false);
            } else if (ticks >= BACK) {
                restore(offset);
                steppedOn.remove(offset);
            }
        }
    }

    @Override
    protected void clearFight() {
        super.clearFight();
        steppedOn.keySet().forEach(this::restore);
        steppedOn.clear();
    }
}
