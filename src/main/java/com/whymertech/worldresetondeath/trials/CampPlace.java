package com.whymertech.worldresetondeath.trials;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.BlockVector;

/**
 * Where a hunt starts, and the chests it has put in the world so far.
 *
 * @param camp the block in the middle, level with the ground
 */
record CampPlace(Block camp, List<Block> chests) implements TrialPlace {

    private static final double REACH = 8;

    static CampPlace create(Block camp) {
        return new CampPlace(camp, new ArrayList<>());
    }

    static CampPlace load(ConfigurationSection section, World world) {
        List<Integer> camp = section.getIntegerList("camp");
        CampPlace place = create(world.getBlockAt(camp.get(0), camp.get(1), camp.get(2)));
        for (List<?> chest : chestsIn(section)) place.chests.add(blockAt(world, chest));
        return place;
    }

    private static List<List<?>> chestsIn(ConfigurationSection section) {
        List<List<?>> chests = new ArrayList<>();
        for (Object chest : section.getList("chests", List.of())) chests.add((List<?>) chest);
        return chests;
    }

    private static Block blockAt(World world, List<?> position) {
        return world.getBlockAt((Integer) position.get(0), (Integer) position.get(1), (Integer) position.get(2));
    }

    /** For when the trial is over. Nothing but air was there before. */
    static void removeChests(ConfigurationSection section, World world) {
        for (List<?> chest : chestsIn(section)) {
            Block block = blockAt(world, chest);
            if (block.getType() == Material.CHEST) block.setType(Material.AIR, false);
        }
    }

    @Override
    public void save(ConfigurationSection section) {
        section.set("camp", List.of(camp.getX(), camp.getY(), camp.getZ()));
        section.set("chests", chests.stream().map(chest -> List.of(chest.getX(), chest.getY(), chest.getZ())).toList());
    }

    @Override
    public Block center() {
        return camp;
    }

    private Block altar() {
        return camp.getRelative(0, 1, 0);
    }

    @Override
    public boolean contains(Location location) {
        Block block = location.getBlock();
        return block.getWorld().equals(camp.getWorld()) && Math.abs(block.getX() - camp.getX()) <= 1 && Math.abs(block.getZ() - camp.getZ()) <= 1
            && block.getY() >= camp.getY() && block.getY() <= camp.getY() + 2 || chests.contains(block);
    }

    @Override
    public boolean isInRoom(Location location) {
        return location.getWorld().equals(camp.getWorld()) && location.distance(altar().getLocation().add(0.5, 0, 0.5)) <= REACH;
    }

    @Override
    public boolean isOwnBlock(Block block) {
        return true;
    }

    @Override
    public boolean allowsBuilding() {
        return false;
    }

    @Override
    public Location exit() {
        Location exit = camp.getLocation().add(0.5, 1, 1.5);
        return exit.setDirection(altar().getLocation().add(0.5, 0, 0.5).subtract(exit).toVector());
    }

    @Override
    public List<Location> spawnSpots() {
        return List.of(exit());
    }

    @Override
    public Block entrance() {
        return camp;
    }

    @Override
    public boolean isAltar(Block block) {
        return block.equals(altar());
    }

    @Override
    public void forEachBlock(Consumer<Block> action) {} // Nobody can leave anything there

    @Override
    public List<Piece> land() {
        return List.of(new Piece(camp.getLocation().add(-1, 0, -1), new BlockVector(3, 3, 3)));
    }

    @Override
    public void build(boolean first) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                camp.getRelative(x, 0, z).setType(x == 0 && z == 0 ? Material.OCHRE_FROGLIGHT : Material.STRIPPED_OAK_WOOD, false);
                for (int y = 1; y <= 2; y++) camp.getRelative(x, y, z).setType(x == 0 && z == 0 && y == 1 ? Material.LODESTONE : Material.AIR, false);
            }
        }
        for (Block chest : chests) {
            if (chest.getType() == Material.CHEST) chest.setType(Material.AIR, false); // From a hunt that the server stopped
        }
        chests.clear();
    }
}
