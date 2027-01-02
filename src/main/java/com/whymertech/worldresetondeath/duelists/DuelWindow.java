package com.whymertech.worldresetondeath.duelists;

import java.util.ArrayList;
import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import com.whymertech.worldresetondeath.Lore;
import com.whymertech.worldresetondeath.MenuIcon;

/** What a duelist has to say: who they are, what there is to win, and what it costs to try. */
final class DuelWindow implements Listener {

    private static final int ROW = 9;
    private static final int DUELIST_SLOT = ROW + 1;
    private static final int PRIZE_SLOT = ROW + 2;
    private static final int POT_SLOT = ROW + 3;
    private static final int RULES_SLOT = ROW + 4;
    /** Every stake is right of the one before. */
    private static final int FIRST_STAKE_SLOT = ROW + 6;
    private static final double REACH = 8;

    private record Menu(Camp camp) implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null; // Only used to recognise the menu
        }
    }

    void open(Player player, Camp camp) {
        Duelist duelist = camp.duelist;
        Inventory menu = Bukkit.createInventory(new Menu(camp), 3 * ROW, Component.text(duelist.title() + ", " + camp.level.title(), NamedTextColor.DARK_RED));

        List<String> who = Lore.wrap(ChatColor.GRAY, "", duelist.style());
        who.addAll(Lore.wrap(ChatColor.AQUA, "", "Good match: " + duelist.match() + ". Any role can try."));
        menu.setItem(DUELIST_SLOT, MenuIcon.create(duelist.icon(), ChatColor.GOLD + duelist.title() + ", " + camp.level.title(), who));
        menu.setItem(PRIZE_SLOT, MenuIcon.create(duelist.prize().getType(), ChatColor.GREEN + "Prize: " + duelist.describePrize(),
            Lore.wrap(ChatColor.GRAY, "", "For the first one who wins, along with your stake and the pot.")));
        menu.setItem(POT_SLOT, MenuIcon.create(Material.DECORATED_POT, ChatColor.GREEN + "The pot",
            Lore.wrap(ChatColor.GRAY, "", camp.pot().isEmpty() ? "Empty. What others lose goes in here." : Camp.describe(camp.pot()))));
        List<String> rules = new ArrayList<>();
        for (String rule : List.of("One on one, in a ring of 32 blocks across", "One try for each player", "Leave the ring for 5 seconds and you've lost",
            "Nobody can place or break blocks in there", "No gliding", "After 5 minutes it's a draw, and you get your stake back", "Losing isn't a death")) {
            rules.addAll(Lore.wrap(ChatColor.GRAY, "- ", rule));
        }
        menu.setItem(RULES_SLOT, MenuIcon.create(Material.PAPER, ChatColor.WHITE + "The duel", rules));

        String whyNot = camp.whyNot(player);
        List<Stake> stakes = camp.level.stakes();
        for (int i = 0; i < stakes.size(); i++) {
            Stake stake = stakes.get(i);
            boolean has = stake.isCarriedBy(player.getInventory());
            List<String> lore = whyNot != null ? Lore.wrap(ChatColor.RED, "", whyNot)
                : has ? Lore.wrap(ChatColor.YELLOW, "", "Click to pay this and start the duel")
                : Lore.wrap(ChatColor.RED, "", "You don't have that with you");
            menu.setItem(FIRST_STAKE_SLOT + i, MenuIcon.create(stake.icon(), (whyNot == null && has ? ChatColor.YELLOW : ChatColor.GRAY) + "Stake: " + stake.title(), lore));
        }
        player.openInventory(menu);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Menu(Camp camp))) return;
        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        int index = event.getRawSlot() - FIRST_STAKE_SLOT;
        if (index < 0 || index >= camp.level.stakes().size()) return;
        Stake stake = camp.level.stakes().get(index);

        // Things may have changed since they opened it
        boolean isNear = player.getWorld().equals(camp.place.center().getWorld()) && player.getLocation().distance(camp.place.home()) <= REACH;
        if (!isNear || camp.whyNot(player) != null || !stake.isCarriedBy(player.getInventory())) {
            if (isNear) open(player, camp);
            else player.closeInventory();
            return;
        }
        player.closeInventory();
        camp.accept(player, stake);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu) event.setCancelled(true);
    }
}
