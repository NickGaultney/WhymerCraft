package com.whymertech.worldresetondeath.training;

import com.destroystokyo.paper.event.player.PlayerElytraBoostEvent;
import com.whymertech.worldresetondeath.roles.SkillEvent.Skill;
import com.whymertech.worldresetondeath.training.Lesson.Task;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Trident;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.SmithItemEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerPickupArrowEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

/** What each role learns in the yard. */
final class LessonPlans {

    private static final double FAR_AWAY = 24;
    private static final int SHELVES = 15;
    private static final int SPRINT = 60;
    private static final float HIGH = 15;
    private static final double NEXT_TO = 5;
    /** 2 seconds, with 4 looks in each. */
    private static final int LOOKS_NEXT_TO = 8;

    private LessonPlans() {}

    private static final Map<String, List<Task>> PLANS = Map.ofEntries(
        Map.entry("Adventurer", List.of(
            Task.of("Block an arrow: hold right-click with your shield, and look at the skeleton", 1, LessonPlans::isBlockedArrow).against(EntityType.SKELETON),
            Task.of("Beat 3 zombies with your sword", 3, LessonPlans::isKill).against(EntityType.ZOMBIE),
            Task.of("Hit a target at the end of the yard with your bow", 1, LessonPlans::isTargetHit))),
        Map.entry("Archer", List.of(
            skill("Try all 4 ways to shoot: press F with your bow in hand", 4, Skill.SWITCH_SHOT),
            Task.of("Hit something from 25 blocks away. The white line shows where that is", 1, LessonPlans::isFarHit),
            Task.of("Hit all 3 targets with one Spread Shot, from the yellow line", 1, LessonPlans::isTripleHit))),
        Map.entry("Barbarian", List.of(
            Task.of("Hit the dummy, and look at the damage", 1, LessonPlans::isHit).with(lesson -> {
                lesson.yard().putDummy();
                lesson.practice.room.training.refresh(lesson.practice);
            }),
            Task.of("Now you're hurt. Hit it again, and compare", 1, LessonPlans::isHit).with(lesson -> lesson.hurt(0.5, 17)),
            skill("Heal yourself: hit it with the sword that you started with", 1, Skill.DRAIN_LIFE).with(lesson -> lesson.hurt(0.5, 17)))),
        Map.entry("BlackSmith", List.of(
            Task.of("Hit the dummy with your mace", 1, (lesson, deed) -> isHit(lesson, deed) && lesson.player.getInventory().getItemInMainHand().getType() == Material.MACE)
                .with(lesson -> lesson.yard().putDummy()),
            Task.of("Put both worn pickaxes in an anvil. It costs no levels", 1, (lesson, deed) -> deed instanceof InventoryClickEvent click
                && click.getInventory().getType() == InventoryType.ANVIL && click.getRawSlot() == 2 && click.getCurrentItem() != null && !click.getCurrentItem().isEmpty())
                .with(lesson -> lesson.player.getInventory().addItem(wornPickaxe(), wornPickaxe())),
            Task.of("Turn the iron chestplate into diamond at a smithing table, without a template", 1, (lesson, deed) -> deed instanceof SmithItemEvent).with(lesson -> {
                lesson.give(Material.IRON_CHESTPLATE, 1);
                lesson.give(Material.DIAMOND, 1);
            }))),
        Map.entry("Blood Medic", List.of(
            skill("Your teammate is hurt: right-click with your healing rod", 1, Skill.HEAL_TEAMMATE).with(lesson -> lesson.yard().hurtStandIn()),
            Task.of("That cost you 2 hearts. Kill a monster to get one back", 1, LessonPlans::isKill).against(EntityType.ZOMBIE).with(lesson -> lesson.hurt(0.7, 17)),
            skill("Take off a piece of your armor, and try to heal your teammate", 1, Skill.HEAL_WITHOUT_ARMOR).with(lesson -> lesson.yard().hurtStandIn()))),
        Map.entry("Builder", List.of(
            skill("Build a wall: left-click and right-click two blocks with your wand, then right-click the air", 1, Skill.BUILD_SHAPE),
            skill("Press F with your wand to change the shape", 1, Skill.SWITCH_SHAPE),
            skill("Mark your wall, sneak and right-click the air to save it, and then build it again", 1, Skill.BUILD_BLUEPRINT))),
        Map.entry("Drowned", List.of(
            Task.of("Throw your trident, and wait until it's back", 1, (lesson, deed) -> deed instanceof PlayerPickupArrowEvent pickup && pickup.getArrow() instanceof Trident),
            Task.of("Hit the monster in the water, while you're in there too", 1, (lesson, deed) -> isHit(lesson, deed) && lesson.player.isInWater())
                .with(lesson -> lesson.call(EntityType.DROWNED, Yard.POND, 1)),
            skill("You're hurt. Stay in the water to heal", 1, Skill.HEAL_IN_WATER).with(lesson -> lesson.hurt(0.5, 17)))),
        Map.entry("Enchanter", List.of(
            Task.of("Put down your table, with a ring of 15 bookshelves 2 blocks away", SHELVES, LessonPlans::countShelves),
            Task.of("Enchant a sword", 1, (lesson, deed) -> deed instanceof EnchantItemEvent).with(lesson -> {
                lesson.give(Material.IRON_SWORD, 1);
                lesson.give(Material.LAPIS_LAZULI, 16);
            }),
            skill("Sneak and right-click the table for new offers", 1, Skill.NEW_OFFERS))),
        Map.entry("Farmer", List.of(
            skill("Right-click a ripe crop. It's planted again right away", 1, Skill.HARVEST),
            Task.of("Craft bread. Whoever eats it can dig faster", 1, (lesson, deed) -> deed instanceof CraftItemEvent craft && craft.getRecipe().getResult().getType() == Material.BREAD)
                .with(lesson -> lesson.give(Material.WHEAT, 3)),
            skill("Put down your scarecrow, and watch the monsters go there", 1, Skill.PLACE_SCARECROW).with(lesson -> lesson.call(EntityType.ZOMBIE, Yard.MONSTERS, 2)))),
        Map.entry("Fisherman", List.of(
            skill("Catch something with rotten flesh in your other hand", 1, Skill.FISH_WITH_BAIT).with(lesson -> lesson.give(Material.ROTTEN_FLESH, 16)),
            skill("Throw your hook at the monster, and pull it in", 1, Skill.YANK).against(EntityType.ZOMBIE),
            skill("Throw it again, and hit the monster while it's on the hook", 1, Skill.HIT_ON_HOOK).against(EntityType.ZOMBIE))),
        Map.entry("Glutton", List.of(
            skill("Eat anything, to find out what your teammate likes", 1, Skill.FIND_FAVORITE).with(lesson -> {
                lesson.give(Material.ROTTEN_FLESH, 4);
                lesson.hurt(1, 10);
            }),
            skill("It's carrots! Right-click the air with one to heal your teammate", 1, Skill.EAT_FAVORITE).with(lesson -> {
                lesson.give(Material.CARROT, 8);
                lesson.yard().hurtStandIn();
            }),
            skill("Eat a meal to heal yourself a bit, too", 1, Skill.EAT_MEAL).with(lesson -> {
                lesson.give(Material.BREAD, 8);
                lesson.hurt(0.6, 10);
            }))),
        Map.entry("Mad Scientist", List.of(
            Task.of("Right-click with your brewing stand. You can use it anywhere", 1, (lesson, deed) -> deed instanceof InventoryOpenEvent open && open.getInventory().getType() == InventoryType.BREWING),
            Task.of("Fill bottles with water, and brew Swiftness with sugar", 1, (lesson, deed) -> deed == Lesson.TICK && hasSwiftness(lesson.player))
                .with(lesson -> lesson.give(Material.SUGAR, 8)),
            Task.of("Drink it, and sprint", 1, (lesson, deed) -> deed == Lesson.TICK && lesson.player.isSprinting() && lesson.player.hasPotionEffect(PotionEffectType.SPEED)))),
        Map.entry("Miner", List.of(
            skill("Eat an ore: hold right-click with the raw copper", 1, Skill.EAT_ORE).with(lesson -> lesson.give(Material.RAW_COPPER, 16)),
            skill("Eat 3 more, to make the effect stronger", 1, Skill.STACK_BUFF).with(lesson -> lesson.give(Material.RAW_COPPER, 16)),
            skill("Right-click with your pickaxe, and fly through the rock", 1, Skill.FLY_THROUGH_WALLS))),
        Map.entry("Rogue", List.of(
            skill("Crouch to vanish", 1, Skill.HIDE),
            skill("Stay hidden, get behind the monster, and hit it with your dagger", 1, Skill.BACKSTAB).against(EntityType.ZOMBIE),
            skill("Press jump again in the air, to jump over the pond", 1, Skill.DOUBLE_JUMP))),
        Map.entry("Scout", List.of(
            Task.of("Sprint once across the yard", SPRINT, LessonPlans::countSprint),
            skill("Press jump again in the air", 1, Skill.DOUBLE_JUMP),
            Task.of("Jump down from the high platform. The control panel takes you there", 1, LessonPlans::isHardLanding))),
        Map.entry("TheHat", List.of(
            Task.of("Put on your elytra, jump, press jump again, and use a rocket", 1, (lesson, deed) -> deed instanceof PlayerElytraBoostEvent),
            Task.of("Land somewhere", 1, (lesson, deed) -> {
                if (deed != Lesson.TICK) return false;
                if (lesson.player.isGliding()) lesson.notes.add("flew");
                return !lesson.player.isGliding() && lesson.player.isOnGround() && lesson.notes.contains("flew");
            }),
            Task.of("Let the skeleton hit you, and look at your rockets: they don't work for 5 seconds", 1,
                (lesson, deed) -> deed == Lesson.TICK && lesson.player.hasCooldown(Material.FIREWORK_ROCKET)).against(EntityType.SKELETON))),
        Map.entry("Trail Blazer", List.of(
            skill("Dig into the rock. You dig 3x3 at once", 1, Skill.DIG_BIG),
            Task.of("Sneak while you dig, for a single block", 1, (lesson, deed) -> deed instanceof BlockBreakEvent && lesson.player.isSneaking()),
            Task.of("Walk through the lava next to the targets", 1, (lesson, deed) -> deed == Lesson.TICK && lesson.player.isInLava()))),
        Map.entry("Trapper", List.of(
            skill("Throw a trap at the monster", 1, Skill.CATCH).against(EntityType.ZOMBIE),
            skill("Use the egg to let it out. It fights for you now", 1, Skill.LET_OUT).against(EntityType.SKELETON),
            Task.of("Craft more traps, from an egg, iron and string", 1, (lesson, deed) -> deed instanceof CraftItemEvent craft && craft.getRecipe().getResult().getType() == Material.EGG).with(lesson -> {
                lesson.give(Material.IRON_INGOT, 2);
                lesson.give(Material.STRING, 2);
                lesson.player.getInventory().addItem(new ItemStack(Material.BROWN_EGG, 2)); // So that it doesn't look like a trap
            }))),
        Map.entry("Undead", List.of(
            Task.of("Walk up to the monsters. They don't mind you, until you hit one", LOOKS_NEXT_TO, LessonPlans::isLeftAlone)
                .with(lesson -> lesson.call(EntityType.ZOMBIE, Yard.MONSTERS, 3)),
            Task.of("Eat rotten flesh. It's good for you", 1, (lesson, deed) -> deed instanceof PlayerItemConsumeEvent eat && eat.getItem().getType() == Material.ROTTEN_FLESH)
                .with(lesson -> lesson.hurt(1, 10)),
            Task.of("Take off your helmet in the sun, and put it back on", 1, LessonPlans::isSafeFromSun).with(lesson -> {
                lesson.practice.room.night = false;
                lesson.practice.room.training.updateSky(lesson.practice.room);
            })))
    );

