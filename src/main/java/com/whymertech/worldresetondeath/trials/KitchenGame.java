package com.whymertech.worldresetondeath.trials;

import org.bukkit.entity.Mob;
import org.bukkit.entity.EntityType;
import java.util.Set;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BlockVector;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;

/** Cooking for customers who don't like to wait. Everything works by clicking on it, without any menus. */
final class KitchenGame extends TrialGame {

    private enum Food {
        WHEAT("Wheat", Material.WHEAT), BEEF("Raw Beef", Material.BEEF), POTATO("Potato", Material.POTATO), BERRIES("Berries", Material.SWEET_BERRIES),
        SUGAR("Sugar", Material.SUGAR), FIREWOOD("Firewood", Material.STICK),
        STEAK("Steak", Material.COOKED_BEEF), BAKED_POTATO("Baked Potato", Material.BAKED_POTATO), BREAD("Bread", Material.BREAD),
        PIE("Berry Pie", Material.PUMPKIN_PIE), SANDWICH("Steak Sandwich", Material.RABBIT_STEW);

        private static final List<Food> DISHES = List.of(STEAK, BAKED_POTATO, BREAD, PIE, SANDWICH);
        private static final Map<Food, Food> COOKED = Map.of(BEEF, STEAK, POTATO, BAKED_POTATO);
        private static final Map<Food, Map<Food, Integer>> RECIPES = new LinkedHashMap<>();
        static {
            RECIPES.put(SANDWICH, Map.of(BREAD, 1, STEAK, 1));
            RECIPES.put(PIE, Map.of(BERRIES, 1, SUGAR, 1));
            RECIPES.put(BREAD, Map.of(WHEAT, 3));
        }

        private final String title;
        private final Material material;

        Food(String title, Material material) {
            this.title = title;
            this.material = material;
        }
    }

    private static final class Smoker {
        private final TextDisplay label;
        private Food cooking;
        private int secondsLeft;
        private int fuel = COOKED_PER_WOOD;

        private Smoker(TextDisplay label) {
            this.label = label;
        }
    }

    private static final class Customer {
        private final Villager villager;
        private final Food order;
        private int patience = PATIENCE;

        private Customer(Villager villager, Food order) {
            this.villager = villager;
            this.order = order;
        }
    }

    private static final NamespacedKey FOOD = new NamespacedKey(Plugin.PLUGIN_NAMESPACE, "kitchen_food");
    private static final int STACK = 16;
    private static final int SECONDS = 360;
    private static final int ORDERS = 12;
    private static final int ORDERS_PER_EXTRA_PLAYER = 4;
    private static final int MOST_ORDERS = 24;
    private static final int MOST_ANGRY = 4;
    private static final int PATIENCE = 50;
    private static final List<EntityType> ROBBERS = List.of(EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.PILLAGER);
    private static final int ROBBERIES = 2;
    private static final int SECONDS_TO_COOK = 6;
    private static final int COOKED_PER_WOOD = 4;
    private static final int SECONDS_BETWEEN_CUSTOMERS = 4;

    private static final Map<BlockVector, Food> SUPPLIES = Map.of(
        new BlockVector(-5, 1, -4), Food.WHEAT, new BlockVector(-3, 1, -4), Food.BEEF, new BlockVector(-1, 1, -4), Food.POTATO,
        new BlockVector(1, 1, -4), Food.BERRIES, new BlockVector(3, 1, -4), Food.SUGAR, new BlockVector(5, 1, -4), Food.FIREWOOD);
    private static final List<BlockVector> SMOKERS = List.of(new BlockVector(-3, 1, 4), new BlockVector(3, 1, 4));
    private static final BlockVector TABLE = new BlockVector(0, 1, 4);
    private static final int[][] SEATS = {{9, -4}, {-9, -4}, {9, 4}, {-9, 4}, {4, 9}, {-4, 9}};

    private final Map<Block, Smoker> smokers = new HashMap<>();
    /** One for each seat, or null. */
    private final Customer[] customers = new Customer[SEATS.length];
    private int needed;
    private int served;
    private int angry;
    private int secondsLeft;
    private int seconds;
    private int nextCustomer;
    private int robberies;
    private final Set<Mob> robbers = new HashSet<>();

