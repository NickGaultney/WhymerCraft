package com.whymertech.worldresetondeath.roles;

import java.util.List;
import java.util.Set;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BrewingStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import com.whymertech.worldresetondeath.GameManager;

/** Brews potions anywhere, without blaze powder or nether wart. */
public class MadScientistRole extends GenericRole implements Listener {

    private static final String PORTABLE_STAND = "portable_brewing_stand";
    private static final NamespacedKey STAND_OWNER = new NamespacedKey("worldresetondeath", "stand_owner");
    private static final int FULL_FUEL = 20;

    private static final String NO_SPRINT = "no_sprint";
    /** More than makes up for the 30% that sprinting adds, because jumping while sprinting is faster too. */
    private static final double SPRINT_PENALTY = -0.35;

    /** Ingredients that normally need an awkward potion. Others, like fermented spider eye, still get water. */
    private static final Set<Material> NEEDS_AWKWARD = Set.of(Material.SUGAR, Material.RABBIT_FOOT, Material.GLISTERING_MELON_SLICE,
        Material.SPIDER_EYE, Material.PUFFERFISH, Material.MAGMA_CREAM, Material.GOLDEN_CARROT, Material.BLAZE_POWDER,
        Material.GHAST_TEAR, Material.TURTLE_HELMET, Material.PHANTOM_MEMBRANE, Material.BREEZE_ROD, Material.SLIME_BLOCK,
        Material.STONE, Material.COBWEB);

    public MadScientistRole(GameManager gameManager) {
        super(gameManager);
    }

    public MadScientistRole(Player player) {
        super(player);
    }

    @Override
    public String name() {
        return "Mad Scientist";
    }

    @Override
    public void preparePlayer() {
        giveBaseSword();
        giveBaseAxe();
        giveBasePickaxe();
        giveBaseShovel();
        player.getInventory().addItem(
            createRoleItem(Material.BREWING_STAND, PORTABLE_STAND, "Portable Brewing Stand"),
            new ItemStack(Material.GLASS_BOTTLE, 9),
            new ItemStack(Material.SUGAR, 8),
            new ItemStack(Material.GLISTERING_MELON_SLICE, 4),
            new ItemStack(Material.GHAST_TEAR, 2),
            new ItemStack(Material.BLAZE_POWDER, 4),
            new ItemStack(Material.MAGMA_CREAM, 4),
            new ItemStack(Material.GOLDEN_CARROT, 4),
            new ItemStack(Material.SPIDER_EYE, 4),
            new ItemStack(Material.FERMENTED_SPIDER_EYE, 2),
            new ItemStack(Material.REDSTONE, 8),
            new ItemStack(Material.GLOWSTONE_DUST, 8),
            new ItemStack(Material.GUNPOWDER, 8));
    }

    // ---------------------------------------------------------------- The private brewing stand

    @EventHandler
    public void onUseStand(PlayerInteractEvent event) {
        if (!event.getAction().isRightClick() || !isRoleItem(event.getItem(), PORTABLE_STAND)) return;

        event.setCancelled(true); // Don't place it
        Player player = event.getPlayer();
        if (!(gameManager.getRole(player) instanceof MadScientistRole) || !gameManager.canUseAbilities(player)) return;

        BrewingStand stand = findStand(player);
        stand.setFuelLevel(FULL_FUEL);
        player.openInventory(stand.getInventory());
    }