    /** Returns null for a role without any. */
    static List<Task> of(String role) {
        return PLANS.get(role);
    }

    // ---------------------------------------------------------------- What counts

    private static Task skill(String text, int times, Skill skill) {
        return Task.of(text, times, (lesson, deed) -> deed == skill);
    }

    private static boolean isHit(Lesson lesson, Object deed) {
        return deed instanceof EntityDamageByEntityEvent hit && hit.getEntity() instanceof Enemy && hit.getDamager().equals(lesson.player);
    }

    private static boolean isKill(Lesson lesson, Object deed) {
        return deed instanceof EntityDeathEvent;
    }

    private static boolean isBlockedArrow(Lesson lesson, Object deed) {
        return deed instanceof EntityDamageByEntityEvent hit && hit.getEntity().equals(lesson.player) && hit.getDamager() instanceof Projectile
            && lesson.player.isBlocking() && hit.getFinalDamage() <= 0;
    }

    private static boolean isTargetHit(Lesson lesson, Object deed) {
        return deed instanceof ProjectileHitEvent hit && hit.getHitBlock() != null && hit.getHitBlock().getType() == Material.TARGET;
    }

    private static boolean isFarHit(Lesson lesson, Object deed) {
        if (!(deed instanceof ProjectileHitEvent hit)) return false;
        Location place = isTargetHit(lesson, deed) ? hit.getHitBlock().getLocation().add(0.5, 0, 0.5) : hit.getHitEntity() instanceof LivingEntity target ? target.getLocation() : null;
        return place != null && place.distance(lesson.player.getLocation()) >= FAR_AWAY;
    }

