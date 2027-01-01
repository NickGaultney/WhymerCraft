package com.whymertech.worldresetondeath.worlds;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.BrewingStand;
import org.bukkit.block.Campfire;
import org.bukkit.block.Chest;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.block.Furnace;
import org.bukkit.block.Jukebox;
import org.bukkit.block.TrialSpawner;
import org.bukkit.block.Vault;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Allay;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.Wither;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.LootTable;
import org.bukkit.loot.Lootable;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.CurseEffects;
import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.challenges.Arenas;
import com.whymertech.worldresetondeath.roles.TrapperRole;
import com.whymertech.worldresetondeath.worlds.WorldRecord.Dug;
import com.whymertech.worldresetondeath.worlds.WorldRecord.Loot;
import com.whymertech.worldresetondeath.worlds.WorldRecord.Thing;

import io.papermc.paper.block.TileStateInventoryHolder;

/**
 * Takes all items out of a world that was played in before, and brings back what's natural. It does that for each part
 * of the world when it's loaded for the first time in a run, so that nobody has to wait for it.
 */
final class FreshStart implements Listener {

    static final String CART = "cart";
    static final String MONSTER = "monster";
    static final String FRAME = "frame";

    /** A chest minecart that has been opened, or a monster that was brought back. */
    static final NamespacedKey NATURAL = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "natural");
    static final NamespacedKey PLACED = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "placed");
    /** The last run that a chunk, or what lives in it, was prepared for. */
    private static final NamespacedKey BLOCKS_RUN = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "run");
    private static final NamespacedKey ENTITIES_RUN = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "entities_run");
    private static final float WAS_PICKED_UP = 1;

    private final WorldKeeper keeper;

    FreshStart(WorldKeeper keeper) {
        this.keeper = keeper;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLoad(ChunkLoadEvent event) {
        if (GameManager.isGameWorld(event.getWorld())) clean(keeper, event.getChunk(), event.isNewChunk());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLoad(EntitiesLoadEvent event) {
        if (GameManager.isGameWorld(event.getWorld())) cleanEntities(keeper, event.getChunk(), event.getEntities());
    }

    private static int lastRun(WorldKeeper keeper, Chunk chunk, NamespacedKey key) {
        // Ones without a mark are from before there were any, so they belong to the run in which that started
        int since = keeper.info() == null ? keeper.run() : keeper.info().since();
        return chunk.getPersistentDataContainer().getOrDefault(key, PersistentDataType.INTEGER, since);
    }

    static boolean isClean(WorldKeeper keeper, Chunk chunk) {
        return lastRun(keeper, chunk, BLOCKS_RUN) == keeper.run();
    }

    static void clean(WorldKeeper keeper, Chunk chunk, boolean isNew) {
        WorldRecord record = keeper.record(chunk.getWorld());
        var marks = chunk.getPersistentDataContainer();
        if (isNew) {
            marks.set(BLOCKS_RUN, PersistentDataType.INTEGER, keeper.run());
            marks.set(ENTITIES_RUN, PersistentDataType.INTEGER, keeper.run());
            return;
        }
        if (record == null) return; // Done once the world is open
        if (!isClean(keeper, chunk)) {
            try {
                cleanBlocks(keeper, chunk, record);
            } catch (RuntimeException e) {
                Bukkit.getLogger().log(Level.SEVERE, "Couldn't fully prepare chunk " + chunk.getX() + " " + chunk.getZ() + " in " + chunk.getWorld().getName(), e);
            }
            marks.set(BLOCKS_RUN, PersistentDataType.INTEGER, keeper.run());
        }
        if (chunk.isEntitiesLoaded()) cleanEntities(keeper, chunk, List.of(chunk.getEntities()));
    }

    // ---------------------------------------------------------------- Blocks

    private static void cleanBlocks(WorldKeeper keeper, Chunk chunk, WorldRecord record) {
        World world = chunk.getWorld();
        for (BlockState state : chunk.getTileEntities(false)) empty(state);

        Map<Long, Kind> placed = record.placed.getOrDefault(chunk.getChunkKey(), Map.of());
        for (long cell : List.copyOf(placed.keySet())) {
            if (placed.get(cell) != Kind.TREASURE) continue;
            Block block = blockAt(world, cell);
            if (block.getType() == Material.DRAGON_EGG || block.getType() == Material.HEAVY_CORE) block.setType(Material.AIR, false);
            record.unplace(cell);
        }

        record.growing.getOrDefault(chunk.getChunkKey(), Map.of()).forEach((cell, dug) -> grow(record, blockAt(world, cell), cell, dug));
        record.done.add(chunk.getChunkKey());
        record.loot.getOrDefault(chunk.getChunkKey(), Map.of()).forEach((cell, loot) -> refill(record, blockAt(world, cell), cell, loot));
        record.change();
    }

    private static Block blockAt(World world, long cell) {
        return world.getBlockAt(Cells.x(cell), Cells.y(cell), Cells.z(cell));
    }

    private static boolean isFree(WorldRecord record, Block block, long cell) {
        return block.isEmpty() || block.isLiquid() || block.isReplaceable() || record.kindAt(cell) == Kind.LIGHT;
    }

    private static void grow(WorldRecord record, Block block, long cell, Dug dug) {
        if (!isFree(record, block, cell)) {
            record.dig(cell, dug); // Maybe another time
            return;
        }
        record.unplace(cell);
        block.setBlockData(Bukkit.createBlockData(dug.block()), false);
        if (dug.extra() != null && block.getState() instanceof CreatureSpawner spawner) {
            spawner.setSpawnedType(EntityType.valueOf(dug.extra()));
            spawner.update(true, false);
        }
    }

    private static void refill(WorldRecord record, Block block, long cell, Loot loot) {
        var data = Bukkit.createBlockData(loot.block());
        if (block.getType() != data.getMaterial()) {
            if (!isFree(record, block, cell)) return;
            record.unplace(cell);
            block.setBlockData(data, false);
        }
        LootTable table = Bukkit.getLootTable(NamespacedKey.fromString(loot.table()));
        if (table != null && block.getState() instanceof Lootable lootable) {
            lootable.setLootTable(table, new Random().nextLong());
            ((BlockState) lootable).update(true, false);
        }
    }

    /** Works on the block itself, not on a copy of it. */
    private static void empty(BlockState state) {
        if (state instanceof Lootable lootable && lootable.hasLootTable()) return; // Nobody has opened it yet
        switch (state) {
            case Vault vault -> List.copyOf(vault.getRewardedPlayers()).forEach(vault::removeRewardedPlayer);
            case TrialSpawner spawner -> spawner.setCooldownEnd(0);
            case Campfire campfire -> {
                for (int slot = 0; slot < campfire.getSize(); slot++) campfire.setItem(slot, null);
            }
            case Jukebox jukebox -> {
                if (!jukebox.getInventory().isEmpty()) jukebox.getInventory().clear();
                changeData(state, "has_record=true", "has_record=false");
            }
            case Chest chest -> chest.getBlockInventory().clear(); // The other half may not be loaded
            case TileStateInventoryHolder holder -> {
                holder.getInventory().clear();
                if (holder instanceof Furnace furnace) {
                    furnace.setBurnTime((short) 0);
                    furnace.setCookTime((short) 0);
                    furnace.setRecipesUsed(Map.of()); // They hold on to experience
                    changeData(state, "lit=true", "lit=false");
                }
                if (holder instanceof BrewingStand stand) {
                    stand.setBrewingTime(0);
                    stand.setFuelLevel(0);
                    changeData(state, "=true", "=false");
                }
                if (state.getType() == Material.LECTERN) changeData(state, "has_book=true", "has_book=false");
                if (state.getType() == Material.CHISELED_BOOKSHELF) changeData(state, "_occupied=true", "_occupied=false");
            }
            default -> {}
        }
    }

    private static void changeData(BlockState state, String from, String to) {
        Block block = state.getBlock();
        String data = block.getBlockData().getAsString();
        if (data.contains(from)) block.setBlockData(Bukkit.createBlockData(data.replace(from, to)), false);
    }

    // ---------------------------------------------------------------- Everything that moves

    private static void cleanEntities(WorldKeeper keeper, Chunk chunk, List<Entity> entities) {
        WorldRecord record = keeper.record(chunk.getWorld());
        if (record == null || lastRun(keeper, chunk, ENTITIES_RUN) == keeper.run()) return;
        chunk.getPersistentDataContainer().set(ENTITIES_RUN, PersistentDataType.INTEGER, keeper.run());
        for (Entity entity : entities) {
            if (!(entity instanceof Player)) clean(entity);
        }

        List<Thing> things = record.things.remove(chunk.getChunkKey());
        if (things == null) return;
        record.change();
        for (Thing thing : things) bringBack(chunk.getWorld(), thing);
    }

    private static void clean(Entity entity) {
        if (entity instanceof Item || entity instanceof AbstractArrow || entity instanceof ExperienceOrb || entity instanceof Wither || isLeftOver(entity)) {
            entity.remove();
            return;
        }
        if (entity instanceof ItemFrame frame) {
            if (!isNaturalElytra(frame)) frame.setItem(null, false);
            return;
        }
        if (entity instanceof StorageMinecart && entity.getPersistentDataContainer().has(NATURAL)) {
            entity.remove(); // A full one appears where it used to be
            return;
        }
        if (entity instanceof Lootable lootable && !(entity instanceof Mob) && lootable.hasLootTable()) return;
        if (entity instanceof InventoryHolder holder) holder.getInventory().clear();
        if (!(entity instanceof LivingEntity living) || living.getEquipment() == null) return;

        var equipment = living.getEquipment();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (!living.canUseEquipmentSlot(slot) || equipment.getItem(slot).isEmpty()) continue;
            boolean fromPlayer = !(living instanceof Mob) || living instanceof Allay || living instanceof Animals && (slot == EquipmentSlot.SADDLE || slot == EquipmentSlot.BODY)
                || equipment.getDropChance(slot) >= WAS_PICKED_UP;
            if (fromPlayer) equipment.setItem(slot, ItemStack.empty(), true);
        }
    }

    /** Monsters that belong to what went on in the last run, or that would be gone by now if anyone had been near. */
    private static boolean isLeftOver(Entity entity) {
        if (TrapperRole.isPlayerZombie(entity) || Arenas.isArenaMob(entity) || CurseEffects.isHunter(entity)) return true;
        if (entity instanceof Boss || entity instanceof Shulker) return false; // These always stay, even though they don't say so
        return entity instanceof Enemy && entity instanceof Mob mob && mob.getRemoveWhenFarAway() && mob.customName() == null && !mob.isInsideVehicle();
    }

    static boolean isNaturalElytra(ItemFrame frame) {
        return frame.getWorld().getName().equals(GameManager.END_WORLD_NAME) && frame.getItem().getType() == Material.ELYTRA && !frame.getPersistentDataContainer().has(PLACED);
    }

    private static void bringBack(World world, Thing thing) {
        Location place = new Location(world, thing.x(), thing.y(), thing.z());
        switch (thing.what()) {
            case CART -> {
                LootTable table = Bukkit.getLootTable(NamespacedKey.fromString(thing.detail()));
                world.spawn(place, StorageMinecart.class, cart -> cart.setLootTable(table, new Random().nextLong()));
            }
            case MONSTER -> world.spawnEntity(place, EntityType.valueOf(thing.detail()), SpawnReason.CUSTOM, mob -> {
                mob.getPersistentDataContainer().set(NATURAL, PersistentDataType.BOOLEAN, true);
                mob.setPersistent(true);
                ((LivingEntity) mob).setRemoveWhenFarAway(false);
            });
            case FRAME -> {
                ItemFrame frame = world.getNearbyEntitiesByType(ItemFrame.class, place, 0.5).stream().findFirst().orElse(null);
                if (frame == null) frame = world.spawn(place, ItemFrame.class, made -> made.setFacingDirection(BlockFace.valueOf(thing.detail()), true));
                frame.getPersistentDataContainer().remove(PLACED);
                frame.setItem(new ItemStack(Material.ELYTRA), false);
            }
            default -> {}
        }
    }
}
