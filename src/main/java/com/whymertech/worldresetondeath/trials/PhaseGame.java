package com.whymertech.worldresetondeath.trials;

import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Across gaps that are too wide to jump, and past walls that open and close. */
final class PhaseGame extends CourseGame {

    private static final int SECONDS = 105;
    private static final int CYCLE = 80;
    private static final int OPEN = 20;

    PhaseGame(Plugin plugin, GameManager gameManager, Trial trial, SkyPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome, SECONDS);
    }

    @Override
    protected int slotsNeeded() {
        return 1;
    }

    @Override
    protected Relic borrowed() {
        return Relic.BLINK_STONE;
    }

    @Override
    protected EntityType guard() {
        return EntityType.SHULKER;
    }

    @Override
    protected int guardsPerStage() {
        return scaled(1);
    }

    /** What the shulkers did to them is over, or they'd float off again. */
    @Override
    protected void onPutBack(Player player) {
        player.removePotionEffect(PotionEffectType.LEVITATION);
    }

    @Override
    protected void onArrival(Player player) {
        player.removePotionEffect(PotionEffectType.LEVITATION);
    }

    @Override
    protected void lend(Player player) {
        lend(player, Relic.BLINK_STONE);
        player.sendMessage(Component.text("You can borrow the Blink Stone. Right-click with it to get across a gap. It works every 6 seconds here, but not through walls.", NamedTextColor.GOLD));
    }

    @Override
    void onTick() {
        super.onTick();
        if (world().getPlayers().stream().noneMatch(player -> sky.isInRoom(player.getLocation()))) return; // Nobody to see it, and it may not be loaded
        int tick = Bukkit.getCurrentTick();
        for (Course.Gate gate : course().gates()) {
            if (!isThere(gate.stage())) continue;
            boolean open = (tick + gate.phase()) % CYCLE < OPEN;
            List<Block> blocks = gate.blocks().stream().map(sky::at).toList();
            if (blocks.getFirst().isEmpty() == open) continue;
            // Nobody should get stuck in it
            if (!open && world().getPlayers().stream().anyMatch(player -> blocks.stream().anyMatch(block -> block.getBoundingBox().overlaps(player.getBoundingBox()) || player.getLocation().getBlock().equals(block) || player.getEyeLocation().getBlock().equals(block)))) continue;
            blocks.forEach(block -> block.setType(open ? Material.AIR : Course.GATE, false));
        }
    }
}
