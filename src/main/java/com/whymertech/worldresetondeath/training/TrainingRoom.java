package com.whymertech.worldresetondeath.training;

import com.whymertech.worldresetondeath.DifficultyScaler;
import com.whymertech.worldresetondeath.trials.Relic;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Husk;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BlockVector;

/** One player's room, which they can invite others to. */
final class TrainingRoom {

    /** How high the grass is. */
    static final int HEIGHT = 64;
    /** So far apart that nobody sees another room. */
    private static final int APART = 512;
    /** How long building can take in each tick. A tick has 50 ms, and the run needs most of it. */
    private static final long NANOS_PER_TICK = 6_000_000;
    private static final int BLOCKS_BETWEEN_CHECKS = 50;
    private static final int MOST_MONSTERS = 20;
    static final double DUMMY_HEALTH = 1000;

    final Plugin plugin;
    final World world;
    final int number;
    final UUID owner;
    final Set<UUID> players = new HashSet<>();
    final Set<UUID> invited = new HashSet<>();
    /** Whoever goes in when it's built, and where they start. */
    final Map<UUID, BlockVector> arriving = new HashMap<>();
    /** How many are about to be moved here, so it isn't free even if it's empty. */
    int entering;

    /** What the control panel has set. */
    boolean night = false;
    boolean rain = false;
    int nights = 0;
    int monsterCount = 1;
    int relicStrength = 0;

    private final List<Entity> furniture = new ArrayList<>();
    private final List<Interaction> stands = new ArrayList<>();
    private final Random random = new Random();
    private Husk dummy;
    private BukkitTask building;
    private boolean ready;
    /** The tick when the last player left, or when it was built for someone who never came. */
    int emptySince;

    TrainingRoom(Plugin plugin, World world, int number, UUID owner) {
        this.plugin = plugin;
        this.world = world;
        this.number = number;
        this.owner = owner;
    }

    private int left() {
        return number * APART;
    }

    Block at(BlockVector place) {
        return world.getBlockAt(left() + place.getBlockX(), HEIGHT + place.getBlockY(), place.getBlockZ());
    }

    /** The middle of the block. */
    Location standOn(BlockVector place, float yaw) {
        return new Location(world, left() + place.getBlockX() + 0.5, HEIGHT + place.getBlockY(), place.getBlockZ() + 0.5, yaw, 0);
    }

    boolean contains(Location location) {
        return location.getWorld().equals(world) && Yard.contains(location.getX() - left(), location.getY() - HEIGHT, location.getZ());
    }

    boolean isFixed(Block block) {
        return Yard.isFixed(block.getX() - left(), block.getY() - HEIGHT, block.getZ());
    }

    boolean isReady() {
        return ready;
    }

    private List<int[]> chunks() {
        List<int[]> chunks = new ArrayList<>();
        for (int x = left() - 1 >> 4; x <= left() + Yard.SIZE >> 4; x++) {
            for (int z = -1; z <= Yard.END >> 4; z++) chunks.add(new int[] {x, z});
        }
        return chunks;
    }

    Chunk hiddenChunk() {
        return world.getChunkAt(left() >> 4, 0);
    }

    // ---------------------------------------------------------------- Building it

