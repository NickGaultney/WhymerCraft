package com.whymertech.worldresetondeath.roles;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.event.world.GenericGameEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.EventPriority;
import org.bukkit.Sound;
import org.bukkit.GameEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.MobTargets;
import com.whymertech.worldresetondeath.challenges.Arenas;

public class RogueRole extends GenericRole implements Listener {
    public double health = 14.0;
    public int speedLevel = 2;

    private static final double DETECTION_RADIUS = 3;
    private static final int CHECK_TICKS = 4;
    private static final int FORGET_RADIUS = 64;
    private static final PotionEffect HIDDEN_ICON = new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false, true);

    /** Rogues who were crouching at the last check. */
    private final Set<UUID> hidden = new HashSet<>();

    public RogueRole(GameManager gameManager) {
        super(gameManager);
    }

    public RogueRole(Player player) {
        super(player);
    }
    
    @Override
    public Location getRoleSpawnLocation() {
        World world = Bukkit.getWorld(GameManager.WORLD_NAME);

        if (world != null) {
            return world.getSpawnLocation();
        }
        
        return null;
    }

    @Override
    public void preparePlayer() {
        giveItems();
        super.setMaxHealth(health);
        addEffects();
    }

    @Override
    public void resetPlayer() {
        super.resetPlayer();
    }

    @Override
    public String name() {
        return "Rogue";
    }

    public void giveItems() {
        ItemStack rogueSword = new ItemStack(Material.WOODEN_SWORD);
        ItemStack helmet = new ItemStack(Material.LEATHER_HELMET);
        ItemStack chestPlate = new ItemStack(Material.LEATHER_CHESTPLATE);
        ItemStack leggings = new ItemStack(Material.LEATHER_LEGGINGS);
        ItemStack boots = new ItemStack(Material.LEATHER_BOOTS);

        super.enchantItem(Enchantment.LOOTING, 5, rogueSword);
        super.enchantItem(Enchantment.MENDING, 1, rogueSword);
        super.enchantItem(Enchantment.UNBREAKING, 255, rogueSword);

        ItemMeta rogueSwordMeta = rogueSword.getItemMeta();
        if (rogueSwordMeta != null) {
            // Use PersistentDataContainer to store custom attributes
            NamespacedKey attackDamageKey = new NamespacedKey("worldresetondeath", "custom_attack_damage");
            NamespacedKey attackSpeedKey = new NamespacedKey("worldresetondeath", "custom_attack_speed");
            // Add custom attributes
            AttributeModifier damageModifier = new AttributeModifier(
                    attackDamageKey, 
                    40.0, // Additional attack damage
                    AttributeModifier.Operation.ADD_NUMBER,
                    EquipmentSlotGroup.HAND
            );
            rogueSwordMeta.addAttributeModifier(Attribute.ATTACK_DAMAGE, damageModifier);

            AttributeModifier attackSpeedAttributeModifier = new AttributeModifier(
                    attackSpeedKey,
                    -3.4,
                    AttributeModifier.Operation.ADD_NUMBER,
                    EquipmentSlotGroup.HAND
            );
            rogueSwordMeta.addAttributeModifier(Attribute.ATTACK_SPEED, attackSpeedAttributeModifier);

            rogueSword.setItemMeta(rogueSwordMeta);
        }

        super.enchantItem(Enchantment.SWIFT_SNEAK, 5, leggings);
        super.enchantItem(Enchantment.UNBREAKING, 255, leggings);
        super.enchantItem(Enchantment.MENDING, 1, leggings);

        super.enchantItem(Enchantment.FEATHER_FALLING, 8, boots);
        super.enchantItem(Enchantment.UNBREAKING, 255, boots);
        super.enchantItem(Enchantment.MENDING, 1, boots);
        

        giveBaseAxe();
        giveBasePickaxe();
        giveBaseShovel();
        super.player.getInventory().addItem(rogueSword, helmet, chestPlate, leggings, boots);
    }

    @Override
    public boolean canDoubleJump() {
        return true;
    }

    public void addEffects() {
        super.addSpeedEffect(speedLevel);
        player.setSilent(true); // Nobody hears their footsteps
    }

    @Override
    public Material favoriteFood() {
        return Material.SUGAR;
    }

    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player) {
            Player player = (Player) event.getDamager();

            // Check if the player has the "rogue" role
            Role playerRole = gameManager.getRole(player);
            if (playerRole != null && playerRole instanceof RogueRole && !Arenas.isArenaMob(event.getEntity())) { // Those don't get stronger either
                event.setDamage(event.getDamage() * gameManager.activeMobMultiplier());
            }
        }
    }

    /** Starts hiding Rogues whenever they crouch. */
    public void startStealth(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (isSneaky(player)) hide(plugin, player);
                else if (hidden.contains(player.getUniqueId())) reveal(plugin, player);
            }
        }, CHECK_TICKS, CHECK_TICKS);
    }

    private boolean isSneaky(Player player) {
        return player.isSneaking() && gameManager.isPlaying(player) && gameManager.getRole(player) instanceof RogueRole;
    }

    /**
     * Keeps the Rogue from everyone who isn't close. An invisibility effect would still show armor, and nobody
     * could see through it, so instead the players who are too far away aren't told that the Rogue is there.
     */
    private void hide(Plugin plugin, Player rogue) {
        if (hidden.add(rogue.getUniqueId()) && !rogue.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
            rogue.sendPotionEffectChange(rogue, HIDDEN_ICON); // Only an icon, so that they know it's working
        }

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.equals(rogue)) continue;
            boolean sees = viewer.getGameMode() == GameMode.SPECTATOR || canDetect(viewer, rogue);
            if (sees == viewer.canSee(rogue)) continue;
            if (sees) viewer.showEntity(plugin, rogue);
            else viewer.hideEntity(plugin, rogue);
        }

        for (Entity entity : rogue.getNearbyEntities(FORGET_RADIUS, FORGET_RADIUS, FORGET_RADIUS)) {
            if (entity instanceof Mob mob && rogue.equals(mob.getTarget()) && !canDetect(mob, rogue)) MobTargets.forget(mob);
        }
    }

    private void reveal(Plugin plugin, Player rogue) {
        hidden.remove(rogue.getUniqueId());
        if (!rogue.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
            rogue.sendPotionEffectChangeRemove(rogue, PotionEffectType.INVISIBILITY);
        }
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (!viewer.equals(rogue)) viewer.showEntity(plugin, rogue);
        }
    }

    /** Measured from the edge of whoever is looking, because some mobs are wider than this. Arena mobs always know where you are. */
    private static boolean canDetect(Entity watcher, Player rogue) {
        if (Arenas.isArenaMob(watcher)) return true;
        return watcher.getWorld().equals(rogue.getWorld())
            && watcher.getLocation().distance(rogue.getLocation()) <= DETECTION_RADIUS + watcher.getWidth() / 2;
    }

    /** Animals still follow food that they're shown. */
    @EventHandler(ignoreCancelled = true)
    public void onEntityTarget(EntityTargetLivingEntityEvent event) {
        if (event.getTarget() instanceof Player player && event.getReason() != EntityTargetEvent.TargetReason.TEMPT
            && isSneaky(player) && !canDetect(event.getEntity(), player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        if (hidden.contains(event.getPlayer().getUniqueId())) {
            reveal(Bukkit.getPluginManager().getPlugin("worldresetondeath"), event.getPlayer());
        }
    }

    /** Keeps sculk sensors and wardens from noticing their footsteps. */
    @EventHandler
    public void onStep(GenericGameEvent event) {
        if (event.getEvent() != GameEvent.STEP && event.getEvent() != GameEvent.HIT_GROUND) return;
        if (event.getEntity() instanceof Player player && gameManager.getRole(player) instanceof RogueRole) {
            event.setCancelled(true);
        }
    }

    /** Being silent would also hide the sound of getting hurt, so play that one separately. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (event.getFinalDamage() > 0 && event.getEntity() instanceof Player player && gameManager.getRole(player) instanceof RogueRole) {
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_HURT, 1.0f, 1.0f);
        }
    }

    @Override
    public List<String> summary() {
        return List.of("+ Vanishes when crouching", "+ Very strong dagger", "+ Fast, with a double jump", "- 7 hearts");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "A dagger that hits extremely hard, but swings slowly",
            "Crouch to vanish, along with your armor and whatever you're holding",
            "  Only mobs and players within 3 blocks can see you then, and mobs further away forget about you",
            "Very fast, and can double jump",
            "Silent footsteps, which sculk sensors and wardens can't hear",
            "Much less fall damage while wearing your boots",
            "Your hits get stronger along with the mobs");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "7 hearts");
    }
}
