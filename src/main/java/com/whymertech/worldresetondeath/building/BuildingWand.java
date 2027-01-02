package com.whymertech.worldresetondeath.building;

import com.whymertech.worldresetondeath.roles.AbilitiesResetEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.roles.BuilderRole;
import com.whymertech.worldresetondeath.roles.SkillEvent;

/** What happens when a Builder uses their wand. Players who fight for the role get to borrow one. */
public class BuildingWand implements Listener {

    private static final int EXTEND_RANGE = 6;
    private static final int BLUEPRINT_RANGE = 24;
    private static final double UNDO_RANGE = 64;
    private static final int PREVIEW_TICKS = 8;
    private static final int MOST_RED_SPOTS = 100;
    private static final int MOST_TO_CHECK = 8000;

    /** What one player is doing with their wand. */
    private static class Session {
        private Shape shape = Shape.WALLS;
        private Shape shapeWithCorners = Shape.WALLS;
        private Block corner1;
        private Block corner2;
        private Material material;
        private int slot = -1;
        private Build build;
        private List<Build.Placed> last = List.of();
        private int gameNumber;
    }

    /** What would be built right now, or why not. */
    private record Plan(Shape.Box box, List<Build.Target> targets, List<Block> inTheWay, Map<Material, Integer> cost, String problem) {
        static Plan impossible(Shape.Box box, String problem) {
            return new Plan(box, List.of(), List.of(), Map.of(), problem);
        }
    }

