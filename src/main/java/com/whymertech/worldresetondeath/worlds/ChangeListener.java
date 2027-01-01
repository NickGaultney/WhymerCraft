package com.whymertech.worldresetondeath.worlds;

import java.util.List;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.loot.Lootable;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.worlds.WorldRecord.Dug;
import com.whymertech.worldresetondeath.worlds.WorldRecord.Loot;
import com.whymertech.worldresetondeath.worlds.WorldRecord.Thing;

import io.papermc.paper.event.player.PlayerItemFrameChangeEvent;

/** Writes down what changes in a world, so that the natural parts can come back and the rest can stay. */
final class ChangeListener implements Listener {

    /** They only appear when the world is made, and some objectives need them. */
    private static final List<EntityType> ONCE_ONLY = List.of(EntityType.EVOKER, EntityType.VINDICATOR, EntityType.ELDER_GUARDIAN, EntityType.SHULKER, EntityType.PIGLIN_BRUTE);

    private final WorldKeeper keeper;

    ChangeListener(WorldKeeper keeper) {
        this.keeper = keeper;
    }

    private WorldRecord record(World world) {
        return GameManager.isGameWorld(world) ? keeper.record(world) : null;
    }

    // ---------------------------------------------------------------- Blocks that go

    /** Call this while the block is still there. */
    static void remove(WorldKeeper keeper, Block block) {
        WorldRecord record = keeper.record(block.getWorld());
        if (record == null || keeper.isInArena(block)) return;
        long cell = Cells.of(block);
        if (record.unplace(cell)) return;

        Material type = block.getType();
        if (!type.isSolid() || isNoResource(type)) return;
        String data = block.getBlockData().getAsString();
        if (keeper.info() != null && keeper.info().isOld() && !Resources.isOre(data)) return; // Players may have put it there

        String extra = null;
        if (type.asBlockType().createBlockData().createBlockState() instanceof org.bukkit.block.TileState) {
            BlockState state = block.getState(false);
            if (state instanceof Lootable lootable && lootable.hasLootTable()) {
                record.addLoot(cell, new Loot(data, lootable.getLootTable().getKey().toString()));
                return;
            }
            if (isKnownLoot(record, cell)) return;
            if (state instanceof CreatureSpawner spawner && spawner.getSpawnedType() != null) extra = spawner.getSpawnedType().name();
        }
        record.dig(cell, new Dug(data, extra, isBySky(record, block), isByCave(record, block)));
    }

    private static boolean isKnownLoot(WorldRecord record, long cell) {
        var chunk = record.loot.get(Cells.chunk(cell));
        return chunk != null && chunk.containsKey(cell);
    }

    /** Half a door or bed is no use, and plants that grow by themselves don't need help. */
    private static boolean isNoResource(Material type) {
        return Tag.DOORS.isTagged(type) || Tag.BEDS.isTagged(type) || type == Material.CACTUS || type == Material.BAMBOO || type == Material.MOVING_PISTON
            || type == Material.PISTON_HEAD || type == Material.FROSTED_ICE;
    }

    private static boolean isBySky(WorldRecord record, Block block) {
        return block.getY() >= block.getWorld().getHighestBlockYAt(block.getX(), block.getZ()) && !record.dug.containsKey(Cells.side(Cells.of(block), 3));
    }

