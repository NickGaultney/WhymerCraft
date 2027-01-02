package com.whymertech.worldresetondeath.roles;

import org.bukkit.GameMode;
import java.util.List;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier.Operation;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.TileState;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.whymertech.worldresetondeath.GameManager;

/** Goes straight through anything: lava, water and walls. */
public class TrailBlazerRole extends GenericRole implements Listener {

    private static final String TRAIL_TOOL = "trail_blazing_tool";
    /** Enough for deepslate ores, but obsidian and ancient debris still have to be mined one by one. */
    private static final float MAX_HARDNESS = 5;

    /** For each 3x3 dig. 4 exhaustion cost half a drumstick, so 20 digs cost a whole one. */
    private static final float EXHAUSTION = 0.4f;

    /** Set while the blocks around the first one are being broken, because each of those is an event too. */
    private boolean blazing = false;

    public TrailBlazerRole(GameManager gameManager) {
        super(gameManager);
    }

    public TrailBlazerRole(Player player) {
        super(player);
    }

    @Override
    public String name() {
        return "Trail Blazer";
    }

    @Override
    public void preparePlayer() {
        HalfInventory.lock(player);
        giveBaseSword();
        player.getInventory().addItem(
            createTool(Material.DIAMOND_AXE, "Trail Blazing Axe"),
            createTool(Material.DIAMOND_PICKAXE, "Trail Blazing Pickaxe"),
            createTool(Material.DIAMOND_SHOVEL, "Trail Blazing Shovel"));
        everySecond();
    }

    private ItemStack createTool(Material material, String name) {
        ItemStack tool = createRoleItem(material, TRAIL_TOOL, name);
        enchantItem(Enchantment.EFFICIENCY, 5, tool);
        enchantItem(Enchantment.UNBREAKING, 255, tool);
        enchantItem(Enchantment.MENDING, 1, tool);
        return tool;
    }

    @Override
    public void everySecond() {
        addPermanentEffect(PotionEffectType.FIRE_RESISTANCE);
        addPermanentEffect(PotionEffectType.WATER_BREATHING);
        setRoleBonus(player, Attribute.FALL_DAMAGE_MULTIPLIER, -0.9, Operation.MULTIPLY_SCALAR_1);
    }

    /** Milk takes these away, so they're put back every second. */
    private void addPermanentEffect(PotionEffectType type) {
        PotionEffect current = player.getPotionEffect(type);
        if (current == null || !current.isInfinite()) {
            player.addPotionEffect(new PotionEffect(type, PotionEffect.INFINITE_DURATION, 0, false, false));
        }
    }

    /** Also breaks the 8 blocks around the one that was mined, unless the player is sneaking. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMine(BlockBreakEvent event) {
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        if (blazing || player.isSneaking() || !isRoleItem(tool, TRAIL_TOOL) || !(gameManager.getRole(player) instanceof TrailBlazerRole)) return;
        if (!canBlaze(event.getBlock(), tool)) return;

        BlockFace face = player.getTargetBlockFace(6);
        if (face == null) face = player.getFacing();

        boolean dugMore = false;
        blazing = true;
        try {
            for (int a = -1; a <= 1; a++) {
                for (int b = -1; b <= 1; b++) {
                    Block block = face.getModY() != 0 ? event.getBlock().getRelative(a, 0, b)
                        : face.getModX() != 0 ? event.getBlock().getRelative(0, a, b)
                        : event.getBlock().getRelative(a, b, 0);
                    if (!block.equals(event.getBlock()) && canBlaze(block, tool)) dugMore |= player.breakBlock(block);
                }
            }
        } finally {
            blazing = false;
        }
        if (dugMore) SkillEvent.call(player, SkillEvent.Skill.DIG_BIG);
        if (dugMore && player.getGameMode() == GameMode.SURVIVAL) player.setExhaustion(player.getExhaustion() + EXHAUSTION);
    }

    private static boolean canBlaze(Block block, ItemStack tool) {
        Material type = block.getType();
        boolean rightTool = switch (tool.getType()) {
            case DIAMOND_PICKAXE, NETHERITE_PICKAXE -> Tag.MINEABLE_PICKAXE.isTagged(type);
            case DIAMOND_SHOVEL, NETHERITE_SHOVEL -> Tag.MINEABLE_SHOVEL.isTagged(type);
            default -> Tag.MINEABLE_AXE.isTagged(type) || Tag.LEAVES.isTagged(type);
        };
        // Chests, furnaces and so on are only broken on purpose
        return rightTool && type.getHardness() >= 0 && type.getHardness() <= MAX_HARDNESS && !(block.getState(false) instanceof TileState);
    }

    @Override
    public boolean hasHalfInventory() {
        return true;
    }

    @Override
    public Material favoriteFood() {
        return Material.DRIED_KELP;
    }

    @Override
    public List<String> summary() {
        return List.of("+ Immune to fire and lava", "+ Digs 3x3 at once", "+ Breathes underwater", "- Digging makes you hungry", "- Half the inventory");
    }

    @Override
    public List<String> pros() {
        return List.of(
            "Fire and lava can't hurt you, and you can breathe underwater",
            "Takes 90% less fall damage",
            "Trail blazing tools dig 3x3 at once. Sneak to dig a single block");
    }

    @Override
    public List<String> cons() {
        return List.of(
            "Digging 3x3 makes you hungry. Digging single blocks doesn't",
            "Half the inventory space");
    }
}
