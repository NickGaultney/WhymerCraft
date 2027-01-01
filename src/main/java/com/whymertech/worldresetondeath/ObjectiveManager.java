package com.whymertech.worldresetondeath;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Random;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import com.whymertech.worldresetondeath.trials.Relic;

public class ObjectiveManager implements Listener {

    public static final List<Material> OBJECTIVES = List.of(
        Material.RECOVERY_COMPASS,
        Material.DRAGON_BREATH,
        Material.NETHER_STAR,
        Material.TOTEM_OF_UNDYING,
        Material.DRAGON_EGG,
        Material.HEAVY_CORE
    );
    private static final String BOOK_TITLE = "Objective Material";

    private Plugin plugin;
    private Inventory globalInventory;
    private GameManager gameManager;
    private Stages stages;

    public ObjectiveManager(Plugin plugin, GameManager gameManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.globalInventory = Bukkit.createInventory(null, 27, "Objective Chest");
    }

    /** The chest that every ender chest opens. */
    public Inventory getGlobalInventory() {
        return globalInventory;
    }

    public void setStages(Stages stages) {
        this.stages = stages;
    }

    /** Empties the shared chest and puts the book for the current objective in it. */
    public void resetGlobalInventory() {
        this.globalInventory = Bukkit.createInventory(null, 27, "Objective Chest");
        giveObjectiveBook();
        saveChest();
    }

    /** Restores the shared chest after a restart, or starts a new one if there's nothing saved. */
    public void loadChest(String savedContents) {
        if (savedContents == null) {
            giveObjectiveBook();
            return;
        }
        ItemStack[] contents = ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(savedContents));
        globalInventory.setContents(contents);
    }

    public void saveChest() {
        byte[] contents = ItemStack.serializeItemsAsBytes(globalInventory.getContents());
        gameManager.saveChest(Base64.getEncoder().encodeToString(contents));
    }

    public void addToChest(ItemStack... items) {
        globalInventory.addItem(items);
        saveChest();
    }

    public void createSpecialEnderChest(Location location) {
        Block block = location.getBlock();
        // In a world that was played in before, players may have built something there
        while (block.getType() != Material.ENDER_CHEST && !block.isReplaceable() && !block.isEmpty() && block.getY() < block.getWorld().getMaxHeight() - 1) {
            block = block.getRelative(BlockFace.UP);
        }
        block.setType(Material.ENDER_CHEST);
    }

    @EventHandler
    public void onEnderChestOpen(PlayerInteractEvent  event) {
        // Check if the action is a right-click on a block
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            Block block = event.getClickedBlock();

            // Check if the block is an Ender Chest
            if (block != null && block.getType() == Material.ENDER_CHEST) {
                Player player = event.getPlayer();
                // Your custom logic here
                //player.sendMessage("You opened an Ender Chest!");

                // For example, cancel the default Ender Chest inventory
                event.setCancelled(true);
                player.openInventory(globalInventory);

                // Open your custom inventory here if needed
                // player.openInventory(customInventory);
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        checkForVictory(event.getInventory(), (Player) event.getWhoClicked());
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        checkForVictory(event.getInventory(), (Player) event.getWhoClicked());
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getInventory().equals(globalInventory)) {
            saveChest();
        }
    }

    private void checkForVictory(Inventory inventory, Player player) {
        if (!inventory.equals(globalInventory)) return;

        // These events fire before the item moves, so look at the chest once it has
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (gameManager.isResetting()) return;

            if (!hasObjective()) return;
            if (gameManager.isStaged()) {
                stages.clearObjective(player);
            } else {
                PlayerStats.countObjective(player);
                Bukkit.broadcastMessage("Victory is yours!");
                gameManager.resetGame("Won");
            }
        });
    }

    /** A relic doesn't count, whatever it's made of. */
    private boolean hasObjective() {
        for (ItemStack item : globalInventory.getContents()) {
            if (item != null && item.getType() == gameManager.getObjectiveMaterial() && !Relic.isRelic(item)) return true;
        }
        return false;
    }

    public Material selectRandomObjective() {
        return OBJECTIVES.get(new Random().nextInt(OBJECTIVES.size()));
    }

    /** Returns null if it isn't one of the objectives. */
    public Material getMaterialFromString(String s) {
        return OBJECTIVES.stream().filter(material -> material.getKey().toString().equals(s)).findFirst().orElse(null);
    }

    /** Shows a player what the run needs, in big text on screen and in chat. */
    public void showObjective(Player player) {
        // Waits a moment, so it isn't hidden by the loading screen
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || !GameManager.isGameWorld(player.getWorld())) return;

            Component item = Component.translatable(gameManager.getObjectiveMaterial().translationKey(), NamedTextColor.GOLD, TextDecoration.BOLD);
            int stage = gameManager.getClearedObjectives().size() + 1;
            String onScreen = gameManager.isStaged() ? "Stage " + stage + ": put it in an ender chest" : "Put it in an ender chest to win";
            String inChat = gameManager.isStaged() ? "Stage " + stage + ": put this in an ender chest: " : "To win: put this in an ender chest: ";
            player.showTitle(Title.title(item, Component.text(onScreen, NamedTextColor.YELLOW),
                Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(5), Duration.ofSeconds(1))));
            player.sendMessage(Component.text(inChat, NamedTextColor.YELLOW).append(item));
        }, 30);
    }

    private void giveObjectiveBook() {
        globalInventory.setItem(0, createObjectiveBook());
    }

    /** Swaps the book for one with the new objective, without touching anything players keep in the chest. */
    public void replaceObjectiveBook() {
        for (int slot = 0; slot < globalInventory.getSize(); slot++) {
            ItemStack item = globalInventory.getItem(slot);
            if (item != null && item.getItemMeta() instanceof BookMeta book && BOOK_TITLE.equals(book.getTitle())) {
                globalInventory.setItem(slot, createObjectiveBook());
                saveChest();
                return;
            }
        }
        globalInventory.addItem(createObjectiveBook()); // Someone took the old one out
        saveChest();
    }

    private ItemStack createObjectiveBook() {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta bookMeta = (BookMeta) book.getItemMeta();
        bookMeta.setTitle(BOOK_TITLE);
        bookMeta.setAuthor("Game Manager");
        bookMeta.addPage("The objective material is: " + gameManager.getObjectiveMaterial().name());
        book.setItemMeta(bookMeta);
        return book;
    }
}
