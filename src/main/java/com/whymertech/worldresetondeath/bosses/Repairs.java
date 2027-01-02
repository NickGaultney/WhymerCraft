package com.whymertech.worldresetondeath.bosses;

import java.util.ArrayList;
import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/** Writes down every block that a boss breaks in the overworld, and puts it back when the run is over. */
final class Repairs {

    private static final String PATH = "broken";

    private final BossRecord record;
    private final WorldKeeper worlds;

    Repairs(BossRecord record, WorldKeeper worlds) {
        this.record = record;
        this.worlds = worlds;
    }

    /** Call {@link BossRecord#save} once all of them are gone. */
    void breakBlock(Block block) {
        List<String> broken = record.yaml().getStringList(PATH);
        broken.add(describe(block));
        record.yaml().set(PATH, broken);
        block.setType(Material.AIR, false);
    }

    /** The position, whether players had placed it, and the block itself. Signs have what's on them on top of that. */
    private String describe(Block block) {
        String text = block.getX() + " " + block.getY() + " " + block.getZ() + " " + worlds.isPlaced(block) + " " + block.getBlockData().getAsString();
        if (!(block.getState(false) instanceof Sign sign)) return text;
        StringBuilder all = new StringBuilder(text).append('\n').append(sign.isWaxed());
        for (Side side : Side.values()) {
            SignSide page = sign.getSide(side);
            all.append('\n').append(page.isGlowingText()).append('\n').append(page.getColor() == null ? DyeColor.BLACK : page.getColor());
            for (Component line : page.lines()) all.append('\n').append(GsonComponentSerializer.gson().serialize(line));
        }
        return all.toString();
    }

    /** Leaves out anything that players have put in the same place since. */
    void putBack() {
        World world = Bukkit.getWorld(GameManager.WORLD_NAME);
        List<String> broken = new ArrayList<>(record.yaml().getStringList(PATH));
        if (broken.isEmpty() || world == null) return;
        // The last one first, in case something was broken, built again and broken again
        for (String entry : broken.reversed()) {
            String[] lines = entry.split("\n");
            String[] parts = lines[0].split(" ", 5);
            Block block = world.getBlockAt(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
            if (!block.isEmpty() && !block.isLiquid() && !block.isReplaceable()) continue;
            block.setBlockData(Bukkit.createBlockData(parts[4]), false);
            if (Boolean.parseBoolean(parts[3])) worlds.markBuilt(block);
            if (lines.length > 1 && block.getState() instanceof Sign sign) write(sign, lines);
        }
        record.set(PATH, null);
    }

    private static void write(Sign sign, String[] lines) {
        int next = 1;
        sign.setWaxed(Boolean.parseBoolean(lines[next++]));
        for (Side side : Side.values()) {
            SignSide page = sign.getSide(side);
            page.setGlowingText(Boolean.parseBoolean(lines[next++]));
            page.setColor(DyeColor.valueOf(lines[next++]));
            for (int line = 0; line < 4; line++) page.line(line, GsonComponentSerializer.gson().deserialize(lines[next++]));
        }
        sign.update(true, false);
    }
}