    /** Builds it a part at a time, so that nobody in the run notices. */
    void build(Runnable whenReady) {
        ready = false;
        if (building != null) building.cancel();
        removeEntities();
        List<CompletableFuture<?>> loading = new ArrayList<>();
        for (int[] chunk : chunks()) {
            loading.add(world.getChunkAtAsync(chunk[0], chunk[1]).thenAccept(loaded -> loaded.addPluginChunkTicket(plugin)));
        }
        CompletableFuture<Void> loaded = CompletableFuture.allOf(loading.toArray(CompletableFuture[]::new));
        building = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            private int next = 0;

            @Override
            public void run() {
                if (!loaded.isDone()) return;
                long end = System.nanoTime() + NANOS_PER_TICK;
                for (; next < Yard.count() && (next % BLOCKS_BETWEEN_CHECKS != 0 || System.nanoTime() < end); next++) {
                    Block block = at(Yard.place(next));
                    BlockData data = Yard.block(next);
                    if (data == null ? !block.getType().isAir() : !block.getBlockData().equals(data)) {
                        if (data == null) block.setType(Material.AIR, false);
                        else block.setBlockData(data, false);
                    }
                }
                if (next < Yard.count()) return;
                building.cancel();
                building = null;
                removeEntities(); // Things may have fallen out of chests
                clearHidden();
                furnish();
                emptySince = Bukkit.getCurrentTick();
                ready = true;
                whenReady.run();
            }
        }, 1, 1);
    }

    /** The brewing stands of scientists. */
    private void clearHidden() {
        Chunk chunk = hiddenChunk();
        for (int i = 0; i < 256; i++) {
            Block block = chunk.getBlock(i % 16, world.getMinHeight(), i / 16);
            if (!block.getType().isAir()) block.setType(Material.AIR, false);
        }
    }

    private void furnish() {
        label(Yard.EXIT, -0.6, 2.6, "Back to the lobby", NamedTextColor.YELLOW);
        label(new BlockVector(23, 1, Yard.SIZE), 0.5, 3.4, "Relics", NamedTextColor.AQUA);
        label(new BlockVector(30, 1, 27), 0, 1.2, "25 blocks to the targets", NamedTextColor.WHITE);
        Relic[] relics = Relic.values();
        for (int i = 0; i < Math.min(relics.length, Yard.stands()); i++) {
            Relic relic = relics[i];
            Location middle = standOn(Yard.stand(i), 0);
            furniture.add(world.spawn(middle.clone().add(0, 1.5, 0), ItemDisplay.class, display -> {
                display.setPersistent(false);
                display.setItemStack(new ItemStack(relic.material()));
                display.setBillboard(Display.Billboard.VERTICAL);
                display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
            }));
            label(Yard.stand(i), 0, 2.1, relic.title(), NamedTextColor.AQUA);
            Interaction click = world.spawn(middle, Interaction.class, interaction -> {
                interaction.setPersistent(false);
                interaction.setInteractionWidth(1.1f);
                interaction.setInteractionHeight(2);
                interaction.setResponsive(true);
            });
            furniture.add(click);
            stands.add(click);
        }
    }

    private void label(BlockVector place, double x, double y, String text, NamedTextColor color) {
        furniture.add(world.spawn(standOn(place, 0).add(x, y, 0), TextDisplay.class, display -> {
            display.setPersistent(false);
            display.setBillboard(Display.Billboard.CENTER);
            display.text(Component.text(text, color));
        }));
    }

    /** The relic whose stand this is, or null. */
    Relic relicOf(Entity entity) {
        int index = entity instanceof Interaction ? stands.indexOf(entity) : -1;
        return index < 0 ? null : Relic.values()[index];
    }

    /** Everything but the players. */
    private void removeEntities() {
        furniture.clear();
        stands.clear();
        dummy = null;
        for (int[] spot : chunks()) {
            if (!world.isChunkLoaded(spot[0], spot[1])) continue;
            for (Entity entity : world.getChunkAt(spot[0], spot[1]).getEntities()) {
                if (!(entity instanceof Player)) entity.remove();
            }
        }
    }

    /** The blocks stay until someone else gets this place. */
    void remove() {
        if (building != null) building.cancel();
        building = null;
        ready = false;
        removeEntities();
        for (int[] chunk : chunks()) world.removePluginChunkTicket(chunk[0], chunk[1], plugin);
    }

    // ---------------------------------------------------------------- What's going on in it

    List<Player> playersInside() {
        return players.stream().map(Bukkit::getPlayer).filter(player -> player != null).toList();
    }

    private List<Entity> entities() {
        return world.getEntities().stream().filter(entity -> entity.getLocation().getX() >= left() - APART / 2.0 && entity.getLocation().getX() < left() + APART / 2.0).toList();
    }

    List<Mob> monsters() {
        return entities().stream().filter(entity -> entity instanceof Mob && !entity.equals(dummy)).map(Mob.class::cast).toList();
    }

    void removeMonsters() {
        monsters().forEach(Entity::remove);
    }

    /** Returns whether there was room for all of them. */
    boolean spawn(EntityType type) {
        for (int i = 0; i < monsterCount; i++) {
            if (monsters().size() >= MOST_MONSTERS) return false;
            Location spot = standOn(Yard.MONSTERS, 0).add(random.nextDouble(-3, 3), 0, random.nextDouble(-3, 3));
            while (!spot.getBlock().isPassable() && contains(spot)) spot.add(0, 1, 0); // Someone may have built something there
            Mob monster = (Mob) world.spawnEntity(spot, type);
            monster.setRemoveWhenFarAway(false);
            makeStrong(monster);
        }
        return true;
    }

    private void makeStrong(LivingEntity monster) {
        DifficultyScaler.setSpeed(monster, DifficultyScaler.normalLevel(nights));
    }

    void updateMonsters() {
        monsters().forEach(this::makeStrong);
    }

    /** One that stands still and says how hard it's hit. */
    void putDummy() {
        if (dummy != null) dummy.remove();
        dummy = world.spawn(standOn(Yard.DUMMY, 180), Husk.class, false, husk -> {
            husk.setPersistent(false);
            husk.setAdult();
            husk.setAI(false);
            husk.setSilent(true);
            husk.setCanPickupItems(false);
            husk.getEquipment().clear();
            husk.getAttribute(Attribute.MAX_HEALTH).setBaseValue(DUMMY_HEALTH);
            husk.setHealth(DUMMY_HEALTH);
            husk.customName(Component.text("Hit me!", NamedTextColor.YELLOW));
            husk.setCustomNameVisible(true);
        });
    }

    boolean isDummy(Entity entity) {
        return entity.equals(dummy);
    }

    /** @param damage how much health it loses */
    void showDamage(double damage) {
        Husk hit = dummy;
        hit.customName(Component.text(Math.round(damage * 10) / 10.0 + " damage", NamedTextColor.RED)
            .append(Component.text(" (" + Math.round(damage * 5) / 10.0 + " hearts)", NamedTextColor.GRAY)));
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (hit.isValid()) hit.setHealth(DUMMY_HEALTH);
        });
    }

    void everySecond() {
        // Endermen teleport away, and other things fall out when someone breaks the rules
        for (Entity entity : entities()) {
            if (entity instanceof Mob && !contains(entity.getLocation())) entity.remove();
            else if (entity instanceof Item && entity.getTicksLived() > 60 * 20) entity.remove();
        }
        if (dummy != null && !dummy.isValid()) putDummy();
        grow();
    }

    /** Nothing grows on its own here, because then everything else would change too. */
    private void grow() {
        List<BlockVector> field = Yard.field();
        for (int i = 0; i < 3; i++) {
            Block block = at(field.get(random.nextInt(field.size())));
            if (!(block.getBlockData() instanceof Ageable crop) || crop.getAge() == crop.getMaximumAge()) continue;
            crop.setAge(crop.getAge() + 1);
            block.setBlockData(crop);
        }
    }
}