    private static boolean isByCave(WorldRecord record, Block block) {
        long cell = Cells.of(block);
        for (int side = 0; side < 6; side++) {
            int[] to = Cells.SIDES[side];
            if (!record.dug.containsKey(Cells.side(cell, side)) && block.getWorld().isChunkLoaded(block.getX() + to[0] >> 4, block.getZ() + to[2] >> 4)
                && block.getRelative(to[0], to[1], to[2]).isEmpty()) return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (record(event.getBlock().getWorld()) != null) remove(keeper, event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        if (record(event.getLocation().getWorld()) != null) event.blockList().forEach(block -> remove(keeper, block));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent event) {
        if (record(event.getBlock().getWorld()) != null) event.blockList().forEach(block -> remove(keeper, block));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (record(event.getBlock().getWorld()) != null) remove(keeper, event.getBlock());
    }

    /** Happens after a tree has been cut down. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDecay(LeavesDecayEvent event) {
        if (record(event.getBlock().getWorld()) != null) remove(keeper, event.getBlock());
    }

    // ---------------------------------------------------------------- Blocks that appear

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Block block = event.getBlock();
        WorldRecord record = record(block.getWorld());
        if (record == null || keeper.isInArena(block)) return;
        place(record, block);
        // The other half of a door or bed
        if (block.getBlockData() instanceof org.bukkit.block.data.type.Door) place(record, block.getRelative(BlockFace.UP));
        if (block.getBlockData() instanceof org.bukkit.block.data.type.Bed bed) place(record, block.getRelative(bed.getFacing()));
    }

    private static void place(WorldRecord record, Block block) {
        if (!block.isEmpty()) record.place(Cells.of(block), Kind.of(block));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrow(StructureGrowEvent event) {
        WorldRecord record = record(event.getWorld());
        if (record == null) return;
        for (BlockState state : event.getBlocks()) {
            if (state.getType().isSolid()) record.place(Cells.pack(state.getX(), state.getY(), state.getZ()), Kind.GROWN);
        }
    }

    /** Cobblestone generators and the like. Snow and ice form everywhere, and nobody mines them for a living. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onForm(BlockFormEvent event) {
        WorldRecord record = record(event.getBlock().getWorld());
        Material type = event.getNewState().getType();
        if (record == null || !type.isSolid() || type == Material.ICE || type == Material.FROSTED_ICE || type == Material.SNOW) return;
        record.place(Cells.of(event.getBlock()), Kind.GROWN);
    }

    /** A dragon egg jumps away when it's touched. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEggJump(BlockFromToEvent event) {
        if (event.getBlock().getType() != Material.DRAGON_EGG) return;
        WorldRecord record = record(event.getBlock().getWorld());
        if (record == null) return;
        record.unplace(Cells.of(event.getBlock()));
        record.place(Cells.of(event.getToBlock()), Kind.TREASURE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEggLand(EntityChangeBlockEvent event) {
        WorldRecord record = event.getTo() == Material.DRAGON_EGG ? record(event.getBlock().getWorld()) : null;
        if (record != null) record.place(Cells.of(event.getBlock()), Kind.TREASURE);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onUnload(ChunkUnloadEvent event) {
        if (record(event.getWorld()) != null) keeper.forgetMissing(event.getChunk());
    }

    // ---------------------------------------------------------------- Natural chests

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLoot(LootGenerateEvent event) {
        WorldRecord record = record(event.getWorld());
        if (record == null || event.isPlugin()) return;
        InventoryHolder holder = event.getInventoryHolder();
        String table = event.getLootTable().getKey().toString();
        if (holder instanceof DoubleChest chest) holder = chest.getLeftSide();
        if (holder instanceof StorageMinecart cart) {
            cart.getPersistentDataContainer().set(FreshStart.NATURAL, PersistentDataType.BOOLEAN, true);
            addCart(record, cart, table);
        } else if (holder instanceof BlockState state && record.kindAt(Cells.of(state.getBlock())) == null) {
            record.addLoot(Cells.of(state.getBlock()), new Loot(state.getBlockData().getAsString(), table));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreakCart(VehicleDestroyEvent event) {
        WorldRecord record = record(event.getVehicle().getWorld());
        if (record != null && event.getVehicle() instanceof StorageMinecart cart && cart.hasLootTable()) addCart(record, cart, cart.getLootTable().getKey().toString());
    }

    private static void addCart(WorldRecord record, StorageMinecart cart, String table) {
        var home = cart.getOrigin() == null ? cart.getLocation() : cart.getOrigin();
        record.addThing(new Thing(FreshStart.CART, table, home.getX(), home.getY(), home.getZ()));
    }

    // ---------------------------------------------------------------- Monsters and item frames

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        Entity mob = event.getEntity();
        WorldRecord record = ONCE_ONLY.contains(mob.getType()) ? record(mob.getWorld()) : null;
        if (record == null) return;
        SpawnReason reason = mob.getEntitySpawnReason();
        if (reason != SpawnReason.DEFAULT && reason != SpawnReason.CHUNK_GEN && !mob.getPersistentDataContainer().has(FreshStart.NATURAL)) return;
        var home = mob.getOrigin() == null ? mob.getLocation() : mob.getOrigin();
        record.addThing(new Thing(FreshStart.MONSTER, mob.getType().name(), home.getX(), home.getY(), home.getZ()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHang(HangingPlaceEvent event) {
        if (record(event.getEntity().getWorld()) != null) event.getEntity().getPersistentDataContainer().set(FreshStart.PLACED, PersistentDataType.BOOLEAN, true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTakeFromFrame(PlayerItemFrameChangeEvent event) {
        if (event.getAction() == PlayerItemFrameChangeEvent.ItemFrameChangeAction.REMOVE) rememberFrame(event.getItemFrame());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreakFrame(HangingBreakEvent event) {
        if (event.getEntity() instanceof ItemFrame frame) rememberFrame(frame);
    }

    /** The only natural ones are in end ships, and have an elytra. */
    private void rememberFrame(ItemFrame frame) {
        WorldRecord record = record(frame.getWorld());
        if (record == null || !FreshStart.isNaturalElytra(frame)) return;
        record.addThing(new Thing(FreshStart.FRAME, frame.getFacing().name(), frame.getX(), frame.getY(), frame.getZ()));
    }

    /** Whether this chunk has chests and so on that players use, which means that there may be items to count. */
    static boolean hasContainers(WorldRecord record, long chunk) {
        return record.loot.containsKey(chunk) || record.placed.getOrDefault(chunk, java.util.Map.of()).containsValue(Kind.HOME);
    }
}
