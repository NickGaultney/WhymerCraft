package com.whymertech.worldresetondeath.trials;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import com.whymertech.worldresetondeath.worlds.WorldKeeper;

/**
 * Everything about trials that has to be remembered. It's in the file of the world itself, so that it goes along when
 * worlds are switched, backed up or started over. Relics stay for good, and the rest is for one run.
 */
final class TrialRecord {

    private static final String RELICS = "relics.";
    private static final String PROGRESS = "progress.";
    private static final String RUN = "trials.";

    private final WorldKeeper worlds;

    TrialRecord(WorldKeeper worlds) {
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

    private static <E extends Enum<E>> E parse(Class<E> type, String name) {
        // Versions of the game can have others
        return Arrays.stream(type.getEnumConstants()).filter(value -> value.name().equals(name)).findFirst().orElse(null);
    }

    private <E extends Enum<E>> List<E> list(Class<E> type, String path) {
        List<E> values = new ArrayList<>();
        for (String name : yaml().getStringList(path)) {
            E value = parse(type, name);
            if (value != null) values.add(value);
        }
        return values;
    }

    private void setList(String path, List<? extends Enum<?>> values) {
        set(path, values.isEmpty() ? null : values.stream().map(Enum::name).toList());
    }

    // ---------------------------------------------------------------- For good

    /** Every relic that was won in this world. */
    List<Relic> relics() {
        return isAvailable() ? Arrays.stream(Relic.values()).filter(relic -> yaml().getInt(RELICS + relic.name()) > 0).toList() : List.of();
    }

    void addRelic(Relic relic) {
        List<Relic> wonNow = new ArrayList<>(wonNow());
        wonNow.add(relic);
        setList(RUN + "won", wonNow);
        set(RELICS + relic.name(), 1);
    }

    /** How many objectives were ever cleared in this world. */
    int objectives() {
        return yaml().getInt(PROGRESS + "objectives");
    }

    /** @param cleared how many are cleared in this run so far */
    void countObjectives(int cleared, int neededToWin) {
        int counted = countedObjectives();
        yaml().set(PROGRESS + "objectives", objectives() + cleared - counted);
        if (counted < neededToWin && cleared >= neededToWin) yaml().set(PROGRESS + "wins", yaml().getInt(PROGRESS + "wins") + 1);
        set(RUN + "cleared", cleared);
    }

    /** How many objectives of this run have been added to that. */
    int countedObjectives() {
        return yaml().getInt(RUN + "cleared");
    }

    // ---------------------------------------------------------------- For one run

    boolean isThisRun() {
        return yaml().getInt(RUN + "run", -1) == worlds.run();
    }

    /** Forgets what belongs to another run. The place of a trial that's still there stays, until it's gone. */
    void startRunIfNew() {
        if (isThisRun()) return;
        Object place = yaml().get(RUN + "place");
        yaml().set("trials", null);
        yaml().set(RUN + "place", place);
        set(RUN + "run", worlds.run());
    }

    /** The relics that were won in this run. They don't count for a limit yet. */
    List<Relic> wonNow() {
        return list(Relic.class, RUN + "won");
    }

    List<Trial> choices() {
        return list(Trial.class, RUN + "choices");
    }

    void setChoices(List<Trial> choices) {
        setList(RUN + "choices", choices);
    }

    /** The one that everyone is on their way to, or null. */
    Trial chosen() {
        return parse(Trial.class, yaml().getString(RUN + "chosen"));
    }

    void setChosen(Trial trial) {
        set(RUN + "chosen", trial == null ? null : trial.name());
    }

    /** The one that was just lost, or null. */
    Trial lost() {
        return parse(Trial.class, yaml().getString(RUN + "lost"));
    }

    void setLost(Trial trial) {
        set(RUN + "lost", trial == null ? null : trial.name());
    }

    /** The first day with new choices, after giving up. */
    int nextDay() {
        return yaml().getInt(RUN + "nextDay");
    }

    void setNextDay(int day) {
        set(RUN + "nextDay", day);
    }

    /** Where the trial is, or null if nothing has been built. */
    ConfigurationSection place() {
        return yaml().getConfigurationSection(RUN + "place");
    }

    void setPlace(ConfigurationSection place) {
        set(RUN + "place", place);
    }

    // ---------------------------------------------------------------- Who has what

    private static String path(UUID player, String what) {
        return RUN + "players." + player + "." + what;
    }

    private void change(UUID player, String what, Relic relic, boolean add) {
        List<Relic> all = new ArrayList<>(list(Relic.class, path(player, what)));
        if (all.contains(relic) == add) return;
        if (add) all.add(relic);
        else all.remove(relic);
        setList(path(player, what), all);
    }

    /** The relics that someone has in this run. Everyone has their own. */
    List<Relic> held(UUID player) {
        return isAvailable() ? list(Relic.class, path(player, "held")) : List.of();
    }

    void setHeld(UUID player, Relic relic, boolean held) {
        change(player, "held", relic, held);
    }

    /** The ones won in this run that someone already got, even if they don't have them anymore. */
    List<Relic> received(UUID player) {
        return list(Relic.class, path(player, "received"));
    }

    void setReceived(UUID player, Relic relic) {
        change(player, "received", relic, true);
    }

    /** Charms that someone has taken out of the pouch. */
    List<Relic> takenOut(UUID player) {
        return list(Relic.class, path(player, "out"));
    }

    void setTakenOut(UUID player, Relic relic, boolean out) {
        change(player, "out", relic, out);
    }

    /** What's in someone's backpack, or null for nothing. */
    String backpack(UUID player) {
        return yaml().getString(path(player, "backpack"));
    }

    void setBackpack(UUID player, String contents) {
        set(path(player, "backpack"), contents);
    }

    /** Everyone who has something in their backpack. */
    List<UUID> backpackOwners() {
        ConfigurationSection players = yaml().getConfigurationSection(RUN + "players");
        return players == null ? List.of() : players.getKeys(false).stream().map(UUID::fromString).filter(player -> backpack(player) != null).toList();
    }

    /** There used to be one of each relic for everyone together. Whoever had it keeps it. */
    void update() {
        ConfigurationSection holders = yaml().getConfigurationSection(RUN + "held");
        if (holders == null) return;
        List<Relic> out = list(Relic.class, RUN + "out");
        for (String name : holders.getKeys(false)) {
            Relic relic = parse(Relic.class, name);
            if (relic == null) continue;
            UUID player = UUID.fromString(holders.getString(name));
            setHeld(player, relic, true);
            setReceived(player, relic);
            setTakenOut(player, relic, out.contains(relic));
            if (relic == Relic.BACKPACK) setBackpack(player, yaml().getString(RUN + "backpack"));
        }
        yaml().set(RUN + "out", null);
        yaml().set(RUN + "backpack", null);
        set(RUN + "held", null);
    }

    boolean isHornUsed() {
        return yaml().getBoolean(RUN + "hornUsed");
    }

    void setHornUsed(boolean used) {
        set(RUN + "hornUsed", used ? true : null);
    }

    /** Whether a raid from it is going on, or was when the server stopped. */
    boolean isRaidGoingOn() {
        return yaml().getBoolean(RUN + "raid");
    }

    void setRaidGoingOn(boolean goingOn) {
        set(RUN + "raid", goingOn ? true : null);
    }
}
