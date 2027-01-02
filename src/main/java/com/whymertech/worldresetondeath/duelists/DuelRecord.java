package com.whymertech.worldresetondeath.duelists;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/** Everything about duelists that has to be remembered for the length of a run. It's in the file of the world itself. */
final class DuelRecord {

    private static final String DUELS = "duels.";
    private static final String CAMPS = DUELS + "camps";
    private static final String OWED = DUELS + "owed";

    private final WorldKeeper worlds;

    DuelRecord(WorldKeeper worlds) {
        this.worlds = worlds;
    }

    private YamlConfiguration yaml() {
        return worlds.info().yaml();
    }

    private void set(String path, Object value) {
        yaml().set(path, value);
        worlds.saveInfo();
    }

    boolean isAvailable() {
        return worlds.info() != null;
    }

    boolean isThisRun() {
        return yaml().getInt(DUELS + "run", -1) == worlds.run();
    }

    /** Forgets what belongs to another run. Camps have to be gone by then. */
    void startRunIfNew() {
        if (isThisRun()) return;
        yaml().set("duels", null);
        set(DUELS + "run", worlds.run());
    }

    private Map<String, ConfigurationSection> sections(String path) {
        ConfigurationSection all = yaml().getConfigurationSection(path);
        return all == null ? Map.of() : all.getKeys(false).stream().collect(Collectors.toMap(Function.identity(), all::getConfigurationSection));
    }

    Map<String, ConfigurationSection> camps() {
        return sections(CAMPS);
    }

    /** @param camp null if it's gone */
    void setCamp(String id, ConfigurationSection camp) {
        set(CAMPS + "." + id, camp);
    }

    // ---------------------------------------------------------------- Stakes that go back

    /** Keeps a stake until its owner is there to take it. */
    void owe(UUID player, List<ItemStack> stake) {
        List<ItemStack> all = new ArrayList<>(owed(player));
        all.addAll(stake);
        set(OWED + "." + player, encode(all));
    }

    List<ItemStack> owed(UUID player) {
        return decode(yaml().getString(OWED + "." + player));
    }

    void setPaid(UUID player) {
        set(OWED + "." + player, null);
    }

    List<UUID> owners() {
        ConfigurationSection all = yaml().getConfigurationSection(OWED);
        return all == null ? List.of() : all.getKeys(false).stream().map(UUID::fromString).toList();
    }

    static String encode(List<ItemStack> items) {
        return items.isEmpty() ? null : Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(items));
    }

    static List<ItemStack> decode(String items) {
        return items == null ? List.of() : List.of(ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(items)));
    }
}