    /**
     * Every scientist has a real brewing stand hidden at the bottom of the spawn chunk, so that the game does
     * the brewing. It disappears with the world when the run ends. In practice it's under their room.
     */
    private BrewingStand findStand(Player player) {
        boolean training = gameManager.isTraining(player);
        World world = training ? player.getWorld() : Bukkit.getWorld(GameManager.WORLD_NAME);
        Chunk chunk = training ? gameManager.getTraining().hiddenChunk(player) : world.getSpawnLocation().getChunk();
        world.addPluginChunkTicket(chunk.getX(), chunk.getZ(), plugin()); // Keeps brewing when nobody is near

        String owner = player.getUniqueId().toString();
        Block free = null;
        for (int i = 0; i < 256; i++) {
            Block block = chunk.getBlock(i % 16, world.getMinHeight(), i / 16);
            if (block.getState(false) instanceof BrewingStand stand) {
                if (owner.equals(stand.getPersistentDataContainer().get(STAND_OWNER, PersistentDataType.STRING))) return stand;
            } else if (free == null) {
                free = block;
            }
        }

        free.setType(Material.BREWING_STAND);
        BrewingStand stand = (BrewingStand) free.getState(false);
        stand.getPersistentDataContainer().set(STAND_OWNER, PersistentDataType.STRING, owner);
        return stand;
    }

    /** Returns null if this isn't one of the hidden stands. */
    private static BrewingStand privateStand(Location location) {
        if (location == null || location.getBlock().getType() != Material.BREWING_STAND) return null;
        BrewingStand stand = (BrewingStand) location.getBlock().getState(false);
        return stand.getPersistentDataContainer().has(STAND_OWNER) ? stand : null;
    }

    /** Never runs out of fuel. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBrew(BrewEvent event) {
        BrewingStand stand = privateStand(event.getBlock().getLocation());
        if (stand != null) stand.setFuelLevel(FULL_FUEL);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        skipNetherWart(event.getView().getTopInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        skipNetherWart(event.getView().getTopInventory());
    }

    /** Turns water into awkward potions as soon as there's an ingredient that needs them. */
    private static void skipNetherWart(Inventory inventory) {
        if (!(inventory instanceof BrewerInventory brewer) || privateStand(brewer.getLocation()) == null) return;

        // The items only move after the event
        Bukkit.getScheduler().runTask(plugin(), () -> {
            ItemStack ingredient = brewer.getIngredient();
            if (ingredient == null || !NEEDS_AWKWARD.contains(ingredient.getType())) return;

            for (int slot = 0; slot < 3; slot++) {
                ItemStack bottle = brewer.getItem(slot);
                if (bottle == null || !(bottle.getItemMeta() instanceof PotionMeta potion) || potion.getBasePotionType() != PotionType.WATER) continue;
                potion.setBasePotionType(PotionType.AWKWARD);
                bottle.setItemMeta(potion);
                brewer.setItem(slot, bottle);
            }
        });
    }

    private static Plugin plugin() {
        return Bukkit.getPluginManager().getPlugin("worldresetondeath");
    }

    // ---------------------------------------------------------------- Sprinting

    @EventHandler
    public void onSprint(PlayerToggleSprintEvent event) {
        if (gameManager.getRole(event.getPlayer()) instanceof MadScientistRole) {
            updateSprintPenalty(event.getPlayer(), event.isSprinting());
        }
    }

    /** The potion can also start or stop working in the middle of a sprint. */
    @Override
    public void everySecond() {
        updateSprintPenalty(player, player.isSprinting());
    }

    /** The server can't reliably stop a player from sprinting, but it can make sure that it's no use. */
    private static void updateSprintPenalty(Player player, boolean sprinting) {
        boolean slowed = sprinting && !player.hasPotionEffect(PotionEffectType.SPEED);
        setSpeedBonus(player, NO_SPRINT, slowed ? SPRINT_PENALTY : 0);
        if (slowed) {
            player.sendActionBar(Component.text("You can't sprint without a potion of Swiftness", NamedTextColor.RED));
        }
    }

    @Override
    public Material favoriteFood() {
        return Material.GLOW_BERRIES;
    }

    @Override
    public List<String> summary() {
        return List.of("+ Brews anywhere", "+ Needs no nether wart", "- No sprint without a potion");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Right-click your portable brewing stand to brew anywhere, with no blaze powder",
            "No nether wart needed: just add the ingredient to water bottles",
            "Starts with 9 bottles and plenty of ingredients");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Can't sprint without a potion of Swiftness");
    }
}