    /** All arrows of one shot were launched in the same tick. */
    private static boolean isTripleHit(Lesson lesson, Object deed) {
        if (!isTargetHit(lesson, deed)) return false;
        ProjectileHitEvent hit = (ProjectileHitEvent) deed;
        int launched = Bukkit.getCurrentTick() - hit.getEntity().getTicksLived();
        lesson.notes.add(Map.entry(launched, hit.getHitBlock().getX()));
        return lesson.notes.stream().filter(note -> ((Map.Entry<?, ?>) note).getKey().equals(launched)).count() >= 3;
    }

    private static boolean countShelves(Lesson lesson, Object deed) {
        if (!(deed instanceof BlockPlaceEvent place)) return false;
        int most = 0;
        for (int x = -2; x <= 2; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -2; z <= 2; z++) {
                    Block table = place.getBlockPlaced().getRelative(x, y, z);
                    if (table.getType() == Material.ENCHANTING_TABLE) most = Math.max(most, shelvesAround(table));
                }
            }
        }
        lesson.setCount(Math.min(SHELVES, most));
        return false;
    }

    private static int shelvesAround(Block table) {
        int shelves = 0;
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) != 2) continue;
                for (int y = 0; y <= 1; y++) {
                    if (table.getRelative(x, y, z).getType() == Material.BOOKSHELF) shelves++;
                }
            }
        }
        return shelves;
    }

    private static boolean countSprint(Lesson lesson, Object deed) {
        if (deed != Lesson.TICK) return false;
        Location now = lesson.player.getLocation();
        Location last = lesson.notes.stream().map(Location.class::cast).findFirst().orElse(now);
        // They could only be faster than that if something moved them
        if (lesson.player.isSprinting() && now.distance(last) < 8) lesson.setCount((int) Math.round(lesson.count() + now.distance(last)));
        lesson.notes.clear();
        lesson.notes.add(now);
        return false;
    }

    private static boolean isHardLanding(Lesson lesson, Object deed) {
        if (deed != Lesson.TICK) return false;
        if (lesson.player.getFallDistance() >= HIGH) lesson.notes.add("fell");
        return lesson.player.isOnGround() && lesson.notes.contains("fell");
    }

    private static boolean isLeftAlone(Lesson lesson, Object deed) {
        if (deed != Lesson.TICK) return false;
        Set<Entity> near = new HashSet<>(lesson.player.getNearbyEntities(NEXT_TO, 3, NEXT_TO));
        return near.stream().anyMatch(entity -> entity instanceof Enemy && entity instanceof Mob monster && monster.hasAI() && !lesson.player.equals(monster.getTarget()));
    }

    private static boolean isSafeFromSun(Lesson lesson, Object deed) {
        if (deed != Lesson.TICK) return false;
        ItemStack helmet = lesson.player.getInventory().getHelmet();
        boolean covered = helmet != null && !helmet.isEmpty();
        if (!covered && lesson.player.getFireTicks() > 0) lesson.notes.add("burned");
        return covered && lesson.notes.contains("burned");
    }

    private static boolean hasSwiftness(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null || !(item.getItemMeta() instanceof PotionMeta potion) || potion.getBasePotionType() == null) continue;
            if (Set.of(PotionType.SWIFTNESS, PotionType.LONG_SWIFTNESS, PotionType.STRONG_SWIFTNESS).contains(potion.getBasePotionType())) return true;
        }
        return false;
    }

    private static ItemStack wornPickaxe() {
        ItemStack pickaxe = new ItemStack(Material.IRON_PICKAXE);
        pickaxe.editMeta(Damageable.class, meta -> meta.setDamage(Material.IRON_PICKAXE.getMaxDurability() * 3 / 4));
        return pickaxe;
    }
}
