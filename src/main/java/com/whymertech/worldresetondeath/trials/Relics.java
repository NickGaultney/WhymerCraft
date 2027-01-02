package com.whymertech.worldresetondeath.trials;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Allay;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Lore;
import com.whymertech.worldresetondeath.MenuIcon;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.building.LentItems;

/**
 * Who has which relic, the vault they come from, and the pouch for charms. What counts is who the record says has it.
 * The items are only made from that, so a lost one comes back, and a copy disappears.
 */
public final class Relics implements Listener, TabExecutor {

    private static final NamespacedKey POUCH = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "charm_pouch");
    private static final NamespacedKey ARROW = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "endless_arrow");
    private static final NamespacedKey BOUND = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "bound");
    public static final int MOST_RELICS = 20;
    /** Blocks that hold or use up an item without opening anything. */
    private static final Set<Material> TAKES_ITEMS = Set.of(Material.DECORATED_POT, Material.CHISELED_BOOKSHELF, Material.CAMPFIRE, Material.SOUL_CAMPFIRE, Material.COMPOSTER);

    private static final int ROWS = 6;
    private static final int TAKE_ALL_SLOT = 49;
    private static final double VAULT_DISTANCE = 12;
    /** How long winners can take the new one right where they are. */
    private static final long OFFER_MILLIS = 60_000;

    private enum MenuType { VAULT, POUCH }

    private record Menu(MenuType type, List<Relic> relics) implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null; // Only used to recognise the menu
        }
    }

    private final GameManager gameManager;
    private final TrialRecord record;
    private Relic offered;
    private Set<UUID> offeredTo = Set.of();
    private long offeredUntil;

    Relics(GameManager gameManager, TrialRecord record) {
        this.gameManager = gameManager;
        this.record = record;
    }

    void start(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
    }

    private void everySecond() {
        for (Player player : Bukkit.getOnlinePlayers()) check(player);
    }

    // ---------------------------------------------------------------- Who has what

    /** Whether someone can have relics right now. Dead players lose theirs, and between runs nobody has any. */
    private boolean canHold(Player player) {
        return gameManager.isWorldReady() && record.isAvailable() && gameManager.playerHasJoined(player) && !gameManager.isDead(player);
    }

    public boolean has(Player player, Relic relic) {
        return player.getUniqueId().equals(record.holder(relic)) && canHold(player);
    }

    /** Whether someone has it in their hand. */
    public boolean isHolding(Player player, Relic relic) {
        return isUsable(player, player.getInventory().getItemInMainHand(), relic);
    }

    /** Whether someone has it on. */
    public boolean isWearing(Player player, Relic relic) {
        return Arrays.stream(player.getInventory().getArmorContents()).anyMatch(item -> isUsable(player, item, relic));
    }

    /** Whether this item is that relic, either their own or one they borrow for a trial. */
    public boolean isUsable(Player player, ItemStack item, Relic relic) {
        return Relic.of(item) == relic && (LentItems.isLent(item) ? gameManager.isFighting(player) : has(player, relic));
    }

    private List<Relic> heldBy(Player player) {
        return record.relics().stream().filter(relic -> player.getUniqueId().equals(record.holder(relic))).toList();
    }

    /** Whether someone else really has it. Others can take it from players who are dead or not online. */
    private boolean isTaken(Player player, Relic relic) {
        UUID holder = record.holder(relic);
        if (holder == null || holder.equals(player.getUniqueId())) return false;
        Player other = Bukkit.getPlayer(holder);
        return other != null && canHold(other);
    }

    private int cleared() {
        return gameManager.getClearedObjectives().size();
    }

    // ---------------------------------------------------------------- Taking and returning

    /** Lets the winners of a trial take their relic right where they are. With one player, they just get it. */
    void win(Relic relic, List<Player> winners) {
        record.addRelic(relic);
        offered = relic;
        offeredTo = new HashSet<>(winners.stream().map(Player::getUniqueId).toList());
        offeredUntil = System.currentTimeMillis() + OFFER_MILLIS;
        if (winners.size() == 1) {
            take(winners.getFirst(), relic);
            return;
        }
        for (Player winner : winners) {
            winner.sendMessage(Component.text("Who gets the " + relic.title() + "? ", NamedTextColor.GOLD)
                .append(Component.text("[I'll take it]", NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand("/relics take")))
                .append(Component.text(" Or get it from the vault at spawn later.", NamedTextColor.GRAY)));
        }
    }

    private void takeOffered(Player player) {
        if (offered == null || System.currentTimeMillis() > offeredUntil || !offeredTo.contains(player.getUniqueId())) {
            player.sendMessage("You can take relics from the vault at spawn.");
            return;
        }
        take(player, offered);
    }

    /** Returns whether that worked. */
    private boolean take(Player player, Relic relic) {
        if (!canHold(player) || !record.relics().contains(relic) || has(player, relic)) return false;
        if (isTaken(player, relic)) {
            player.sendMessage(Component.text(holderName(relic) + " has the " + relic.title() + ".", NamedTextColor.RED));
            return false;
        }
        int limit = gameManager.getRelicLimit();
        List<Relic> wonNow = record.wonNow();
        if (limit > 0 && !wonNow.contains(relic) && heldBy(player).stream().filter(held -> !wonNow.contains(held)).count() >= limit) {
            player.sendMessage(Component.text("You can only bring " + limit + (limit == 1 ? " relic" : " relics") + " in this run. Return one first.", NamedTextColor.RED));
            return false;
        }
        if (relic.kind() != Relic.Kind.CHARM && player.getInventory().firstEmpty() < 0) {
            player.sendMessage(Component.text("Make some room in your inventory for the " + relic.title() + " first.", NamedTextColor.RED));
            return false;
        }
        record.setHolder(relic, player.getUniqueId());
        record.setTakenOut(relic, false);
        check(player);
        player.playSound(player.getLocation(), Sound.BLOCK_VAULT_EJECT_ITEM, 1, 1);
        player.sendMessage(Component.text("You have the " + relic.title() + " now. ", NamedTextColor.GREEN).append(Component.text(relic.description(), NamedTextColor.GRAY)));
        return true;
    }

    private void giveBack(Player player, Relic relic) {
        if (!has(player, relic)) return;
        record.setHolder(relic, null);
        check(player);
        player.playSound(player.getLocation(), Sound.BLOCK_VAULT_INSERT_ITEM, 1, 1);
    }

    // ---------------------------------------------------------------- The items

    /** Makes sure that someone has exactly the items that the record says they have. */
    void check(Player player) {
        boolean mayHold = canHold(player);
        if (!mayHold && gameManager.isWorldReady() && record.isAvailable()) {
            heldBy(player).forEach(relic -> record.setHolder(relic, null));
        }
        List<Relic> held = mayHold ? heldBy(player) : List.of();
        List<Relic> out = held.isEmpty() ? List.of() : record.takenOut();
        Set<Relic> missing = EnumSet.noneOf(Relic.class);
        held.stream().filter(relic -> relic.kind() != Relic.Kind.CHARM || out.contains(relic)).forEach(missing::add);
        boolean needsPouch = held.stream().anyMatch(relic -> relic.kind() == Relic.Kind.CHARM);

        ItemStack cursor = player.getItemOnCursor();
        if (isOwned(cursor) && !missing.remove(Relic.of(cursor))) player.setItemOnCursor(null);
        if (isPouch(cursor)) {
            if (!needsPouch) player.setItemOnCursor(null);
            needsPouch = false;
        }
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (isPouch(item)) {
                if (!needsPouch) inventory.setItem(slot, null);
                needsPouch = false;
            }
            if (!isOwned(item)) continue;
            Relic relic = Relic.of(item);
            if (relic == null || !missing.remove(relic)) inventory.setItem(slot, null);
            else if (!Relic.isUpToDate(item, cleared()) || item.getAmount() != 1) inventory.setItem(slot, relic.create(cleared()));
        }
        // Without any room, they come when there is some
        for (Relic relic : missing) inventory.addItem(relic.create(cleared()));
        if (needsPouch) inventory.addItem(createPouch());
        checkArrow(player);
    }

    private static boolean isOwned(ItemStack item) {
        return Relic.isRelic(item) && !LentItems.isLent(item);
    }

    private static ItemStack createPouch() {
        ItemStack pouch = new ItemStack(Material.RABBIT_HIDE);
        pouch.editMeta(meta -> {
            meta.displayName(Component.text("Charm Pouch", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
            meta.setLore(Lore.wrap(ChatColor.GRAY, "", "Right-click to open it. Charms that always work do so from in here."));
            meta.setItemModel(NamespacedKey.minecraft("bundle"));
            meta.setMaxStackSize(1);
            meta.getPersistentDataContainer().set(POUCH, PersistentDataType.BOOLEAN, true);
        });
        return pouch;
    }

    private static boolean isPouch(ItemStack item) {
        return item != null && !item.isEmpty() && item.getPersistentDataContainer().has(POUCH);
    }

    /** The one arrow that the endless bow needs, or the game wouldn't let them shoot. */
    private static ItemStack createArrow() {
        ItemStack arrow = new ItemStack(Material.ARROW);
        arrow.editMeta(meta -> {
            meta.displayName(Component.text("Endless Arrow", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
            meta.setLore(Lore.wrap(ChatColor.GRAY, "", "Belongs to the Endless Bow."));
            meta.setMaxStackSize(1);
            meta.getPersistentDataContainer().set(ARROW, PersistentDataType.BOOLEAN, true);
        });
        return arrow;
    }

    private static boolean isArrow(ItemStack item) {
        return item != null && !item.isEmpty() && item.getPersistentDataContainer().has(ARROW);
    }

    private void checkArrow(Player player) {
        PlayerInventory inventory = player.getInventory();
        boolean needed = Arrays.stream(inventory.getContents()).anyMatch(item -> isUsable(player, item, Relic.ENDLESS_BOW));
        if (isArrow(player.getItemOnCursor())) {
            if (needed) return;
            player.setItemOnCursor(null);
        }
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (!isArrow(inventory.getItem(slot))) continue;
            if (!needed) inventory.setItem(slot, null);
            needed = false;
        }
        if (needed) inventory.addItem(createArrow());
    }

    /** Whether this has to stay with the player who has it. */
    static boolean isBound(ItemStack item) {
        return Relic.isRelic(item) || isPouch(item) || isArrow(item) || item != null && !item.isEmpty() && item.getPersistentDataContainer().has(BOUND);
    }

    /** Makes something else stay with whoever has it too. */
    static ItemStack bind(ItemStack item) {
        item.editMeta(meta -> meta.getPersistentDataContainer().set(BOUND, PersistentDataType.BOOLEAN, true));
        return item;
    }

    // ---------------------------------------------------------------- Keeping them with their player

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        check(event.getPlayer());
    }

    /** They don't have them anymore, so nothing should fall on the ground either. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(Relics::isBound);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (!isBound(event.getItemDrop().getItemStack())) return;
        event.setCancelled(true);
        event.getPlayer().sendActionBar(Component.text(LentItems.isLent(event.getItemDrop().getItemStack()) ? "That's only borrowed" : "Relics stay with you. Return them to the vault at spawn", NamedTextColor.RED));
    }

    private static boolean isBundle(ItemStack item) {
        return item != null && Tag.ITEMS_BUNDLES.isTagged(item.getType());
    }

    /** Nothing but the player's own slots, so not the crafting grid either. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMove(InventoryClickEvent event) {
        InventoryView view = event.getView();
        if (view.getTopInventory().getHolder(false) instanceof Menu) return;
        boolean onTop = event.getRawSlot() >= 0 && event.getRawSlot() < view.getTopInventory().getSize();
        boolean moves;
        if (onTop) {
            ItemStack swapped = event.getClick() == ClickType.NUMBER_KEY ? event.getWhoClicked().getInventory().getItem(event.getHotbarButton())
                : event.getClick() == ClickType.SWAP_OFFHAND ? event.getWhoClicked().getInventory().getItemInOffHand() : null;
            moves = isBound(event.getCursor()) || isBound(swapped);
        } else if (isBundle(event.getCurrentItem()) && isBound(event.getCursor()) || isBundle(event.getCursor()) && isBound(event.getCurrentItem())) {
            moves = true;
        } else {
            moves = event.isShiftClick() && isBound(event.getCurrentItem()) && view.getTopInventory().getType() != InventoryType.CRAFTING;
        }
        if (moves) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        int top = event.getView().getTopInventory().getSize();
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu) event.setCancelled(true);
        else if (isBound(event.getOldCursor()) && event.getRawSlots().stream().anyMatch(slot -> slot < top)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onGiveToEntity(PlayerInteractEntityEvent event) {
        boolean takesItems = event.getRightClicked() instanceof ItemFrame || event.getRightClicked() instanceof ArmorStand || event.getRightClicked() instanceof Allay;
        if (takesItems && isBound(event.getPlayer().getInventory().getItem(event.getHand()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (isBound(event.getPlayerItem())) event.setCancelled(true);
    }

    private static boolean hasBoundInHotbar(Player player) {
        for (int slot = 0; slot < 9; slot++) {
            if (isBound(player.getInventory().getItem(slot))) return true;
        }
        return false;
    }

    /** For example borrowed berries. What grows from them wouldn't be borrowed anymore. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (isBound(event.getItemInHand())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        boolean onShelf = event.getAction() == Action.RIGHT_CLICK_BLOCK && block.getType().name().endsWith("_SHELF");
        // With redstone, a shelf takes a part of the hotbar
        if (onShelf && hasBoundInHotbar(event.getPlayer())) event.setCancelled(true);
        if (!isBound(event.getItem())) return;
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && TAKES_ITEMS.contains(block.getType())) {
            event.setCancelled(true);
        } else if (isPouch(event.getItem()) && event.getAction().isRightClick()) {
            event.setCancelled(true);
            openPouch(event.getPlayer());
        }
    }

    // ---------------------------------------------------------------- The vault and the pouch

    private boolean isAtVault(Player player) {
        Location spawn = gameManager.getGameSpawnLocation();
        return player.getWorld().equals(spawn.getWorld()) && player.getLocation().distance(spawn) <= VAULT_DISTANCE;
    }

    /** Anyone can look from anywhere, but taking and returning only works at spawn. */
    void openVault(Player player) {
        if (!gameManager.isWorldReady() || !record.isAvailable()) {
            player.sendMessage("There's no world right now.");
            return;
        }
        List<Relic> relics = record.relics();
        if (relics.isEmpty()) {
            player.sendMessage(Component.text("There are no relics in this world yet. Win one in a trial, with /trials.", NamedTextColor.YELLOW));
            return;
        }
        boolean here = canHold(player) && isAtVault(player);
        Inventory menu = Bukkit.createInventory(new Menu(MenuType.VAULT, relics), ROWS * 9, Component.text("Relics of this world", NamedTextColor.DARK_AQUA));
        for (int i = 0; i < relics.size(); i++) {
            Relic relic = relics.get(i);
            String state = has(player, relic) ? ChatColor.GREEN + "You have it" : isTaken(player, relic) ? ChatColor.RED + holderName(relic) + " has it" : ChatColor.YELLOW + "Nobody has it";
            List<String> lore = Lore.wrap(ChatColor.GRAY, "", relic.description());
            lore.add(state);
            if (here && !isTaken(player, relic)) lore.add(ChatColor.YELLOW + (has(player, relic) ? "Click to return it" : "Click to take it"));
            menu.setItem(i, MenuIcon.create(relic.material(), ChatColor.AQUA + relic.title(), lore));
        }
        int limit = gameManager.getRelicLimit();
        if (!here) menu.setItem(TAKE_ALL_SLOT, MenuIcon.create(Material.COMPASS, ChatColor.YELLOW + "The vault is at spawn", Lore.wrap(ChatColor.GRAY, "", "Go there to take or return relics.")));
        else menu.setItem(TAKE_ALL_SLOT, MenuIcon.create(Material.CHEST, ChatColor.GREEN + "Take everything nobody has", Lore.wrap(ChatColor.GRAY, "", limit == 0 ? "You can have as many as you want." : "Everyone can bring " + limit + " in this run.")));
        player.openInventory(menu);
    }

    void openPouch(Player player) {
        List<Relic> charms = canHold(player) ? heldBy(player).stream().filter(relic -> relic.kind() == Relic.Kind.CHARM).toList() : List.of();
        if (charms.isEmpty()) {
            player.sendMessage("You don't have any charms.");
            return;
        }
        List<Relic> out = record.takenOut();
        Inventory menu = Bukkit.createInventory(new Menu(MenuType.POUCH, charms), (charms.size() + 8) / 9 * 9, Component.text("Charm Pouch", NamedTextColor.DARK_AQUA));
        for (int i = 0; i < charms.size(); i++) {
            Relic charm = charms.get(i);
            List<String> lore = Lore.wrap(ChatColor.GRAY, "", charm.description());
            lore.add(ChatColor.YELLOW + (out.contains(charm) ? "Click to put it back" : "Click to take it out"));
            menu.setItem(i, MenuIcon.create(charm.material(), (out.contains(charm) ? ChatColor.DARK_GRAY : ChatColor.AQUA) + charm.title(), lore));
        }
        player.openInventory(menu);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Menu(MenuType type, List<Relic> relics))) return;
        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();
        Relic relic = slot >= 0 && slot < relics.size() ? relics.get(slot) : null;
        if (type == MenuType.POUCH) {
            if (relic == null || !has(player, relic)) return;
            record.setTakenOut(relic, !record.takenOut().contains(relic));
            check(player);
            openPouch(player);
            return;
        }
        if (relic == null && slot != TAKE_ALL_SLOT) return;
        if (!canHold(player) || !isAtVault(player)) {
            player.sendActionBar(Component.text("You can only take and return relics at spawn", NamedTextColor.RED));
            return;
        }
        if (gameManager.isFighting(player)) return;
        if (relic == null) {
            for (Relic free : relics) {
                if (!has(player, free) && !isTaken(player, free) && !take(player, free)) break;
            }
        } else if (has(player, relic)) giveBack(player, relic);
        else take(player, relic);
        openVault(player);
    }

    private String holderName(Relic relic) {
        UUID holder = Objects.requireNonNull(record.holder(relic));
        Player player = Bukkit.getPlayer(holder);
        return player != null ? player.getName() : "Someone";
    }

    // ---------------------------------------------------------------- Commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("relics") && args.length > 0 && args[0].equalsIgnoreCase("limit")) return changeLimit(sender, args);
        if (!(sender instanceof Player player)) sender.sendMessage("Only players can use this command.");
        else if (command.getName().equals("pouch")) openPouch(player);
        else if (args.length == 0) openVault(player);
        else if (args[0].equalsIgnoreCase("take")) takeOffered(player);
        else return false; // Shows the usage message
        return true;
    }

    private boolean changeLimit(CommandSender sender, String[] args) {
        if (args.length == 1) {
            sender.sendMessage("Relics that each player can bring into a run: " + (gameManager.getRelicLimit() == 0 ? "no limit" : gameManager.getRelicLimit()));
            return true;
        }
        if (!sender.isOp()) {
            sender.sendMessage("You do not have permission to use this command.");
            return true;
        }
        int limit;
        try {
            limit = args[1].equalsIgnoreCase("off") ? 0 : Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            return false;
        }
        if (limit < 0 || limit > MOST_RELICS) return false;
        boolean now = gameManager.setRelicLimit(limit);
        Bukkit.broadcast(Component.text((limit == 0 ? "Players can bring all their relics" : "Each player can bring " + limit + (limit == 1 ? " relic" : " relics"))
            + (now ? " into this run." : " from the next run on."), NamedTextColor.GOLD));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equals("relics")) return List.of();
        List<String> options = args.length == 1 ? List.of("take", "limit") : args.length == 2 && args[0].equalsIgnoreCase("limit") ? List.of("off", "3", "5") : List.of();
        return options.stream().filter(option -> option.startsWith(args[args.length - 1].toLowerCase())).toList();
    }
}
