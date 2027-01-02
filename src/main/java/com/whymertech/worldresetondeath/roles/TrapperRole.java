package com.whymertech.worldresetondeath.roles;

import org.bukkit.plugin.Plugin;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import com.whymertech.worldresetondeath.CurseEffects;
import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Egg;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SpawnEggMeta;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.challenges.Arenas;

/** Catches mobs and lets them out again somewhere else. */
public class TrapperRole extends GenericRole implements Listener {

    /** Marks mobs that were let out of an egg. They already got stronger from deaths when they first spawned. */
    public static final NamespacedKey TRAPPED = new NamespacedKey("worldresetondeath", "trapped");

    private static final String TRAP = "trap";
    private static final int TRAPS = 10;
    private static final int CRAFTED_TRAPS = 2;
    /** Marks the zombie that holds on to a dead player, who can't be revived without it. */
    private static final NamespacedKey PLAYER_ZOMBIE = new NamespacedKey("worldresetondeath", "player_uuid");

    public TrapperRole(GameManager gameManager) {
        super(gameManager);
    }

    public TrapperRole(Player player) {
        super(player);
    }

    @Override
    public String name() {
        return "Trapper";
    }

    @Override
    public void preparePlayer() {
        giveBaseSword();
        giveBaseAxe();
        giveBasePickaxe();
        giveBaseShovel();

        player.getInventory().addItem(createTraps(TRAPS));
    }

    public static boolean isPlayerZombie(Entity entity) {
        return entity.getPersistentDataContainer().has(PLAYER_ZOMBIE);
    }

    public static void addRecipe(Plugin plugin) {
        ItemStack traps = createTraps(CRAFTED_TRAPS);
        ShapelessRecipe recipe = new ShapelessRecipe(new NamespacedKey(plugin, TRAP), traps);
        recipe.addIngredient(new RecipeChoice.MaterialChoice(Material.EGG, Material.BLUE_EGG, Material.BROWN_EGG));
        recipe.addIngredient(Material.IRON_INGOT);
        recipe.addIngredient(Material.STRING);
        Bukkit.addRecipe(recipe);
    }

    private static ItemStack createTraps(int amount) {
        ItemStack traps = createRoleItem(Material.EGG, TRAP, "Trap");
        traps.setAmount(amount);
        return traps;
    }

    @EventHandler
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        if (!isRoleItem(event.getInventory().getResult(), TRAP)) return;
        boolean isTrapper = event.getView().getPlayer() instanceof Player player && gameManager.getRole(player) instanceof TrapperRole;
        if (!isTrapper) event.getInventory().setResult(null);
    }

    @Override
    public double meleeDamage() {
        return 0.75;
    }

    @EventHandler(ignoreCancelled = true)
    public void onTrapHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Egg trap) || !isRoleItem(trap.getItem(), TRAP)) return;

        // It shouldn't hatch into a chicken
        event.setCancelled(true);
        ItemStack item = trap.getItem().asOne();
        Location location = trap.getLocation();
        trap.remove();

        ItemStack caught = trap.getShooter() instanceof Player player && gameManager.getRole(player) instanceof TrapperRole
            ? catchMob(player, event.getHitEntity()) : null;
        location.getWorld().dropItem(location, caught != null ? caught : item); // Traps that miss can be used again
    }

    /** Returns an egg with the mob in it, or null if it can't be caught. */
    private static ItemStack catchMob(Player player, Entity target) {
        if (!(target instanceof Mob mob) || mob.isDead()) return null;

        Material egg = Bukkit.getItemFactory().getSpawnEgg(mob.getType());
        if (egg == null || mob instanceof Boss || Arenas.isArenaMob(mob) || isPlayerZombie(mob) || CurseEffects.isHunter(mob)) {
            player.sendActionBar(Component.text("You can't trap that", NamedTextColor.RED));
            return null;
        }

        mob.getPersistentDataContainer().set(TRAPPED, PersistentDataType.BOOLEAN, true);
        mob.leaveVehicle();
        mob.eject();
        ItemStack item = new ItemStack(egg);
        SpawnEggMeta meta = (SpawnEggMeta) item.getItemMeta();
        meta.setSpawnedEntity(mob.createSnapshot()); // Keeps its health, color, name and so on
        meta.displayName(Component.text("Trapped ").append(mob.name()));
        item.setItemMeta(meta);

        mob.getWorld().spawnParticle(Particle.POOF, mob.getLocation().add(0, mob.getHeight() / 2, 0), 15, 0.3, 0.3, 0.3, 0.02);
        mob.getWorld().playSound(mob.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 0.6f);
        mob.remove();
        SkillEvent.call(player, SkillEvent.Skill.CATCH);
        return item;
    }

    @Override
    public Material favoriteFood() {
        return Material.COOKIE;
    }

    @Override
    public List<String> summary() {
        return List.of("+ Catches mobs in eggs", "+ They fight for you at first", "+ Can craft more traps", "- Weak in melee");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Starts with 10 traps. Throw one at any mob except a boss to catch it in an egg",
            "Use the egg to let the mob out again, wherever you want",
            "Mobs you let out fight for you for 60 seconds, one at a time. After that they're as dangerous as before",
            "Craft 2 more traps from an egg, an iron ingot and string",
            "Traps that miss can be picked up again");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Hits 25% weaker in melee");
    }
}
