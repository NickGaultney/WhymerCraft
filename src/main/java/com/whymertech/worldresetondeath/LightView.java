package com.whymertech.worldresetondeath;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayList;
import java.util.stream.Stream;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.RayTraceResult;

/** Shows players with a torch in their hand where monsters can still come from. Nobody else sees it. */
public class LightView implements TabExecutor {

    private static final NamespacedKey SETTING = new NamespacedKey("worldresetondeath", "light_view");
    private static final int SEARCH_TICKS = 20;
    private static final int DRAW_TICKS = 10;
    private static final int MOST_DOTS = 200;
    private static final double REACH = 5;

    private static final Particle.DustOptions DARK = new Particle.DustOptions(Color.RED, 1);
    private static final Particle.DustOptions DARK_AT_NIGHT = new Particle.DustOptions(Color.YELLOW, 1);
    private static final Particle.DustOptions WOULD_BE_LIT = new Particle.DustOptions(Color.LIME, 1);
    private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN);

    /** What's around a player who uses the light view, with the nearest spots first. */
    public record View(List<Block> dark, List<Block> darkAtNight) {
        public boolean isSafe() {
            return dark.isEmpty() && darkAtNight.isEmpty();
        }
    }

    private final GameManager gameManager;
    private final Map<UUID, View> views = new HashMap<>();
    private final Map<UUID, Component> lastTexts = new HashMap<>();

    public LightView(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    public void start(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, this::update, 1, 1);
    }

    /** Every player has their own tick, so that the searches are spread out. */
    private void update() {
        int tick = Bukkit.getCurrentTick();
        for (Player player : Bukkit.getOnlinePlayers()) {
            int ownTick = Math.floorMod(tick + player.getEntityId(), SEARCH_TICKS);
            if (ownTick % DRAW_TICKS != 0) continue;
            if (!isUsing(player)) {
                views.remove(player.getUniqueId());
                lastTexts.remove(player.getUniqueId());
                continue;
            }
            if (ownTick == 0 || !views.containsKey(player.getUniqueId())) {
                View view = look(player);
                views.put(player.getUniqueId(), view);
                tell(player, view);
            }
            draw(player, views.get(player.getUniqueId()));
        }
        if (tick % 1200 == 0) {
            views.keySet().removeIf(uuid -> Bukkit.getPlayer(uuid) == null);
            lastTexts.keySet().removeIf(uuid -> Bukkit.getPlayer(uuid) == null);
        }
    }

    private boolean isUsing(Player player) {
        // Only where ambushes happen. Monsters follow other rules in the Nether and The End
        boolean inRun = gameManager.isPlaying(player) && player.getWorld().getName().equals(GameManager.WORLD_NAME) && !gameManager.isFighting(player);
        if (!inRun && !(gameManager.isTraining(player) && gameManager.getTraining().hasDarkSpots(player))) return false;
        String setting = player.getPersistentDataContainer().get(SETTING, PersistentDataType.STRING);
        return setting == null ? heldLight(player) != null : setting.equals("on");
    }

    /** The torch or lantern in one of their hands, or null if they don't have one. */
    private static Material heldLight(Player player) {
        return Stream.of(player.getInventory().getItemInMainHand().getType(), player.getInventory().getItemInOffHand().getType())
            .filter(LightView::isLight).findFirst().orElse(null);
    }

    private static boolean isLight(Material item) {
        return item != Material.REDSTONE_TORCH && item.isBlock() && (item.name().endsWith("TORCH") || item.name().endsWith("LANTERN"));
    }

    public static View look(Player player) {
        Block feet = player.getLocation().getBlock();
        Set<Block> spots = new HashSet<>(DarkSpots.onLand(feet));
        if (player.isInWater()) spots.addAll(DarkSpots.inWater(feet));

        List<Block> dark = new ArrayList<>();
        List<Block> darkAtNight = new ArrayList<>();
        for (Block spot : spots) {
            if (!DarkSpots.isDarkAtNight(spot)) continue;
            (DarkSpots.isDark(spot) ? dark : darkAtNight).add(spot);
        }
        Comparator<Block> nearest = Comparator.comparingDouble(spot -> spot.getLocation().distanceSquared(feet.getLocation()));
        dark.sort(nearest);
        darkAtNight.sort(nearest);
        return new View(dark, darkAtNight);
    }

    private void tell(Player player, View view) {
        Component text;
        if (Ambushes.isBoating(player)) {
            text = Component.text("Light doesn't stop phantoms at sea", NamedTextColor.RED);
        } else if (!view.dark().isEmpty()) {
            text = Component.text(view.dark().size() + (view.dark().size() == 1 ? " dark spot nearby" : " dark spots nearby"), NamedTextColor.RED);
        } else if (!view.darkAtNight().isEmpty()) {
            text = Component.text("Safe until dark: " + view.darkAtNight().size() + (view.darkAtNight().size() == 1 ? " spot needs light" : " spots need light"), NamedTextColor.YELLOW);
        } else {
            text = Component.text("Safe: no dark spots within " + DarkSpots.RADIUS + " blocks", NamedTextColor.GREEN);
        }

        // When it's always on, it would hide everything else that's shown there
        boolean changed = !text.color().equals(lastTexts.getOrDefault(player.getUniqueId(), Component.empty()).color());
        if (changed || heldLight(player) != null) player.sendActionBar(text);
        lastTexts.put(player.getUniqueId(), text);
    }

    private void draw(Player player, View view) {
        Set<Block> wouldBeLit = view.isSafe() ? Set.of() : previewLight(player);
        int left = MOST_DOTS;
        for (List<Block> spots : List.of(view.dark(), view.darkAtNight())) {
            for (Block spot : spots) {
                if (left-- <= 0) return;
                Particle.DustOptions color = wouldBeLit.contains(spot) ? WOULD_BE_LIT : spots == view.dark() ? DARK : DARK_AT_NIGHT;
                player.spawnParticle(Particle.DUST, spot.getX() + 0.5, spot.getY() + 0.2, spot.getZ() + 0.5, 1, 0, 0, 0, 0, color);
            }
        }
    }

    /** Every block that the torch they're holding would light up if they placed it where they're looking. */
    public static Set<Block> previewLight(Player player) {
        Material light = heldLight(player);
        if (light == null) return Set.of();
        Location eyes = player.getEyeLocation();
        RayTraceResult hit = player.getWorld().rayTraceBlocks(eyes, eyes.getDirection(), REACH, FluidCollisionMode.NEVER, true);
        if (hit == null || hit.getHitBlock() == null || hit.getHitBlockFace() == null) return Set.of();

        boolean hangs = hit.getHitBlockFace() == BlockFace.DOWN;
        if (hangs && light.name().endsWith("TORCH")) return Set.of(); // Those only go on floors and walls
        Block start = hit.getHitBlock().isReplaceable() ? hit.getHitBlock() : hit.getHitBlock().getRelative(hit.getHitBlockFace());
        if (!start.isReplaceable() || start.isLiquid()) return Set.of();

        // Light gets weaker by 1 with every block, and goes around corners
        Set<Block> lit = new HashSet<>(Set.of(start));
        List<Block> edge = List.of(start);
        for (int level = light.createBlockData().getLightEmission() - 1; level > 0 && !edge.isEmpty(); level--) {
            List<Block> next = new ArrayList<>();
            for (Block block : edge) {
                for (BlockFace side : SIDES) {
                    Block neighbor = block.getRelative(side);
                    if (!neighbor.getType().isOccluding() && lit.add(neighbor)) next.add(neighbor);
                }
            }
            edge = next;
        }
        return lit;
    }

    // ---------------------------------------------------------------- /light

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }
        String setting = args.length == 1 ? args[0].toLowerCase() : "";
        switch (setting) {
            case "on", "off" -> player.getPersistentDataContainer().set(SETTING, PersistentDataType.STRING, setting);
            case "auto" -> player.getPersistentDataContainer().remove(SETTING);
            default -> {
                return false; // Shows the usage message
            }
        }
        player.sendMessage("The light view is now " + switch (setting) {
            case "on" -> "always on. Monsters can come from red dots now, and from yellow dots at night.";
            case "off" -> "off. Use /light auto to see it while you hold a torch.";
            default -> "on while you hold a torch or lantern.";
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return args.length == 1 ? Stream.of("on", "off", "auto").filter(option -> option.startsWith(args[0].toLowerCase())).toList() : List.of();
    }
}
