package dev.openfish.stats;

import dev.openfish.OpenFishPlugin;
import dev.openfish.util.FileUtil;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

public final class StatsStore {
    private final OpenFishPlugin plugin;
    private final Path file;
    private final Object ioLock = new Object();
    private final AtomicLong revision = new AtomicLong();
    private final AtomicLong persistedRevision = new AtomicLong();
    private final Map<String, Object> skippedEntries = new LinkedHashMap<>();
    private boolean readFailed;

    public StatsStore(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.file = plugin.getDataFolder().toPath().resolve("stats.yml");
    }

    public Map<UUID, PlayerStats> load() {
        Map<UUID, PlayerStats> result = new LinkedHashMap<>();
        skippedEntries.clear();
        readFailed = false;
        if (!Files.exists(file)) {
            return result;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
        } catch (IOException | InvalidConfigurationException exception) {
            readFailed = true;
            plugin.getLogger().log(Level.SEVERE, "Could not read stats.yml; keeping it untouched", exception);
            return result;
        }

        ConfigurationSection players = yaml.getConfigurationSection("players");
        if (players == null) {
            if (yaml.contains("players")) {
                readFailed = true;
                plugin.getLogger().severe("stats.yml has a non-section 'players' value; keeping it untouched");
            }
            return result;
        }
        for (String key : players.getKeys(false)) {
            ConfigurationSection section = players.getConfigurationSection(key);
            try {
                if (section == null) {
                    Object raw = players.get(key);
                    if (raw != null) {
                        skippedEntries.put(key, raw);
                    }
                    plugin.getLogger().warning("Skipping invalid stats entry " + key
                            + " (not a section); preserving its raw YAML");
                    continue;
                }
                UUID uuid = UUID.fromString(key);
                PlayerStats stats = new PlayerStats(
                        uuid,
                        section.getString("name", "?"),
                        section.getInt("total", 0),
                        section.getDouble("total-weight", 0),
                        readRecord(section.getConfigurationSection("biggest")),
                        readRecord(section.getConfigurationSection("smallest")),
                        readRecord(section.getConfigurationSection("last")),
                        section.getLong("xp", 0),
                        section.getString("rod-name", ""),
                        section.getString("rod-lore", ""),
                        section.getInt("lure-level", 0),
                        section.getInt("luck-level", 0),
                        section.getBoolean("alerts-enabled", false),
                        section.getLong("coins", 0),
                        section.getInt("current-streak", 0),
                        section.getInt("best-streak", 0),
                        readHistory(section)
                );
                result.put(uuid, stats);
            } catch (RuntimeException exception) {
                Object raw = section == null ? players.get(key) : section.getValues(true);
                if (raw != null) {
                    skippedEntries.put(key, raw);
                }
                plugin.getLogger().warning("Skipping invalid stats entry " + key + ": " + exception.getMessage()
                        + "; preserving its YAML");
            }
        }
        return result;
    }

    private static CatchRecord readRecord(ConfigurationSection section) {
        if (section == null) {
            return null;
        }
        String species = section.getString("species");
        if (species == null) {
            return null;
        }
        return new CatchRecord(
                species,
                section.getString("species-name", species),
                section.getDouble("weight", 0),
                section.getDouble("length", 0),
                section.getString("spot-id", ""),
                section.getString("spot-name", "Open Water"),
                section.getLong("caught-at", 0)
        );
    }

    private static List<CatchRecord> readHistory(ConfigurationSection section) {
        List<Map<?, ?>> raw = section.getMapList("history");
        if (raw.isEmpty()) {
            return List.of();
        }
        List<CatchRecord> history = new ArrayList<>(raw.size());
        for (Map<?, ?> entry : raw) {
            CatchRecord record = readMapRecord(entry);
            if (record != null) {
                history.add(record);
            }
        }
        return history;
    }

