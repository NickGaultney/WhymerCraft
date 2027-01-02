package com.whymertech.worldresetondeath.trials;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import com.whymertech.worldresetondeath.GameManager;

/** What stands at spawn: the board with trials and the vault with relics. They aren't real blocks, so nothing has to make place for them. */
final class SpawnStands implements Listener {

    enum Kind {
        BOARD("Trials", Material.LECTERN), VAULT("Relics", Material.VAULT);

        private final String title;
        private final Material block;

        Kind(String title, Material block) {
            this.title = title;
            this.block = block;
        }
    }

    /** @param spot the block that it's in */
    private record Stand(Block spot, List<Entity> parts) {
        private boolean isIntact() {
            return parts.stream().allMatch(Entity::isValid) && spot.isPassable();
        }
    }

    private static final int NEAREST = 3;
    private static final int FARTHEST = 9;
    private static final int UP_AND_DOWN = 3;
    private static final int APART = 3;

    private final GameManager gameManager;
    private final Map<Kind, Consumer<Player>> actions;
    private final Map<Kind, Stand> stands = new EnumMap<>(Kind.class);

    SpawnStands(GameManager gameManager, Consumer<Player> openBoard, Consumer<Player> openVault) {
        this.gameManager = gameManager;
        this.actions = Map.of(Kind.BOARD, openBoard, Kind.VAULT, openVault);
    }

    void everySecond() {
        Location spawn = gameManager.getGameSpawnLocation();
        if (!spawn.getWorld().isChunkLoaded(spawn.getBlockX() >> 4, spawn.getBlockZ() >> 4)) return;
        for (Kind kind : Kind.values()) {
            Stand stand = stands.get(kind);
            if (stand != null && !stand.spot().getWorld().isChunkLoaded(stand.spot().getX() >> 4, stand.spot().getZ() >> 4)) continue;
            if (stand != null && stand.isIntact()) {
                stand.spot().getWorld().spawnParticle(Particle.END_ROD, stand.spot().getLocation().add(0.5, 1.3, 0.5), 1, 0.3, 0.3, 0.3, 0.01);
                continue;
            }
            remove(kind);
            Block spot = findSpot(spawn, true);
            if (spot == null) spot = findSpot(spawn, false);
            if (spot != null) stands.put(kind, create(kind, spot));
        }
    }

    void removeAll() {
        for (Kind kind : Kind.values()) remove(kind);
    }

    private void remove(Kind kind) {
        Stand stand = stands.remove(kind);
        if (stand != null) stand.parts().forEach(Entity::remove);
    }

    /** @param outside whether it has to be in the open, and not in a house */
    private Block findSpot(Location spawn, boolean outside) {
        World world = spawn.getWorld();
        Block middle = spawn.getBlock();
        for (int distance = NEAREST; distance <= FARTHEST; distance++) {
            for (int i = -distance; i <= distance; i++) {
                for (int[] side : new int[][] {{i, distance}, {i, -distance}, {distance, i}, {-distance, i}}) {
                    for (int y : IntStream.rangeClosed(-UP_AND_DOWN, UP_AND_DOWN).boxed().sorted((a, b) -> Math.abs(a) - Math.abs(b)).toList()) {
                        Block spot = middle.getRelative(side[0], y, side[1]);
                        if (!world.isChunkLoaded(spot.getX() >> 4, spot.getZ() >> 4) || !isFree(spot) || !isFree(spot.getRelative(0, 1, 0))) continue;
                        if (!spot.getRelative(0, -1, 0).getType().isOccluding()) continue;
                        if (outside && world.getHighestBlockYAt(spot.getX(), spot.getZ(), HeightMap.MOTION_BLOCKING_NO_LEAVES) >= spot.getY()) continue;
                        if (stands.values().stream().map(Stand::spot).anyMatch(other -> other.getLocation().distance(spot.getLocation()) < APART)) continue;
                        return spot;
                    }
                }
            }
        }
        return null;
    }

    private static boolean isFree(Block block) {
        return block.isPassable() && !block.isLiquid();
    }

    private Stand create(Kind kind, Block spot) {
        World world = spot.getWorld();
        Location corner = spot.getLocation();
        BlockDisplay block = world.spawn(corner, BlockDisplay.class, display -> {
            display.setPersistent(false);
            display.setBlock(kind.block.createBlockData());
            display.setGlowing(true);
        });
        TextDisplay text = world.spawn(corner.clone().add(0.5, 1.5, 0.5), TextDisplay.class, display -> {
            display.setPersistent(false);
            display.setBillboard(Display.Billboard.CENTER);
            display.text(Component.text(kind.title, NamedTextColor.GOLD).appendNewline().append(Component.text("Right-click", NamedTextColor.GRAY)));
        });
        Interaction click = world.spawn(corner.clone().add(0.5, 0, 0.5), Interaction.class, interaction -> {
            interaction.setPersistent(false);
            interaction.setInteractionWidth(1.1f);
            interaction.setInteractionHeight(1.2f);
            interaction.setResponsive(true);
        });
        return new Stand(spot, List.of(block, text, click));
    }

    private Kind kindOf(Entity entity) {
        return stands.entrySet().stream().filter(stand -> stand.getValue().parts().contains(entity)).map(Map.Entry::getKey).findFirst().orElse(null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(PlayerInteractEntityEvent event) {
        Kind kind = event.getRightClicked() instanceof Interaction ? kindOf(event.getRightClicked()) : null;
        if (kind == null) return;
        event.setCancelled(true);
        actions.get(kind).accept(event.getPlayer());
    }

    /** Players try both buttons. */
    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        Kind kind = event.getEntity() instanceof Interaction && event.getDamager() instanceof Player ? kindOf(event.getEntity()) : null;
        if (kind != null) actions.get(kind).accept((Player) event.getDamager());
    }
}
