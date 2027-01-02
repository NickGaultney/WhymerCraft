package com.whymertech.worldresetondeath.guides;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import com.whymertech.worldresetondeath.Ambushes;
import com.whymertech.worldresetondeath.Augments;
import com.whymertech.worldresetondeath.DifficultyScaler;
import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.trials.Trials;

/** The characters in the lobby. Operators choose where they stand. They aren't saved with the world, only their places are. */
public final class Guides implements Listener, TabExecutor {

    private static final NamespacedKey TALKED = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "talked_to_guide");
    private static final int UPDATE_TICKS = 10;
    private static final double NOTICES = 8;
    private static final double TRAIL_LENGTH = 8;
    private static final double TRAIL_STEP = 0.8;
    /** Clicking someone also uses what's in the player's hand. That comes separately, a moment later. */
    private static final int TICKS_OF_ONE_CLICK = 4;

    /** @param sign what's only for new players, or null */
    private record Character(Mannequin body, TextDisplay sign) {
        private boolean isThere() {
            return body.isValid() && (sign == null || sign.isValid());
        }

        private void remove() {
            body.remove();
            if (sign != null) sign.remove();
        }
    }

    private final Plugin plugin;
    private final GameManager gameManager;
    private final GuideWindow window;
    private final File file;
    private final Map<Guide, Location> places = new EnumMap<>(Guide.class);
    private final Map<Guide, Character> characters = new EnumMap<>(Guide.class);
    /** Whoever has never played or talked to The Guide. */
    private final Set<UUID> newcomers = new HashSet<>();
    private final Map<UUID, Integer> lastClick = new HashMap<>();

    public Guides(Plugin plugin, GameManager gameManager, Trials trials, Augments augments, DifficultyScaler scaler, Ambushes ambushes) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.window = new GuideWindow(new GuideTexts(gameManager, trials, augments, scaler, ambushes));
        this.file = new File(plugin.getDataFolder(), "guides.yml");
    }

    public void start() {
        load();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::update, 1, UPDATE_TICKS);
    }

    public void shutDown() {
        characters.values().forEach(Character::remove);
        characters.clear();
    }

    // ---------------------------------------------------------------- Where they stand

    private static World lobby() {
        return Bukkit.getWorld(GameManager.LOBBY_WORLD_NAME);
    }

    private void load() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (Guide guide : Guide.values()) {
            ConfigurationSection place = yaml.getConfigurationSection(guide.key());
            if (place != null) places.put(guide, new Location(lobby(), place.getDouble("x"), place.getDouble("y"), place.getDouble("z"), (float) place.getDouble("yaw"), 0));
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        places.forEach((guide, place) -> {
            yaml.set(guide.key() + ".x", place.getX());
            yaml.set(guide.key() + ".y", place.getY());
            yaml.set(guide.key() + ".z", place.getZ());
            yaml.set(guide.key() + ".yaw", place.getYaw());
        });
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save where the guides stand: " + e.getMessage());
        }
    }

    /** Where someone stands who talks to The Coach, or null if they aren't in the lobby. */
    public Location inFrontOfCoach() {
        Location coach = places.get(Guide.COACH);
        if (coach == null) return null;
        Location place = coach.clone().add(coach.getDirection().multiply(2));
        if (!place.getBlock().isPassable() || !place.clone().add(0, 1, 0).getBlock().isPassable()) return null;
        return place.setDirection(coach.toVector().subtract(place.toVector()));
    }

    private void removeCharacter(Guide guide) {
        Character character = characters.remove(guide);
        if (character != null) character.remove();
    }

    private void update() {
        places.forEach((guide, place) -> {
            if (!place.getWorld().isChunkLoaded(place.getBlockX() >> 4, place.getBlockZ() >> 4)) return;
            Character character = characters.get(guide);
            if (character == null || !character.isThere()) {
                removeCharacter(guide);
                characters.put(guide, create(guide, place));
            } else {
                lookAround(character.body(), place);
            }
        });
        Character first = characters.get(Guide.GUIDE);
        if (first != null && first.isThere()) newcomers.forEach(uuid -> showTheWay(Bukkit.getPlayer(uuid), first.body().getLocation()));
    }

    private Character create(Guide guide, Location place) {
        Mannequin body = place.getWorld().spawn(place, Mannequin.class, mannequin -> {
            mannequin.setPersistent(false);
            mannequin.setImmovable(true);
            mannequin.setInvulnerable(true);
            mannequin.setSilent(true);
            mannequin.setCollidable(false);
            mannequin.customName(Component.text(guide.title(), NamedTextColor.GOLD));
            mannequin.setCustomNameVisible(true);
            mannequin.setDescription(Component.text(guide.topic(), NamedTextColor.GRAY));
            EntityEquipment equipment = mannequin.getEquipment();
            equipment.setChestplate(clothes(Material.LEATHER_CHESTPLATE, guide));
            equipment.setLeggings(clothes(Material.LEATHER_LEGGINGS, guide));
            equipment.setBoots(clothes(Material.LEATHER_BOOTS, guide));
            equipment.setItemInMainHand(new ItemStack(guide.item()));
        });
        if (guide != Guide.GUIDE) return new Character(body, null);
        TextDisplay sign = place.getWorld().spawn(place.clone().add(0, 2.8, 0), TextDisplay.class, display -> {
            display.setPersistent(false);
            display.setVisibleByDefault(false);
            display.setBillboard(Display.Billboard.CENTER);
            display.text(Component.text("New here? Talk to me!", NamedTextColor.GREEN));
        });
        newcomers.stream().map(Bukkit::getPlayer).forEach(player -> player.showEntity(plugin, sign));
        return new Character(body, sign);
    }

    private static ItemStack clothes(Material type, Guide guide) {
        ItemStack item = new ItemStack(type);
        item.editMeta(LeatherArmorMeta.class, meta -> meta.setColor(guide.color()));
        return item;
    }

    /** They turn to whoever is close, and back when nobody is. */
    private static void lookAround(Mannequin body, Location place) {
        Location eyes = body.getEyeLocation();
        Player nearest = place.getNearbyPlayers(NOTICES).stream().min(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(place))).orElse(null);
        Location look = nearest == null ? place : eyes.clone().setDirection(nearest.getEyeLocation().toVector().subtract(eyes.toVector()));
        body.setRotation(look.getYaw(), look.getPitch());
        body.setBodyYaw(look.getYaw());
    }

    // ---------------------------------------------------------------- New players

    /** A short trail that starts at the player, so that they can follow it from anywhere. */
    private static void showTheWay(Player player, Location guide) {
        if (!player.getWorld().equals(guide.getWorld())) return;
        Location at = player.getLocation().add(0, 0.5, 0);
        Vector way = guide.clone().add(0, 0.5, 0).subtract(at).toVector();
        double distance = way.length();
        if (distance < NOTICES / 2) return;
        way.normalize();
        for (double gone = 1.5; gone < Math.min(distance, TRAIL_LENGTH); gone += TRAIL_STEP) {
            player.spawnParticle(Particle.HAPPY_VILLAGER, at.clone().add(way.clone().multiply(gone)), 1, 0, 0, 0, 0);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player.getPersistentDataContainer().has(TALKED) || !gameManager.getRunsOf(player).isEmpty()) return;
        newcomers.add(player.getUniqueId());
        Character first = characters.get(Guide.GUIDE);
        if (first != null) player.showEntity(plugin, first.sign());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        newcomers.remove(event.getPlayer().getUniqueId());
        lastClick.remove(event.getPlayer().getUniqueId());
    }

    // ---------------------------------------------------------------- Talking

    private Guide guideOf(Entity entity) {
        return characters.entrySet().stream().filter(character -> character.getValue().body().equals(entity)).map(Map.Entry::getKey).findFirst().orElse(null);
    }

    private void talk(Player player, Guide guide) {
        if (guide == Guide.GUIDE) {
            player.getPersistentDataContainer().set(TALKED, PersistentDataType.BOOLEAN, true);
            if (newcomers.remove(player.getUniqueId())) player.hideEntity(plugin, characters.get(guide).sign());
        }
        window.open(player, guide);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(PlayerInteractEntityEvent event) {
        Guide guide = guideOf(event.getRightClicked());
        if (guide == null) return;
        event.setCancelled(true);
        lastClick.put(event.getPlayer().getUniqueId(), Bukkit.getCurrentTick());
        if (event.getHand() == EquipmentSlot.HAND) talk(event.getPlayer(), guide);
    }

    /** Players try both buttons. */
    @EventHandler(ignoreCancelled = true)
    public void onHit(PrePlayerAttackEntityEvent event) {
        Guide guide = guideOf(event.getAttacked());
        if (guide == null) return;
        event.setCancelled(true);
        talk(event.getPlayer(), guide);
    }

    /** Or the role menu would open on top, because new players have that item in their hand. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseItem(PlayerInteractEvent event) {
        Integer clicked = lastClick.get(event.getPlayer().getUniqueId());
        if (clicked == null || Bukkit.getCurrentTick() - clicked > TICKS_OF_ONE_CLICK || !event.getAction().isRightClick()) return;
        event.setUseItemInHand(Event.Result.DENY);
        event.setUseInteractedBlock(Event.Result.DENY);
    }

    // ---------------------------------------------------------------- Commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            for (Guide guide : Guide.values()) sender.sendMessage(describe(guide));
            return true;
        }
        if (args.length != 2) return false; // Shows the usage message
        Guide guide = Guide.find(args[1]);
        if (guide == null) {
            sender.sendMessage("There's no guide called " + args[1] + ". Use /guide list to see them all.");
        } else if (args[0].equalsIgnoreCase("place")) {
            place(sender, guide);
        } else if (args[0].equalsIgnoreCase("remove")) {
            if (places.remove(guide) != null) save();
            removeCharacter(guide);
            sender.sendMessage(guide.title() + " isn't in the lobby anymore.");
        } else {
            return false;
        }
        return true;
    }

    private void place(CommandSender sender, Guide guide) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can do that, because the guide comes to where you stand.");
            return;
        }
        if (!player.getWorld().equals(lobby())) {
            player.sendMessage("Guides can only be in the lobby. Use /lobby to go there.");
            return;
        }
        Location place = player.getLocation();
        place.setPitch(0);
        places.put(guide, place);
        save();
        removeCharacter(guide);
        characters.put(guide, create(guide, place));
        player.sendMessage(Component.text(guide.title() + " stands here now, and looks the way you do. Take a step back to see them.", NamedTextColor.GREEN));
    }

    private Component describe(Guide guide) {
        Location place = places.get(guide);
        return Component.text(guide.key(), NamedTextColor.GOLD).append(Component.text(" (" + guide.topic() + "): "
            + (place == null ? "not placed yet" : place.getBlockX() + " " + place.getBlockY() + " " + place.getBlockZ()), NamedTextColor.GRAY));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        Stream<String> options = args.length == 1 ? Stream.of("place", "remove", "list")
            : args.length == 2 && !args[0].equalsIgnoreCase("list") ? Arrays.stream(Guide.values()).map(Guide::key) : Stream.empty();
        return options.filter(option -> option.startsWith(args[args.length - 1].toLowerCase())).toList();
    }
}