    KitchenGame(Plugin plugin, GameManager gameManager, Trial trial, TrialPlace place, Outcome outcome) {
        super(plugin, gameManager, trial, place, outcome);
    }

    static Map<BlockVector, Material> kitchen() {
        Map<BlockVector, Material> blocks = new HashMap<>();
        SUPPLIES.forEach((spot, food) -> blocks.put(spot, food == Food.WHEAT ? Material.HAY_BLOCK : food == Food.FIREWOOD ? Material.OAK_LOG : Material.BARREL));
        SMOKERS.forEach(spot -> blocks.put(spot, Material.SMOKER));
        blocks.put(TABLE, Material.CRAFTING_TABLE);
        return blocks;
    }

    private Block at(BlockVector offset) {
        return place.center().getRelative(offset.getBlockX(), offset.getBlockY(), offset.getBlockZ());
    }

    private static Location above(Block block) {
        return block.getLocation().add(0.5, 1.3, 0.5);
    }

    @Override
    protected int slotsNeeded() {
        return 4;
    }

    @Override
    protected void onStart(List<Player> players) {
        smokers.clear();
        Arrays.fill(customers, null);
        needed = Math.min(MOST_ORDERS, ORDERS + ORDERS_PER_EXTRA_PLAYER * (players.size() - 1));
        served = 0;
        angry = 0;
        seconds = timeLimit(SECONDS);
        secondsLeft = seconds;
        robberies = 0;
        robbers.clear();
        nextCustomer = 1;
        SUPPLIES.forEach((spot, food) -> addLabel(above(at(spot)), food.title));
        SMOKERS.forEach(spot -> smokers.put(at(spot), new Smoker(addLabel(above(at(spot)), "Smoker"))));
        addLabel(above(at(TABLE)), "Kitchen table");
        tellFighters(Component.text("Right-click things to take, cook and put together what customers ask for, and then right-click the customer.", NamedTextColor.GOLD));
        tellFighters(Component.text("Smoker: steak and baked potato. Table: bread (3 wheat), berry pie (berries and sugar), steak sandwich (bread and steak).", NamedTextColor.GRAY));
        updateBar();
    }

    // ---------------------------------------------------------------- What players carry

    private static Food foodOf(ItemStack item) {
        if (item == null || item.isEmpty()) return null;
        String name = item.getPersistentDataContainer().get(FOOD, PersistentDataType.STRING);
        return name == null ? null : Food.valueOf(name);
    }

