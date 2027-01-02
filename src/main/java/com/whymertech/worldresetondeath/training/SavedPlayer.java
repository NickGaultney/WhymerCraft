package com.whymertech.worldresetondeath.training;

import com.google.common.io.BaseEncoding;
import com.whymertech.worldresetondeath.GameManager;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

/**
 * Everything that a player has and is, in a file, for as long as they practice. Whatever happens in the meantime, the
 * file is what they get back.
 */
final class SavedPlayer {

    private final YamlConfiguration data;

    private SavedPlayer(YamlConfiguration data) {
        this.data = data;
    }

    /** @throws IOException if it can't be written, or if reading it again gives something else */
    static SavedPlayer save(Player player, File file, GameManager gameManager) throws IOException {
        YamlConfiguration data = new YamlConfiguration();
        data.set("name", player.getName());
        data.set("run", gameManager.getRunId());
        data.set("joined", gameManager.playerHasJoined(player));
        data.set("gameMode", player.getGameMode().name());

        Location location = player.getLocation();
        data.set("world", location.getWorld().getName());
        data.set("location", List.of(location.getX(), location.getY(), location.getZ(), (double) location.getYaw(), (double) location.getPitch()));

        data.set("inventory", encode(player.getInventory().getContents()));
        data.set("enderChest", encode(player.getEnderChest().getContents()));
        data.set("heldSlot", player.getInventory().getHeldItemSlot());

        AttributeInstance health = player.getAttribute(Attribute.MAX_HEALTH);
        data.set("maxHealth", health.getBaseValue());
        data.set("healthModifiers", health.getModifiers().stream()
            .map(modifier -> Map.of("key", modifier.getKey().toString(), "amount", modifier.getAmount(), "operation", modifier.getOperation().name())).toList());
        data.set("health", player.getHealth());
        data.set("absorption", player.getAbsorptionAmount());
        data.set("food", player.getFoodLevel());
        data.set("saturation", player.getSaturation());
        data.set("exhaustion", player.getExhaustion());
        data.set("air", player.getRemainingAir());
        data.set("fire", player.getFireTicks());

        data.set("level", player.getLevel());
        data.set("exp", player.getExp());
        data.set("totalExperience", player.getTotalExperience());
        data.set("effects", new ArrayList<>(player.getActivePotionEffects()));
        data.set("invulnerable", player.isInvulnerable());
        data.set("allowFlight", player.getAllowFlight());
        data.set("flying", player.isFlying());
        // Statistics that we count ourselves, what the last meal was and so on
        data.set("pluginData", BaseEncoding.base64().encode(player.getPersistentDataContainer().serializeToBytes()));

        // First next to it, so that there's never half a file
        Path target = file.toPath();
        Path unfinished = target.resolveSibling(target.getFileName() + ".new");
        Files.createDirectories(target.getParent());
        data.save(unfinished.toFile());
        SavedPlayer saved = load(unfinished.toFile());
        if (!Arrays.equals(decode(saved.data.getString("inventory")), filled(player.getInventory().getContents()))
            || !Arrays.equals(decode(saved.data.getString("enderChest")), filled(player.getEnderChest().getContents()))) {
            throw new IOException("It doesn't have the same items in it");
        }
        Files.move(unfinished, target, StandardCopyOption.REPLACE_EXISTING);
        return saved;
    }

    static SavedPlayer load(File file) throws IOException {
        YamlConfiguration data = new YamlConfiguration();
        try {
            data.load(file);
        } catch (InvalidConfigurationException e) {
            throw new IOException(e);
        }
        if (!data.contains("inventory") || !data.contains("enderChest")) throw new IOException("There are no items in it");
        return new SavedPlayer(data);
    }

    private static String encode(ItemStack[] items) {
        return BaseEncoding.base64().encode(ItemStack.serializeItemsAsBytes(items));
    }

    private static ItemStack[] decode(String text) {
        return filled(ItemStack.deserializeItemsFromBytes(BaseEncoding.base64().decode(text)));
    }

    /** Empty slots can be null or air. */
    private static ItemStack[] filled(ItemStack[] items) {
        return Arrays.stream(items).map(item -> item == null ? ItemStack.empty() : item).toArray(ItemStack[]::new);
    }

    /** Whether this is from a run that has ended. Then nobody keeps what they had in it. */
    boolean isFromOldRun(GameManager gameManager) {
        return data.getBoolean("joined") && data.getInt("run") != gameManager.getRunId();
    }

    /** Gives everything back but their place. What they have now is gone. */
    void giveBack(Player player) {
        player.getInventory().setContents(decode(data.getString("inventory")));
        player.getEnderChest().setContents(decode(data.getString("enderChest")));
        player.setItemOnCursor(null);
        player.getInventory().setHeldItemSlot(data.getInt("heldSlot"));

        try {
            player.getPersistentDataContainer().readFromBytes(BaseEncoding.base64().decode(data.getString("pluginData", "")), true);
        } catch (IOException e) {
            Bukkit.getLogger().warning("Couldn't give " + player.getName() + " their statistics back: " + e.getMessage());
        }

        player.getActivePotionEffects().forEach(effect -> player.removePotionEffect(effect.getType()));
        AttributeInstance health = player.getAttribute(Attribute.MAX_HEALTH);
        health.getModifiers().forEach(health::removeModifier);
        health.setBaseValue(data.getDouble("maxHealth", 20));
        for (Map<?, ?> modifier : data.getMapList("healthModifiers")) addModifier(health, modifier);
        for (Object effect : data.getList("effects", List.of())) {
            if (effect instanceof PotionEffect potion) player.addPotionEffect(potion);
        }
        player.setHealth(Math.clamp(data.getDouble("health", 20), 0.5, health.getValue()));
        player.setAbsorptionAmount(Math.min(data.getDouble("absorption"), player.getAttribute(Attribute.MAX_ABSORPTION).getValue()));
        player.setFoodLevel(data.getInt("food", 20));
        player.setSaturation((float) data.getDouble("saturation"));
        player.setExhaustion((float) data.getDouble("exhaustion"));
        player.setRemainingAir(data.getInt("air", player.getMaximumAir()));
        player.setFireTicks(data.getInt("fire"));
        player.setFreezeTicks(0);
        player.setFallDistance(0);

        player.setTotalExperience(data.getInt("totalExperience"));
        player.setLevel(data.getInt("level"));
        player.setExp((float) data.getDouble("exp"));
        player.setGameMode(GameMode.valueOf(data.getString("gameMode", "ADVENTURE")));
        player.setInvulnerable(data.getBoolean("invulnerable"));
        player.setAllowFlight(data.getBoolean("allowFlight"));
        if (player.getAllowFlight()) player.setFlying(data.getBoolean("flying"));
    }

    private static void addModifier(AttributeInstance health, Map<?, ?> saved) {
        NamespacedKey key = NamespacedKey.fromString(String.valueOf(saved.get("key")));
        if (key == null || !(saved.get("amount") instanceof Number amount)) return;
        health.addTransientModifier(new AttributeModifier(key, amount.doubleValue(), AttributeModifier.Operation.valueOf(String.valueOf(saved.get("operation")))));
    }

    /** Where they were, or the lobby if that world isn't there anymore. */
    Location location() {
        World world = Bukkit.getWorld(data.getString("world", ""));
        List<Double> place = data.getDoubleList("location");
        if (world == null || place.size() != 5) return GameManager.getLobbySpawnLocation();
        return new Location(world, place.get(0), place.get(1), place.get(2), place.get(3).floatValue(), place.get(4).floatValue());
    }
}
