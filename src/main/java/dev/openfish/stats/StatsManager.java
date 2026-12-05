package dev.openfish.stats;

import dev.openfish.OpenFishPlugin;
import dev.openfish.fishing.Catch;
import dev.openfish.util.Fmt;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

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
        plugin.getLogger().info("Loaded stats for " + players.size() + " player(s)");
    }

    public boolean isReadOnly() {
        return store.isReadOnly();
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
                caught.species().displayName(),
                caught.weightKg(),
                caught.lengthCm(),
                caught.spotId(),
                caught.spotName(),
                caught.caughtAt()
        );
        PlayerStats.RecordUpdate update = stats.add(record, player.getName());
        dirty.set(true);
        return update;
    }

    public List<LeaderboardEntry> topByBiggest(int limit) {
        int size = Math.max(1, limit);
        return players.values().stream()
                .filter(stats -> stats.totalFish() > 0 && stats.biggest() != null)
                .sorted(Comparator.comparingDouble((PlayerStats stats) -> stats.biggest().weightKg()).reversed())
                .limit(size)
                .map(stats -> new LeaderboardEntry(
                        stats.name(),
                        Fmt.kg(stats.biggest().weightKg()),
                        stats.biggest().speciesName() + " <dark_gray>| <gray>" + stats.biggest().spotName()))
                .toList();
    }

    public List<LeaderboardEntry> topByTotal(int limit) {
        int size = Math.max(1, limit);
        return players.values().stream()
                .filter(stats -> stats.totalFish() > 0)
                .sorted(Comparator.comparingInt(PlayerStats::totalFish).reversed())
                .limit(size)
                .map(stats -> new LeaderboardEntry(
                        stats.name(),
                        Fmt.number(stats.totalFish()),
                        "total fish"))
                .toList();
    }

    public void saveAsync() {
        if (!dirty.compareAndSet(true, false)) {
            return;
        }
        String content = store.toYaml(snapshot());
        if (content == null) {
            dirty.set(true);
            return;
        }
        store.writeAsync(content, () -> dirty.set(true));
    }

    public void saveNow() {
        dirty.set(false);
        String content = store.toYaml(snapshot());
        if (content == null) {
            return;
        }
        try {
            store.writeNow(content);
        } catch (IOException exception) {
            dirty.set(true);
            plugin.getLogger().log(Level.SEVERE, "Could not write stats.yml", exception);
        }
    }

    public Collection<PlayerStats> snapshot() {
        return new ArrayList<>(players.values());
    }

    public record LeaderboardEntry(String name, String value, String detail) {
    }
}
