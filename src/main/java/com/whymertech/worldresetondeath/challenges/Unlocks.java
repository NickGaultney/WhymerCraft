package com.whymertech.worldresetondeath.challenges;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import com.whymertech.worldresetondeath.GameManager;
import com.whymertech.worldresetondeath.Plugin;
import com.whymertech.worldresetondeath.roles.Role;

/**
 * Keeps track of which roles each player can pick. Everyone starts with the ones that have no {@link Feat}. Doing a
 * role's feat earns a fight in an {@link Arena}, and winning that unlocks the role for good.
 */
public class Unlocks {

    private static final int NIGHTS_TO_KEEP = 3;
    private static final int SAVE_SECONDS = 30;

    private final Plugin plugin;
    private final GameManager gameManager;
    private final File file;
    private final YamlConfiguration data;
    private final Map<UUID, Integer> remindedInGame = new HashMap<>();
    private BiConsumer<Player, Feat> onReady = (player, feat) -> {};
    private boolean changed = false;
    private int seconds = 0;

    public Unlocks(Plugin plugin, GameManager gameManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.file = new File(plugin.getDataFolder(), "unlocks.yml");
        this.data = read();
    }

    /** Sets what happens when a player has done a feat. */
    public void onReady(BiConsumer<Player, Feat> action) {
        onReady = action;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::everySecond, 20, 20);
    }

    // ---------------------------------------------------------------- Saving

    private YamlConfiguration read() {
        YamlConfiguration saved = new YamlConfiguration();
        if (!file.exists()) return saved;
        try {
            saved.load(file);
        } catch (InvalidConfigurationException e) {
            // Set aside, because the next save would wipe out what everyone has unlocked
            File damaged = new File(file.getParentFile(), "unlocks_damaged_" + System.currentTimeMillis() + ".yml");
            if (!file.renameTo(damaged)) throw new IllegalStateException("unlocks.yml is damaged and couldn't be set aside", e);
            plugin.getLogger().severe("unlocks.yml is damaged, so a new one was started. The old one is now " + damaged.getName());
            return new YamlConfiguration();
        } catch (IOException e) {
            throw new IllegalStateException("Couldn't read unlocks.yml", e);
        }
        return saved;
    }

    public void save() {
        if (!changed) return;
        try {
            File unfinished = new File(file.getParentFile(), "unlocks.yml.tmp");
            data.save(unfinished);
            Files.move(unfinished.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            changed = false;
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save unlocks.yml: " + e.getMessage());
        }
    }

    private static String path(UUID player, String what) {
        return "players." + player + "." + what;
    }

    private void set(UUID player, String what, Object value) {
        data.set(path(player, what), value);
        changed = true;
    }

    // ---------------------------------------------------------------- Roles

    public boolean isUnlocked(UUID player, Feat feat) {
        return data.getStringList(path(player, "unlocked")).contains(feat.name());
    }

    /** The feat that stands between this player and a role, or null if they can pick it. */
    public Feat lockedBy(Player player, String role) {
        if (!gameManager.areUnlocksEnabled()) return null;
        Feat feat = Feat.forRole(role);
        return feat == null || isUnlocked(player.getUniqueId(), feat) ? null : feat;
    }

    public void unlock(UUID player, String name, Feat feat) {
        if (isUnlocked(player, feat)) return;
        add(player, "unlocked", feat);
        remove(player, "ready", feat);
        set(player, "name", name);
        save();

        Bukkit.broadcast(Component.text(name + " unlocked " + feat.role() + "!", NamedTextColor.GOLD));
        Player online = Bukkit.getPlayer(player);
        if (online != null) {
            online.showTitle(Title.title(Component.text(feat.role(), NamedTextColor.GOLD), Component.text("Unlocked for every run from now on", NamedTextColor.YELLOW)));
            online.playSound(online.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        }
    }

    private void add(UUID player, String list, Feat feat) {
        List<String> feats = new ArrayList<>(data.getStringList(path(player, list)));
        if (feats.contains(feat.name())) return;
        feats.add(feat.name());
        set(player, list, feats);
    }

    private void remove(UUID player, String list, Feat feat) {
        List<String> feats = new ArrayList<>(data.getStringList(path(player, list)));
        feats.remove(feat.name());
        set(player, list, feats);
    }

    // ---------------------------------------------------------------- Feats

    /** Whether they've done the feat and still have to win the fight. */
    public boolean isReady(UUID player, Feat feat) {
        return data.getStringList(path(player, "ready")).contains(feat.name());
    }

    public List<Feat> getReady(Player player) {
        return Arrays.stream(Feat.values()).filter(feat -> isReady(player.getUniqueId(), feat)).toList();
    }

    public int getProgress(UUID player, Feat feat) {
        return Math.min(feat.goal(), data.getInt(path(player, "progress." + feat.name()), 0));
    }

    /** Whether there's any point in counting something for this feat. */
    public boolean isWorkingOn(Player player, Feat feat) {
        return gameManager.areUnlocksEnabled() && gameManager.isPlaying(player) && !isUnlocked(player.getUniqueId(), feat) && !isReady(player.getUniqueId(), feat);
    }

    public void addProgress(Player player, Feat feat, int amount) {
        if (!isWorkingOn(player, feat)) return;
        int before = getProgress(player.getUniqueId(), feat);
        int after = Math.min(feat.goal(), before + amount);
        set(player.getUniqueId(), "progress." + feat.name(), after);
        set(player.getUniqueId(), "name", player.getName());

        if (after >= feat.goal()) {
            add(player.getUniqueId(), "ready", feat);
            save();
            player.sendMessage(Component.text("You've proven yourself worthy of a fight for " + feat.role() + "!", NamedTextColor.GOLD));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 0.7f);
            onReady.accept(player, feat);
        } else if (feat.goal() <= 100 || after * 10 / feat.goal() > before * 10 / feat.goal()) { // Not for every single block
            player.sendActionBar(Component.text(feat.role() + ": " + after + " of " + feat.goal(), NamedTextColor.GOLD));
        }
    }

    /** For feats that need different things. Each one only counts once. */
    public void addDifferent(Player player, Feat feat, String thing) {
        if (!isWorkingOn(player, feat)) return;
        List<String> seen = new ArrayList<>(data.getStringList(path(player.getUniqueId(), "seen." + feat.name())));
        if (seen.contains(thing)) return;
        seen.add(thing);
        set(player.getUniqueId(), "seen." + feat.name(), seen);
        addProgress(player, feat, 1);
    }

    // ---------------------------------------------------------------- Random

    /**
     * Picks any role, even one that's still locked. They get the same one if they try again in this run, because
     * otherwise they could keep going until they got what they wanted.
     *
     * @param noRepeats only picks roles that nobody else has, so they do get another one if theirs is taken by now
     */
    public String roll(Player player, boolean noRepeats) {
        String rolled = gameManager.getRolledRole(player);
        if (rolled == null || noRepeats && gameManager.isTaken(player, rolled)) {
            rolled = noRepeats ? gameManager.pickFreeRole(player) : gameManager.getRoleFromName(player, "random").name();
            gameManager.setRolledRole(player, rolled);
        }
        return rolled;
    }

    private void everySecond() {
        if (++seconds % SAVE_SECONDS == 0) save();
        if (!gameManager.areUnlocksEnabled() || !gameManager.isWorldReady()) return;

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!gameManager.isPlaying(player)) continue;
            checkRandomRole(player);
            if (!Integer.valueOf(gameManager.getGameNumber()).equals(remindedInGame.put(player.getUniqueId(), gameManager.getGameNumber()))) remind(player);
        }
    }

    /** Surviving for a few nights with a random role is the other way to unlock it. */
    private void checkRandomRole(Player player) {
        Role role = gameManager.getRole(player);
        if (role == null || !role.name().equals(gameManager.getRolledRole(player))) return;
        Feat feat = lockedBy(player, role.name());
        if (feat == null) return;

        int night = gameManager.nightsPassed();
        int keepsOn = gameManager.getRandomRoleKeptOn(player);
        if (keepsOn < 0) {
            gameManager.setRandomRoleKeptOn(player, night + NIGHTS_TO_KEEP);
            player.sendMessage(Component.text("You haven't unlocked " + feat.role() + " yet. Survive " + NIGHTS_TO_KEEP + " nights and it's yours to keep!", NamedTextColor.GOLD));
        } else if (night >= keepsOn) {
            unlock(player.getUniqueId(), player.getName(), feat);
        }
    }

    private void remind(Player player) {
        List<Feat> ready = getReady(player);
        if (ready.isEmpty()) return;
        player.sendMessage(Component.text("You can fight for " + ready.stream().map(Feat::role).collect(Collectors.joining(", ")) + ". ", NamedTextColor.GOLD)
            .append(Component.text("[click here or use /challenge]", NamedTextColor.YELLOW).clickEvent(ClickEvent.suggestCommand("/challenge " + ready.getFirst().role())))
            .append(Component.text(" to find an arena near you.", NamedTextColor.GOLD)));
    }
}
