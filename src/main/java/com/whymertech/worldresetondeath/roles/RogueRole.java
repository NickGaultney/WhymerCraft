package com.whymertech.worldresetondeath.roles;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Boss;
import org.bukkit.Particle;
import java.util.HashMap;
import java.util.Map;
import com.whymertech.worldresetondeath.CurseEffects;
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
    public int speedLevel = 1;

    private static final double DETECTION_RADIUS = 3;
    private static final int CHECK_TICKS = 4;
    private static final int FORGET_RADIUS = 64;
    private static final PotionEffect HIDDEN_ICON = new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false, true);

    private static final double BACKSTAB = 2.5;
    /** How long a Rogue who gets noticed while hidden can still backstab. Mobs notice them about as far away as they can reach. */
    private static final int GRACE_TICKS = 30;
    /** How long a mob that was hit can't be backstabbed again. */
    private static final int WARY_TICKS = 200;

    /** A mob and the Rogue it knows about. */
    private record Pair(UUID mob, UUID rogue) {}

    /** When mobs noticed a Rogue who was hidden at that moment. */
    private final Map<Pair, Integer> noticedHidden = new HashMap<>();
    private final Map<Pair, Integer> lastHits = new HashMap<>();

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
                    15.0, // Additional attack damage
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

    /** Part of the hit's own damage, so that a half-charged swing also makes a weak backstab. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBackstab(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || !(event.getEntity() instanceof Mob mob)) return;
        if (!(event.getDamager() instanceof Player player) || !(gameManager.getRole(player) instanceof RogueRole)) return;

        Pair pair = new Pair(mob.getUniqueId(), player.getUniqueId());
        boolean unaware = canBackstab(mob, player, pair);
        lastHits.put(pair, Bukkit.getCurrentTick());
        if (!unaware) return;

        event.setDamage(event.getDamage() * BACKSTAB);
        player.sendActionBar(Component.text("Backstab!", NamedTextColor.GOLD));
        mob.getWorld().playSound(mob.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 0.6f);
        mob.getWorld().spawnParticle(Particle.CRIT, mob.getLocation().add(0, mob.getHeight() / 2, 0), 25, 0.3, 0.4, 0.3, 0.3);
    }

    private boolean canBackstab(Mob mob, Player rogue, Pair pair) {
        if (alwaysAware(mob)) return false;
        int now = Bukkit.getCurrentTick();
        if (now - lastHits.getOrDefault(pair, now - WARY_TICKS) < WARY_TICKS) return false;
        if (!rogue.equals(mob.getTarget())) return true;
        return now - noticedHidden.getOrDefault(pair, now - GRACE_TICKS - 1) <= GRACE_TICKS;
    }

    private static boolean alwaysAware(Mob mob) {
        return mob instanceof Boss || mob instanceof Warden || Arenas.isArenaMob(mob) || CurseEffects.isHunter(mob);
    }

    /** Remembers whether the Rogue was hidden when a mob noticed them. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNoticed(EntityTargetLivingEntityEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(event.getTarget() instanceof Player player) || player.equals(mob.getTarget())) return;
        Pair pair = new Pair(mob.getUniqueId(), player.getUniqueId());
        if (isSneaky(player)) noticedHidden.put(pair, Bukkit.getCurrentTick());
        else noticedHidden.remove(pair);
    }

    /** Starts hiding Rogues whenever they crouch. */
    public void startStealth(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            int now = Bukkit.getCurrentTick();
            noticedHidden.values().removeIf(tick -> now - tick > GRACE_TICKS);
            lastHits.values().removeIf(tick -> now - tick >= WARY_TICKS);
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
        return List.of("+ Vanishes when crouching", "+ Backstabs for 2.5x damage", "+ Fast, with a double jump", "- 7 hearts");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "A dagger that hits hard, but swings slowly",
            "Backstab: 2.5x damage to mobs that aren't after you, or that noticed you less than 1.5 seconds ago while you were hidden",
            "  Works on the same mob once every 10 seconds, and never on bosses",
            "Crouch to vanish, along with your armor and whatever you're holding",
            "  Only mobs and players within 3 blocks can see you then, and mobs further away forget about you",
            "Fast, and can double jump",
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