    private final Plugin plugin;
    private final GameManager gameManager;
    private final SavedBuilds builds;
    private final SavedBuildMenu menu;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public BuildingWand(Plugin plugin, GameManager gameManager, SavedBuilds builds) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.builds = builds;
        this.menu = new SavedBuildMenu(plugin, this, builds);
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(menu, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::everyTick, 1, 1);
        Bukkit.getScheduler().runTaskTimer(plugin, this::showPreviews, PREVIEW_TICKS, PREVIEW_TICKS);
    }

    /** Gives back what unfinished blueprints still owe, while the players are still here. */
    public void shutDown() {
        for (Session session : sessions.values()) {
            if (session.build != null) session.build.finish(null);
            session.build = null;
        }
    }

    private Session sessionOf(Player player) {
        Session session = sessions.computeIfAbsent(player.getUniqueId(), uuid -> new Session());
        if (session.gameNumber != gameManager.getGameNumber()) {
            // Those places are in a world that's gone
            session.gameNumber = gameManager.getGameNumber();
            session.corner1 = null;
            session.corner2 = null;
            session.last = List.of();
        }
        return session;
    }

    private boolean canUse(Player player, ItemStack item) {
        if (!BuilderRole.isWand(item) || !gameManager.canUseAbilities(player)) return false;
        return LentItems.isLent(item) ? gameManager.isFighting(player) : gameManager.getRole(player) instanceof BuilderRole;
    }

    public boolean isHoldingWand(Player player) {
        return canUse(player, player.getInventory().getItemInMainHand());
    }

    /** Stops what they're building and forgets everything else, for when a fight starts or ends. */
    public void reset(Player player) {
        Session session = sessions.remove(player.getUniqueId());
        if (session != null && session.build != null) session.build.finish(null);
    }

    @EventHandler
    public void onAbilitiesReset(AbilitiesResetEvent event) {
        reset(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        reset(event.getPlayer());
        builds.forget(event.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Build.giveBackUnfinished(gameManager, event.getPlayer());
    }

    private void everyTick() {
        for (Session session : List.copyOf(sessions.values())) {
            if (session.build == null || session.build.tick()) continue;
            if (!session.build.placed().isEmpty()) session.last = List.copyOf(session.build.placed());
            session.build = null;
        }
    }

    private static void say(Player player, String message, NamedTextColor color) {
        player.sendMessage(Component.text(message, color));
    }

    private static void hint(Player player, String message, NamedTextColor color) {
        player.sendActionBar(Component.text(message, color));
    }

    // ---------------------------------------------------------------- Clicking

    @EventHandler
    public void onClick(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND || !canUse(player, event.getItem())) return;
        Block clicked = event.getClickedBlock();
        if (clicked != null && event.useInteractedBlock() == Event.Result.DENY) return; // Such as the altar in an arena
        event.setCancelled(true);

        Session session = sessionOf(player);
        switch (event.getAction()) {
            case LEFT_CLICK_BLOCK, LEFT_CLICK_AIR -> {
                if (player.isSneaking()) undo(player, session);
                else if (clicked != null) setCorner(player, session, true, clicked, event.getBlockFace());
            }
            case RIGHT_CLICK_BLOCK -> {
                if (player.isSneaking()) pickMaterial(player, session, clicked.getType());
                else if (session.shape.usesCorners()) setCorner(player, session, false, clicked, event.getBlockFace());
                else build(player, session); // There's nothing else a click could mean
            }
            case RIGHT_CLICK_AIR -> {
                if (player.isSneaking()) openMenu(player);
                else build(player, session);
            }
            default -> {}
        }
    }

    /** The top of a block means the space on it, so that clicking the ground builds on the ground. */
    private void setCorner(Player player, Session session, boolean first, Block clicked, BlockFace face) {
        if (session.shape.usesCorners()) {
            session.shapeWithCorners = session.shape;
        } else {
            // Otherwise the click for the second corner would build a blueprint
            session.shape = session.shapeWithCorners;
            session.corner2 = null;
        }
        Block corner = face == BlockFace.UP ? clicked.getRelative(BlockFace.UP) : clicked;
        if (first) session.corner1 = corner;
        else session.corner2 = corner;
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, first ? 1.2f : 1.5f);
        Block other = first ? session.corner2 : session.corner1;
        if (other == null) say(player, "Corner " + (first ? 1 : 2) + " set. " + (first ? "Right" : "Left") + "-click another block for corner " + (first ? 2 : 1) + ".", NamedTextColor.GRAY);
        else if (!other.getWorld().equals(corner.getWorld())) {
            if (first) session.corner2 = null;
            else session.corner1 = null;
        }
    }

    private void pickMaterial(Player player, Session session, Material type) {
        if (!BuildBlocks.isBuildingBlock(type)) {
            say(player, "The wand can't build with " + BuildBlocks.nameOf(type) + ".", NamedTextColor.RED);
            return;
        }
        session.material = type;
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.8f);
        say(player, "Building with " + BuildBlocks.nameOf(type) + " now.", NamedTextColor.GREEN);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (!isHoldingWand(player)) return;
        event.setCancelled(true);
        Session session = sessionOf(player);
        Shape[] all = Shape.values();
        int step = player.isSneaking() ? all.length - 1 : 1;
        do {
            session.shape = all[(session.shape.ordinal() + step) % all.length];
        } while (session.shape == Shape.BLUEPRINT && gameManager.isFighting(player));
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.5f);
        showPreview(player, session);
        SkillEvent.call(player, SkillEvent.Skill.SWITCH_SHAPE);
    }

    // ---------------------------------------------------------------- Blueprints

    public void openMenu(Player player) {
        if (gameManager.isFighting(player)) say(player, "You can't use blueprints in an arena.", NamedTextColor.RED);
        else menu.open(player);
    }

    void save(Player player, int slot) {
        Session session = sessionOf(player);
        if (session.corner1 == null || session.corner2 == null) {
            say(player, "Mark two corners around the build first: left-click one with the wand, and right-click the other.", NamedTextColor.RED);
            return;
        }
        Shape.Box box = Shape.Box.between(session.corner1, session.corner2);
        if (box.isTooLong()) {
            say(player, "That's too big. Blueprints can be " + Shape.LONGEST_SIDE + " blocks long at most.", NamedTextColor.RED);
            return;
        }
        SavedBuild build = SavedBuild.copy("Blueprint " + (slot + 1), player.getFacing(), box);
        if (build.parts().isEmpty()) say(player, "There's nothing between those corners that can be saved.", NamedTextColor.RED);
        else if (build.parts().size() > Shape.MOST_BLOCKS) say(player, "That's " + build.parts().size() + " blocks. Blueprints can have " + Shape.MOST_BLOCKS + " at most.", NamedTextColor.RED);
        else if (builds.set(player, slot, build)) {
            say(player, "Saved " + build.parts().size() + " blocks. Name it with /blueprint rename " + (slot + 1) + " <name>", NamedTextColor.GREEN);
            player.playSound(player.getLocation(), Sound.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.0f, 1.0f);
        } else say(player, "Something went wrong saving that.", NamedTextColor.RED);
    }

    void pick(Player player, int slot) {
        Session session = sessionOf(player);
        session.slot = slot;
        session.shape = Shape.BLUEPRINT;
        say(player, "Hold your wand and look where " + builds.of(player)[slot].name() + " should go. Right-click to build it.", NamedTextColor.GREEN);
    }

    void onDeleted(Player player, int slot) {
        Session session = sessionOf(player);
        if (session.slot == slot) session.slot = -1;
    }

    // ---------------------------------------------------------------- Planning

    private Plan plan(Player player, Session session, Map<Material, Integer> have) {
        return switch (session.shape) {
            case EXTEND -> planExtend(player);
            case BLUEPRINT -> planBlueprint(player, session);
            default -> planShape(player, session, have);
        };
    }

    private Plan planShape(Player player, Session session, Map<Material, Integer> have) {
        if (session.corner1 == null || session.corner2 == null || !session.corner1.getWorld().equals(player.getWorld())) {
            return Plan.impossible(null, "Left-click and right-click two blocks for the corners");
        }
        Shape.Box box = session.shape.boxBetween(session.corner1, session.corner2);
        if (box.isTooLong()) return Plan.impossible(box, "Too big. " + Shape.LONGEST_SIDE + " blocks long at most");
        Material material = session.material != null ? session.material
            : have.entrySet().stream().filter(entry -> BuildBlocks.isBuildingBlock(entry.getKey())).max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        if (material == null) return Plan.impossible(box, "You have no blocks to build with");
        List<Block> blocks = session.shape.blocksIn(box);
        if (blocks.size() > MOST_TO_CHECK) return Plan.impossible(box, "Too big. " + Shape.MOST_BLOCKS + " blocks at most");
        BlockData data = BuildBlocks.simplify(material.createBlockData());
        return finishPlan(box, blocks.stream().map(block -> new Build.Target(block, data)).toList());
    }

    private Plan planExtend(Player player) {
        RayTraceResult looking = player.rayTraceBlocks(EXTEND_RANGE);
        if (looking == null || looking.getHitBlock() == null) return Plan.impossible(null, "Look at a block to add a layer to it");
        Block start = looking.getHitBlock();
        BlockFace side = looking.getHitBlockFace();
        if (!BuildBlocks.isBuildingBlock(start.getType())) return Plan.impossible(null, "The wand can't build with " + BuildBlocks.nameOf(start.getType()));
        List<Block> surface = Shape.surface(start, side);
        if (surface.isEmpty()) return Plan.impossible(null, "There's no room there");
        List<Build.Target> targets = surface.stream().map(block -> new Build.Target(block.getRelative(side), BuildBlocks.simplify(block.getBlockData())))
            .sorted(Comparator.comparingInt(target -> target.block().getY())).toList();
        Shape.Box box = targets.stream().map(Build.Target::block).map(block -> new Shape.Box(block, block))
            .reduce((a, b) -> new Shape.Box(Shape.Box.between(a.min(), b.min()).min(), Shape.Box.between(a.max(), b.max()).max())).orElseThrow();
        return finishPlan(box, targets);
    }

    private Plan planBlueprint(Player player, Session session) {
        SavedBuild saved = session.slot < 0 ? null : builds.of(player)[session.slot];
        if (saved == null) return Plan.impossible(null, "Sneak and right-click the air to pick a blueprint");
        RayTraceResult looking = player.rayTraceBlocks(BLUEPRINT_RANGE);
        if (looking == null || looking.getHitBlock() == null) return Plan.impossible(null, "Look at where " + saved.name() + " should go");
        SavedBuild build = saved.facing(player.getFacing());
        Shape.Box box = build.boxAt(looking.getHitBlock().getRelative(looking.getHitBlockFace()));
        return finishPlan(box, build.targetsIn(box));
    }

    private static Plan finishPlan(Shape.Box box, List<Build.Target> all) {
        List<Build.Target> targets = new ArrayList<>();
        List<Block> inTheWay = new ArrayList<>();
        for (Build.Target target : all) {
            Block other = BuildBlocks.otherHalf(target.block(), target.data());
            if (BuildBlocks.isFree(target.block()) && (other == null || BuildBlocks.isFree(other))) targets.add(target);
            else inTheWay.add(target.block());
        }
        Map<Material, Integer> cost = SavedBuild.cost(targets.stream().map(Build.Target::data).toList());
        String problem = targets.isEmpty() ? "There's no room for that" : targets.size() > Shape.MOST_BLOCKS ? "Too big. " + Shape.MOST_BLOCKS + " blocks at most" : null;
        return new Plan(box, targets, inTheWay, cost, problem);
    }

    private static Map<Material, Integer> missing(Map<Material, Integer> cost, Map<Material, Integer> have) {
        return cost.entrySet().stream().filter(entry -> have.getOrDefault(entry.getKey(), 0) < entry.getValue())
            .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue() - have.getOrDefault(entry.getKey(), 0)));
    }

    // ---------------------------------------------------------------- Building and undoing

    private void build(Player player, Session session) {
        if (session.build != null) return;
        Map<Material, Integer> have = Supplies.count(player);
        Plan plan = plan(player, session, have);
        if (plan.problem() != null) {
            hint(player, plan.problem(), NamedTextColor.RED);
            return;
        }
        if (session.shape != Shape.BLUEPRINT) {
            session.build = new Build(gameManager, player, plan.targets(), null);
            return;
        }
        if (gameManager.isFighting(player)) return;

        Map<Material, Integer> missing = missing(plan.cost(), have);
        if (!missing.isEmpty()) {
            say(player, "You still need " + missing.entrySet().stream().sorted(Map.Entry.<Material, Integer>comparingByValue().reversed())
                .map(entry -> entry.getValue() + " " + BuildBlocks.nameOf(entry.getKey())).collect(Collectors.joining(", ")) + ".", NamedTextColor.RED);
            return;
        }
        Map<Material, Integer> paid = new HashMap<>();
        for (Map.Entry<Material, Integer> entry : plan.cost().entrySet()) {
            if (Supplies.take(player, entry.getKey(), entry.getValue()) != null) {
                paid.put(entry.getKey(), entry.getValue());
                continue;
            }
            paid.forEach((type, amount) -> Supplies.give(player, type, amount, false));
            say(player, "You still need more " + BuildBlocks.nameOf(entry.getKey()) + ".", NamedTextColor.RED);
            return;
        }
        session.build = new Build(gameManager, player, plan.targets(), paid);
    }

    /** Takes away what was built last, as long as it's still there. Otherwise a crater could be turned back into blocks. */
    private void undo(Player player, Session session) {
        if (session.build != null) {
            session.build.finish(Component.text("Stopped building. Undo again to take it down.", NamedTextColor.YELLOW));
            session.last = List.copyOf(session.build.placed());
            session.build = null;
            return;
        }
        if (session.last.isEmpty()) {
            hint(player, "There's nothing to undo", NamedTextColor.RED);
            return;
        }
        Location here = player.getLocation();
        Location there = session.last.getFirst().block().getLocation();
        if (!here.getWorld().equals(there.getWorld()) || here.distance(there) > UNDO_RANGE) {
            hint(player, "You're too far away to undo that", NamedTextColor.RED);
            return;
        }

        int removed = 0;
        for (Build.Placed placed : session.last.reversed()) {
            Block block = placed.block();
            if (block.getType() != placed.type()) continue;
            BlockData data = block.getBlockData();
            if (block.getType() == Material.CAKE && !data.equals(Material.CAKE.createBlockData())) continue; // Someone had a piece
            Block other = BuildBlocks.otherHalf(block, data);
            if (other != null) {
                if (other.getType() != block.getType()) continue;
                gameManager.getWorlds().markRemoved(other);
                other.setType(Material.AIR, false);
            } else if (block.getState(false) instanceof TileState) {
                // Drops itself along with whatever is in it by now
                gameManager.getWorlds().markRemoved(block);
                block.breakNaturally(carefulTool());
                removed++;
                continue;
            }
            gameManager.getWorlds().markRemoved(block);
            block.setType(Material.AIR);
            Supplies.give(player, BuildBlocks.itemFor(data.getMaterial()), BuildBlocks.cost(data), placed.lent());
            removed++;
        }
        session.last = List.of();
        player.playSound(here, Sound.ENTITY_ITEM_PICKUP, 1.0f, 0.7f);
        say(player, "Took down " + removed + (removed == 1 ? " block." : " blocks."), NamedTextColor.YELLOW);
    }

    private static ItemStack carefulTool() {
        ItemStack tool = new ItemStack(Material.DIAMOND_PICKAXE);
        tool.addEnchantment(Enchantment.SILK_TOUCH, 1);
        return tool;
    }

    // ---------------------------------------------------------------- Preview

    private void showPreviews() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isHoldingWand(player)) showPreview(player, sessionOf(player));
        }
    }

    /** An outline that only the Builder sees, and what it costs. */
    private void showPreview(Player player, Session session) {
        if (session.build != null) return;
        Map<Material, Integer> have = Supplies.count(player);
        Plan plan = plan(player, session, have);
        Map<Material, Integer> missing = missing(plan.cost(), have);
        boolean possible = plan.problem() == null && missing.isEmpty();
        if (plan.box() != null) outline(player, plan.box(), possible ? Color.LIME : Color.ORANGE);
        if (session.shape == Shape.BLUEPRINT) {
            plan.inTheWay().stream().limit(MOST_RED_SPOTS).forEach(block ->
                player.spawnParticle(Particle.DUST, block.getLocation().add(0.5, 0.5, 0.5), 2, 0.3, 0.3, 0.3, 0, new Particle.DustOptions(Color.RED, 1.2f)));
        }

        String details;
        if (plan.problem() != null) {
            details = plan.problem();
        } else if (plan.cost().size() == 1) {
            Map.Entry<Material, Integer> only = plan.cost().entrySet().iterator().next();
            details = "Needs " + only.getValue() + " " + BuildBlocks.nameOf(only.getKey()) + ", you have " + have.getOrDefault(only.getKey(), 0);
        } else {
            details = plan.targets().size() + " blocks" + (missing.isEmpty() ? ", and you have them all" : ", but you're missing " + missing.size() + (missing.size() == 1 ? " kind" : " kinds"));
        }
        player.sendActionBar(Component.text(session.shape.title() + ": ", NamedTextColor.GOLD).append(Component.text(details, possible ? NamedTextColor.GREEN : NamedTextColor.YELLOW)));
    }

    private static void outline(Player player, Shape.Box box, Color color) {
        Particle.DustOptions dust = new Particle.DustOptions(color, 0.8f);
        double[] size = {box.width(), box.height(), box.depth()};
        for (int axis = 0; axis < 3; axis++) {
            int steps = (int) Math.clamp(size[axis] * 2, 2, 24);
            for (int step = 0; step <= steps; step++) {
                double along = size[axis] * step / steps;
                for (int edge = 0; edge < 4; edge++) {
                    double[] point = new double[3];
                    point[axis] = along;
                    point[(axis + 1) % 3] = (edge & 1) * size[(axis + 1) % 3];
                    point[(axis + 2) % 3] = (edge >> 1) * size[(axis + 2) % 3];
                    player.spawnParticle(Particle.DUST, box.min().getLocation().add(point[0], point[1], point[2]), 1, 0, 0, 0, 0, dust);
                }
            }
        }
    }
}