    private static int count(Player player, Food food) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (foodOf(item) == food) count += item.getAmount();
        }
        return count;
    }

    private static boolean take(Player player, Food food, int amount) {
        if (count(player, food) < amount) return false;
        int left = amount;
        for (ItemStack item : player.getInventory().getContents()) {
            if (left == 0 || foodOf(item) != food) continue;
            int taken = Math.min(left, item.getAmount());
            item.setAmount(item.getAmount() - taken);
            left -= taken;
        }
        return true;
    }

    /** Returns false if there's no room for it. */
    private boolean give(Player player, Food food, int amount) {
        boolean fits = false;
        for (ItemStack slot : player.getInventory().getStorageContents()) {
            fits |= slot == null || slot.isEmpty() || foodOf(slot) == food && slot.getAmount() + amount <= STACK;
        }
        if (!fits) {
            say(player, "You can't carry any more");
            return false;
        }
        ItemStack item = new ItemStack(food.material, amount);
        item.editMeta(meta -> {
            meta.displayName(Component.text(food.title, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            meta.setMaxStackSize(STACK);
            meta.getPersistentDataContainer().set(FOOD, PersistentDataType.STRING, food.name());
        });
        lend(player, item);
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.2f);
        return true;
    }

    private static void say(Player player, String message) {
        player.sendActionBar(Component.text(message, NamedTextColor.YELLOW));
    }

    // ---------------------------------------------------------------- The kitchen

    @Override
    boolean onClick(Player player, Block block) {
        for (Map.Entry<BlockVector, Food> supply : SUPPLIES.entrySet()) {
            if (!at(supply.getKey()).equals(block)) continue;
            give(player, supply.getValue(), supply.getValue() == Food.WHEAT ? 3 : 1);
            if (supply.getValue() == Food.FIREWOOD) world().playSound(block.getLocation(), Sound.BLOCK_WOOD_BREAK, 1, 1);
            return true;
        }
        Smoker smoker = smokers.get(block);
        if (smoker != null) {
            use(smoker, player);
            return true;
        }
        if (!at(TABLE).equals(block)) return false;
        putTogether(player);
        return true;
    }

    private void use(Smoker smoker, Player player) {
        if (smoker.cooking != null) {
            if (smoker.secondsLeft > 0) {
                say(player, smoker.cooking.title + " is done in " + smoker.secondsLeft + "s");
                return;
            }
            if (give(player, smoker.cooking, 1)) smoker.cooking = null;
            return;
        }
        Food held = foodOf(player.getInventory().getItemInMainHand());
        Food raw = held != null && Food.COOKED.containsKey(held) ? held : Food.COOKED.keySet().stream().filter(food -> count(player, food) > 0).findFirst().orElse(null);
        if (smoker.fuel == 0 && take(player, Food.FIREWOOD, 1)) {
            smoker.fuel = COOKED_PER_WOOD;
            world().playSound(smoker.label.getLocation(), Sound.ITEM_FIRECHARGE_USE, 0.6f, 1.2f);
            if (raw == null) return;
        }
        if (raw == null) say(player, "Bring raw beef or a potato");
        else if (smoker.fuel == 0) say(player, "It needs firewood");
        else {
            take(player, raw, 1);
            smoker.fuel--;
            smoker.cooking = Food.COOKED.get(raw);
            smoker.secondsLeft = SECONDS_TO_COOK;
            world().playSound(smoker.label.getLocation(), Sound.BLOCK_SMOKER_SMOKE, 1, 1);
        }
    }

    private void putTogether(Player player) {
        List<Food> possible = Food.RECIPES.entrySet().stream().filter(recipe -> recipe.getValue().entrySet().stream().allMatch(part -> count(player, part.getKey()) >= part.getValue())).map(Map.Entry::getKey).toList();
        if (possible.isEmpty()) {
            say(player, "Bring 3 wheat, berries and sugar, or bread and steak");
            return;
        }
        Food dish = possible.stream().filter(this::isOrdered).findFirst().orElse(possible.getLast());
        if (give(player, dish, 1)) Food.RECIPES.get(dish).forEach((part, amount) -> take(player, part, amount));
    }

    private boolean isOrdered(Food dish) {
        for (Customer customer : customers) {
            if (customer != null && customer.order == dish) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- Customers

    @Override
    boolean onClick(Player player, Entity entity) {
        for (int seat = 0; seat < customers.length; seat++) {
            Customer customer = customers[seat];
            if (customer == null || !customer.villager.equals(entity)) continue;
            if (!take(player, customer.order, 1)) {
                say(player, "I want " + customer.order.title + "!");
                return true;
            }
            served++;
            leave(seat);
            world().spawnParticle(Particle.HAPPY_VILLAGER, entity.getLocation().add(0, 1.5, 0), 15, 0.4, 0.4, 0.4);
            world().playSound(entity.getLocation(), Sound.ENTITY_VILLAGER_YES, 1, 1);
            if (served >= needed) win();
            else if (robberies < ROBBERIES && served >= needed * (robberies + 1) / (ROBBERIES + 1)) startRobbery();
            return true;
        }
        return super.onClick(player, entity);
    }

    private void startRobbery() {
        robberies++;
        for (int i = 0; i < scaled(ROBBERS.size()); i++) robbers.add(spawn(ROBBERS.get(i % ROBBERS.size()), findSpawn()));
        forEachFighter(player -> player.playSound(player.getLocation(), Sound.EVENT_RAID_HORN, 0.5f, 1.2f));
        tellFighters(Component.text("A robbery! The customers wait until it's over.", NamedTextColor.RED));
    }

    private void leave(int seat) {
        removeGuest(customers[seat].villager);
        customers[seat] = null;
        nextCustomer = Math.max(nextCustomer, SECONDS_BETWEEN_CUSTOMERS);
    }

    private void letIn() {
        List<Integer> free = new ArrayList<>();
        int waiting = 0;
        for (int seat = 0; seat < customers.length; seat++) {
            if (customers[seat] == null) free.add(seat);
            else waiting++;
        }
        if (waiting >= Math.min(customers.length, 2 + tookPart.size()) || served + waiting >= needed || --nextCustomer > 0) return;
        int seat = free.get(ThreadLocalRandom.current().nextInt(free.size()));
        Location location = place.center().getLocation().add(SEATS[seat][0] + 0.5, 1, SEATS[seat][1] + 0.5);
        location.setDirection(place.center().getLocation().add(0.5, 1, 0.5).subtract(location).toVector());
        Villager villager = addGuest(location, Villager.class, guest -> {
            guest.setAI(false);
            guest.setCustomNameVisible(true);
        });
        customers[seat] = new Customer(villager, Food.DISHES.get(ThreadLocalRandom.current().nextInt(Food.DISHES.size())));
        nextCustomer = SECONDS_BETWEEN_CUSTOMERS;
        world().playSound(location, Sound.BLOCK_BELL_USE, 1, 1.6f);
    }

    @Override
    protected void onSecond() {
        for (Map.Entry<Block, Smoker> entry : smokers.entrySet()) {
            Smoker smoker = entry.getValue();
            if (smoker.cooking != null && smoker.secondsLeft > 0 && --smoker.secondsLeft == 0) world().playSound(entry.getKey().getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1, 1.5f);
            String state = smoker.cooking == null ? smoker.fuel == 0 ? "Needs firewood" : "Smoker" : smoker.secondsLeft > 0 ? smoker.cooking.title + " in " + smoker.secondsLeft + "s" : smoker.cooking.title + " is done!";
            smoker.label.text(Component.text(state, smoker.cooking != null && smoker.secondsLeft == 0 ? NamedTextColor.GREEN : NamedTextColor.GOLD));
            if (smoker.cooking != null) world().spawnParticle(Particle.SMOKE, entry.getKey().getLocation().add(0.5, 1, 0.5), 5, 0.2, 0.1, 0.2, 0.01);
        }
        robbers.removeIf(robber -> !robber.isValid());
        boolean robbery = !robbers.isEmpty();
        for (int seat = 0; seat < customers.length; seat++) {
            Customer customer = customers[seat];
            if (customer == null) continue;
            if (!robbery && --customer.patience <= 0) {
                angry++;
                Location where = customer.villager.getLocation();
                world().playSound(where, Sound.ENTITY_VILLAGER_NO, 1.5f, 0.8f);
                leave(seat);
                world().spawnParticle(Particle.ANGRY_VILLAGER, where.clone().add(0, 1.5, 0), 10, 0.4, 0.4, 0.4);
                spawn(EntityType.VINDICATOR, where);
                tellFighters(Component.text("A customer lost their patience and grabbed an axe! " + angry + " of " + MOST_ANGRY, NamedTextColor.RED));
                continue;
            }
            NamedTextColor color = customer.patience > PATIENCE / 2 ? NamedTextColor.GREEN : customer.patience > PATIENCE / 5 ? NamedTextColor.YELLOW : NamedTextColor.RED;
            customer.villager.customName(Component.text(customer.order.title + " (" + customer.patience + "s)", color));
        }
        if (!robbery) letIn();
        if (angry >= MOST_ANGRY || --secondsLeft <= 0) {
            tellFighters(Component.text(angry >= MOST_ANGRY ? "Too many customers left angry." : "The kitchen is closed!", NamedTextColor.RED));
            lose();
            return;
        }
        updateBar();
    }

    private void updateBar() {
        updateBar(trial.title() + ": " + served + " of " + needed + " served, " + angry + " of " + MOST_ANGRY + " angry, " + time(secondsLeft) + " left", (double) secondsLeft / seconds);
    }
}
