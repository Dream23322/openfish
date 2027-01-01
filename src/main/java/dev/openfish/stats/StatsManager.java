package dev.openfish.stats;

import dev.openfish.OpenFishPlugin;
import dev.openfish.fishing.Catch;
import dev.openfish.util.Fmt;
import org.bukkit.entity.Player;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class StatsManager {
    private final OpenFishPlugin plugin;
    private final StatsStore store;
    private final Map<UUID, PlayerStats> players = new ConcurrentHashMap<>();
    private final AtomicBoolean dirty = new AtomicBoolean(false);

    public StatsManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.store = new StatsStore(plugin);
    }

    public void load() {
        players.clear();
        players.putAll(store.load());
        // Versions 2 and 3 load into the current format without rewriting old
        // values, so they are current after loading. Version 1 stays pending
        // for the XP-curve migration.
        store.markSchemaCurrent();
        plugin.getLogger().info("Loaded stats for " + players.size() + " player(s)");
    }

    public boolean isReadOnly() {
        return store.isReadOnly();
    }

    /** Version the loaded stats were written with. */
    public int loadedVersion() {
        return store.loadedVersion();
    }

    /**
     * Exports the stats to a YAML file before the one-time XP curve migration.
     * Returns the backup path, or null when it could not be made.
     */
    public Path backupBeforeXpCurveMigration() {
        return store.backup("stats-before-xp-curve");
    }

    /** Marks the one-time XP curve migration as done so it is written to disk. */
    public void markXpCurveMigrated() {
        store.markMigrated();
    }

    public PlayerStats get(UUID uuid) {
        return players.get(uuid);
    }

    public PlayerStats getOrCreate(UUID uuid, String name) {
        PlayerStats stats = players.computeIfAbsent(uuid, ignored -> new PlayerStats(uuid, name));
        if (name != null && !name.equals(stats.name())) {
            stats.setName(name);
            dirty.set(true);
        }
        return stats;
    }

    public PlayerStats findByName(String name) {
        if (name == null) {
            return null;
        }
        for (PlayerStats stats : players.values()) {
            if (stats.name().equalsIgnoreCase(name)) {
                return stats;
            }
        }
        return null;
    }

    public long xp(UUID uuid) {
        PlayerStats stats = players.get(uuid);
        return stats == null ? 0 : stats.xp();
    }

    public long coins(UUID uuid) {
        PlayerStats stats = players.get(uuid);
        return stats == null ? 0 : stats.coins();
    }

    /** Bait level of a player who has not fished yet is the starting level. */
    public int baitLevel(UUID uuid) {
        PlayerStats stats = players.get(uuid);
        return stats == null ? 1 : stats.baitLevel();
    }

    /** Weight level of a player who has not fished yet is 0. */
    public int weightLevel(UUID uuid) {
        PlayerStats stats = players.get(uuid);
        return stats == null ? 0 : stats.weightLevel();
    }

    /** Lure level of a player who has not fished yet is 0. */
    public int lureLevel(UUID uuid) {
        PlayerStats stats = players.get(uuid);
        return stats == null ? 0 : stats.lureLevel();
    }

    public boolean alertsEnabled(UUID uuid) {
        PlayerStats stats = players.get(uuid);
        return stats != null && stats.alertsEnabled();
    }

    public void markDirty() {
        dirty.set(true);
    }

    public PlayerStats.RecordUpdate record(Player player, Catch caught) {
        PlayerStats stats = getOrCreate(player.getUniqueId(), player.getName());
        CatchRecord record = new CatchRecord(
                caught.species().name(),
                caught.displayName(),
                caught.weightKg(),
                caught.lengthCm(),
                caught.spotId(),
                caught.spotName(),
                caught.caughtAt(),
                caught.special()
        );
        // Any fish keeps a streak alive; only junk breaks it (handled by the
        // fishing listener). The streak is now a multiplier, so it is a
        // property of the whole fishing session rather than a trophy roll.
        PlayerStats.RecordUpdate update = stats.add(record, player.getName(),
                plugin.config().historySize());
        dirty.set(true);
        return update;
    }

    public List<LeaderboardEntry> topByBiggest(int limit) {
        return players.values().stream()
                .filter(stats -> stats.totalFish() > 0 && stats.biggest() != null)
                .sorted(Comparator.comparingDouble((PlayerStats stats) -> stats.biggest().weightKg()).reversed())
                .limit(Math.max(1, limit))
                .map(stats -> new LeaderboardEntry(
                        stats.name(),
                        Fmt.kg(stats.biggest().weightKg()),
                        stats.biggest().speciesName() + " <dark_gray>| <gray>" + stats.biggest().spotName()))
                .toList();
    }

    public List<LeaderboardEntry> topByTotal(int limit) {
        return players.values().stream()
                .filter(stats -> stats.totalFish() > 0)
                .sorted(Comparator.comparingInt(PlayerStats::totalFish).reversed())
                .limit(Math.max(1, limit))
                .map(stats -> new LeaderboardEntry(
                        stats.name(),
                        Fmt.number(stats.totalFish()),
                        "total fish"))
                .toList();
    }

    public List<LeaderboardEntry> topByLevel(int limit) {
        return players.values().stream()
                .filter(stats -> stats.totalFish() > 0 || stats.xp() > 0)
                // A prestige outranks any XP on the shorter track, so the
                // board shows the full climb instead of only this run.
                .sorted(Comparator.comparingInt(PlayerStats::prestige)
                        .thenComparingLong(PlayerStats::xp).reversed())
                .limit(Math.max(1, limit))
                .map(stats -> new LeaderboardEntry(
                        stats.name(),
                        plugin.rods().levelForXp(stats.xp(), stats.prestige())
                                + (stats.prestige() > 0
                                ? " " + plugin.rods().prestigeStars(stats.prestige()) : ""),
                        stats.prestige() > 0 ? "prestige " + stats.prestige() : "fishing level"))
                .toList();
    }

    public List<LeaderboardEntry> topBySpecies(int limit) {
        return players.values().stream()
                .filter(stats -> stats.speciesCount() > 0)
                .sorted(Comparator.comparingInt(PlayerStats::speciesCount).reversed())
                .limit(Math.max(1, limit))
                .map(stats -> new LeaderboardEntry(
                        stats.name(),
                        Integer.toString(stats.speciesCount()),
                        "species discovered"))
                .toList();
    }

    public List<LeaderboardEntry> topByStreak(int limit) {
        return players.values().stream()
                .filter(stats -> stats.bestStreak() > 0)
                .sorted(Comparator.comparingInt(PlayerStats::bestStreak).reversed())
                .limit(Math.max(1, limit))
                .map(stats -> new LeaderboardEntry(
                        stats.name(),
                        Integer.toString(stats.bestStreak()),
                        "best streak"))
                .toList();
    }

    public void saveAsync() {
        if (!dirty.compareAndSet(true, false)) {
            return;
        }
        store.writeAsync(snapshot(), () -> dirty.set(true));
    }

    /** Writes immediately; false means the database was not updated. */
    public boolean saveNow() {
        dirty.set(false);
        if (store.isReadOnly()) {
            return false;
        }
        if (!store.saveNow(snapshot())) {
            dirty.set(true);
            return false;
        }
        return true;
    }

    public Collection<PlayerStats> snapshot() {
        return new ArrayList<>(players.values());
    }

    public record LeaderboardEntry(String name, String value, String detail) {
    }
}