    private static CatchRecord readMapRecord(Map<?, ?> entry) {
        Object species = entry.get("species");
        if (species == null) {
            return null;
        }
        String key = String.valueOf(species);
        return new CatchRecord(
                key,
                stringValue(entry.get("species-name"), key),
                doubleValue(entry.get("weight")),
                doubleValue(entry.get("length")),
                stringValue(entry.get("spot-id"), ""),
                stringValue(entry.get("spot-name"), "Open Water"),
                longValue(entry.get("caught-at"))
        );
    }

    private static String stringValue(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private static double doubleValue(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0;
    }

    private static long longValue(Object value) {
        return value instanceof Number number ? number.longValue() : 0;
    }

    public String toYaml(Collection<PlayerStats> players) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("version", 1);
        for (Map.Entry<String, Object> entry : skippedEntries.entrySet()) {
            yaml.set("players." + entry.getKey(), entry.getValue());
        }
        for (PlayerStats stats : players) {
            String base = "players." + stats.uuid() + ".";
            yaml.set(base + "name", stats.name());
            yaml.set(base + "total", stats.totalFish());
            yaml.set(base + "total-weight", stats.totalWeight());
            yaml.set(base + "xp", stats.xp());
            yaml.set(base + "coins", stats.coins());
            yaml.set(base + "current-streak", stats.currentStreak());
            yaml.set(base + "best-streak", stats.bestStreak());
            yaml.set(base + "rod-name", stats.rodName());
            yaml.set(base + "rod-lore", stats.rodLore());
            yaml.set(base + "lure-level", stats.lureLevel());
            yaml.set(base + "luck-level", stats.luckLevel());
            yaml.set(base + "alerts-enabled", stats.alertsEnabled());
            writeRecord(yaml, base + "biggest.", stats.biggest());
            writeRecord(yaml, base + "smallest.", stats.smallest());
            writeRecord(yaml, base + "last.", stats.last());
            List<Map<String, Object>> history = new ArrayList<>();
            for (CatchRecord record : stats.history()) {
                history.add(recordMap(record));
            }
            if (!history.isEmpty()) {
                yaml.set(base + "history", history);
            }
        }
        return yaml.saveToString();
    }

    private static void writeRecord(YamlConfiguration yaml, String base, CatchRecord record) {
        if (record == null) {
            return;
        }
        yaml.set(base + "species", record.speciesKey());
        yaml.set(base + "species-name", record.speciesName());
        yaml.set(base + "weight", record.weightKg());
        yaml.set(base + "length", record.lengthCm());
        yaml.set(base + "spot-id", record.spotId());
        yaml.set(base + "spot-name", record.spotName());
        yaml.set(base + "caught-at", record.caughtAt());
    }

    private static Map<String, Object> recordMap(CatchRecord record) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("species", record.speciesKey());
        map.put("species-name", record.speciesName());
        map.put("weight", record.weightKg());
        map.put("length", record.lengthCm());
        map.put("spot-id", record.spotId());
        map.put("spot-name", record.spotName());
        map.put("caught-at", record.caughtAt());
        return map;
    }

    public boolean isReadOnly() {
        return readFailed;
    }

    public void writeAsync(String content, Runnable onFailure) {
        if (readFailed) {
            plugin.getLogger().warning("Not saving stats.yml because it could not be read; fix the file and restart");
            return;
        }
        long revisionNumber = revision.incrementAndGet();
        org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                write(content, revisionNumber);
            } catch (IOException exception) {
                onFailure.run();
                plugin.getLogger().log(Level.SEVERE, "Could not write stats.yml", exception);
            }
        });
    }

    public void writeNow(String content) throws IOException {
        if (readFailed) {
            plugin.getLogger().warning("Not saving stats.yml because it could not be read; fix the file and restart");
            return;
        }
        write(content, revision.incrementAndGet());
    }

    public void write(String content) throws IOException {
        writeNow(content);
    }

    private void write(String content, long revisionNumber) throws IOException {
        synchronized (ioLock) {
            if (revisionNumber <= persistedRevision.get()) {
                return;
            }
            FileUtil.writeAtomic(file, content);
            persistedRevision.set(revisionNumber);
        }
    }
}
