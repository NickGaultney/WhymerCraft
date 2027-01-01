package com.whymertech.worldresetondeath.roles;

import java.util.List;

import org.bukkit.Material;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;

import com.whymertech.worldresetondeath.GameManager;

/** Builds with a wand, see {@link com.whymertech.worldresetondeath.building.BuildingWand}. */
public class BuilderRole extends GenericRole implements Listener {

    private static final String WAND = "building_wand";
    private static final double HEALTH = 16;
    private static final double MELEE_DAMAGE = 0.75;

    public BuilderRole(GameManager gameManager) {
        super(gameManager);
    }

    public BuilderRole(Player player) {
        super(player);
    }

    public static ItemStack createWand() {
        return createRoleItem(Material.BREEZE_ROD, WAND, "Building Wand");
    }

    public static boolean isWand(ItemStack item) {
        return isRoleItem(item, WAND);
    }

    public static ItemStack createShulkerBox(ItemStack... contents) {
        ItemStack item = new ItemStack(Material.SHULKER_BOX);
        if (contents.length == 0) return item;
        item.editMeta(BlockStateMeta.class, meta -> {
            ShulkerBox box = (ShulkerBox) meta.getBlockState();
            box.getInventory().addItem(contents);
            meta.setBlockState(box);
        });
        return item;
    }

    @Override
    public String name() {
        return "Builder";
    }

    @Override
    public void preparePlayer() {
        player.getInventory().addItem(createWand());
        giveBaseSword();
        giveBaseAxe();
        giveBasePickaxe();
        giveBaseShovel();
        player.getInventory().addItem(createShulkerBox(
            new ItemStack(Material.STONE_BRICKS, 8 * 64), new ItemStack(Material.OAK_PLANKS, 4 * 64), new ItemStack(Material.GLASS, 64)), createShulkerBox());
        setMaxHealth(HEALTH);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMelee(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || !(gameManager.getRole(player) instanceof BuilderRole)) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK || event.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) {
            event.setDamage(event.getDamage() * MELEE_DAMAGE);
        }
    }

    @Override
    public Material favoriteFood() {
        return Material.BREAD;
    }

    @Override
    public List<String> summary() {
        return List.of("+ A wand that builds for you", "+ Blueprints to build again", "+ Safer near your builds", "- 8 hearts, weak in melee");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "A wand that builds walls, rooms and more out of your own blocks",
            "  Left-click and right-click two blocks, then right-click the air to build between them",
            "  Press your swap hands key (F) to change the shape",
            "  Sneak and right-click a block to build with that. Sneak and left-click to undo",
            "The wand also takes blocks from shulker boxes you carry, or any within 16 blocks",
            "Save your builds as blueprints and build them again, even in another run. Sneak and right-click the air to see them",
            "You and your team take 20% less damage near what you've built");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "8 hearts",
            "Hits 25% weaker in melee");
    }
}
