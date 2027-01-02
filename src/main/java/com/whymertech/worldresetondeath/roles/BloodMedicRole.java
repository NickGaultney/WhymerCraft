package com.whymertech.worldresetondeath.roles;

import org.bukkit.entity.Enemy;
import org.bukkit.event.entity.EntityDeathEvent;
import java.util.Comparator;
import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;

import com.whymertech.worldresetondeath.GameManager;

/** Gives their own health to other players, wherever they are. */
public class BloodMedicRole extends GenericRole implements Listener {

    private static final String HEALING_ROD = "healing_rod";
    private static final String HEALING_ARMOR = "healing_armor";
    private static final double HEALS = 6;
    private static final double KILL_HEALS = 2;
    private static final double COSTS = 4;
    private static final int COOLDOWN = 20;

    public BloodMedicRole(GameManager gameManager) {
        super(gameManager);
    }

    public BloodMedicRole(Player player) {
        super(player);
    }

    @Override
    public String name() {
        return "Blood Medic";
    }

    @Override
    public void preparePlayer() {
        giveBaseSword();
        giveBaseAxe();
        giveBasePickaxe();
        giveBaseShovel();
        player.getInventory().addItem(createRoleItem(Material.BLAZE_ROD, HEALING_ROD, "Healing Rod"));

        player.getInventory().setHelmet(createArmor(Material.LEATHER_HELMET, "Healing Helmet"));
        player.getInventory().setChestplate(createArmor(Material.LEATHER_CHESTPLATE, "Healing Chestplate"));
        player.getInventory().setLeggings(createArmor(Material.LEATHER_LEGGINGS, "Healing Leggings"));
        player.getInventory().setBoots(createArmor(Material.LEATHER_BOOTS, "Healing Boots"));
    }

    private ItemStack createArmor(Material material, String name) {
        ItemStack armor = createRoleItem(material, HEALING_ARMOR, name);
        LeatherArmorMeta meta = (LeatherArmorMeta) armor.getItemMeta();
        meta.setColor(Color.fromRGB(0xB02E26));
        armor.setItemMeta(meta);
        enchantItem(Enchantment.PROTECTION, 2, armor);
        enchantItem(Enchantment.UNBREAKING, 255, armor);
        enchantItem(Enchantment.MENDING, 1, armor);
        return armor;
    }

    @EventHandler
    public void onUseRod(PlayerInteractEvent event) {
        Player medic = event.getPlayer();
        if (!event.getAction().isRightClick() || !isRoleItem(event.getItem(), HEALING_ROD)) return;
        if (!(gameManager.getRole(medic) instanceof BloodMedicRole) || !gameManager.canUseAbilities(medic)) return;
        if (medic.hasCooldown(Material.BLAZE_ROD)) return;

        if (!wearsHealingArmor(medic)) {
            tell(medic, "You need to wear all of your healing armor", NamedTextColor.RED);
            SkillEvent.call(medic, SkillEvent.Skill.HEAL_WITHOUT_ARMOR);
            return;
        }

        LivingEntity patient = gameManager.getPatients(medic).stream()
            .filter(teammate -> missingHealth(teammate) > 0)
            .max(Comparator.comparingDouble(GenericRole::missingHealth)).orElse(null);
        if (patient == null) {
            tell(medic, "Nobody needs healing", NamedTextColor.YELLOW);
            return;
        }
        if (medic.getHealth() <= COSTS) {
            tell(medic, "You don't have enough health to give", NamedTextColor.RED);
            return;
        }

        medic.setCooldown(Material.BLAZE_ROD, COOLDOWN);
        medic.setHealth(medic.getHealth() - COSTS);
        medic.playSound(medic.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.6f, 1.0f);
        heal(patient, HEALS);
        patient.getWorld().spawnParticle(Particle.HEART, patient.getEyeLocation(), 6, 0.5, 0.3, 0.5);
        tell(medic, "You healed " + nameOf(patient), NamedTextColor.GREEN);
        if (patient instanceof Player player) {
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.0f);
            tell(player, medic.getName() + " healed you", NamedTextColor.GREEN);
        }
        SkillEvent.call(medic, SkillEvent.Skill.HEAL_TEAMMATE);
    }

    @EventHandler(ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null || !(event.getEntity() instanceof Enemy) || !(gameManager.getRole(killer) instanceof BloodMedicRole) || killer.isDead()) return;
        heal(killer, KILL_HEALS);
    }

    private static boolean wearsHealingArmor(Player player) {
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (!isRoleItem(armor, HEALING_ARMOR)) return false;
        }
        return true;
    }

    private static void tell(Player player, String message, NamedTextColor color) {
        player.sendActionBar(Component.text(message, color));
    }

    @Override
    public Material favoriteFood() {
        return Material.SWEET_BERRIES;
    }

    @Override
    public List<String> summary() {
        return List.of("+ Heals anyone, anywhere", "+ Kills give you 1 heart", "+ Enchanted armor", "- Each heal costs 2 hearts");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Right-click your healing rod to give 3 hearts to whoever is hurt the most, no matter how far away",
            "Killing a monster gives you 1 heart",
            "Starts with a full set of enchanted healing armor");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Healing someone costs you 2 hearts",
            "Only works while you wear all of your healing armor");
    }
}
