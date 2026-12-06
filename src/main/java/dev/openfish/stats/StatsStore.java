package dev.openfish.stats;

import dev.openfish.OpenFishPlugin;
import dev.openfish.fishing.SpecialFish;
import dev.openfish.util.FileUtil;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

public final class StatsStore {
    /**
     * Stored stats format. Bumped when existing rows need a one-time
     * migration; {@link #loadedVersion()} says which version a file used.
     */
    public static final int VERSION = 3;

    private final OpenFishPlugin plugin;
    private final Path file;
    private final Object ioLock = new Object();
    private final AtomicLong revision = new AtomicLong();
    private final AtomicLong persistedRevision = new AtomicLong();
    private final Map<String, Object> skippedEntries = new LinkedHashMap<>();
    private boolean readFailed;
    private int loadedVersion = VERSION;

    public StatsStore(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.file = plugin.getDataFolder().toPath().resolve("stats.yml");
    }

    public Map<UUID, PlayerStats> load() {
        Map<UUID, PlayerStats> result = new LinkedHashMap<>();
        skippedEntries.clear();
        readFailed = false;
        loadedVersion = VERSION;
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
        loadedVersion = Math.max(1, yaml.getInt("version", 1));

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
                        section.getInt("weight-level", 0),
                        section.getInt("bait-level", 1),
                        section.getBoolean("alerts-enabled", false),
                        section.getLong("coins", 0),
                        section.getInt("current-streak", 0),
                        section.getInt("best-streak", 0),
                        readHistory(section),
                        readAchievements(section),
                        readSpecies(section)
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

    /** Version the loaded file was written with; the current one for a new file. */
    public int loadedVersion() {
        return loadedVersion;
    }

    /**
     * Records that a data migration ran and may be written to disk. The
     * version only advances once the migration succeeds, so a failed or
     * skipped attempt is retried on the next boot instead of being lost.
     */
    public void markMigrated() {
        loadedVersion = Math.max(loadedVersion, VERSION);
    }

    /**
     * Version 3 only adds the species map, so an older file needs no rewrite
     * and no backup. Recording the current version here stops every later save
     * from writing the old marker forever; version 1 stays untouched so the
     * pending XP-curve migration can still run.
     */
    public void markSchemaCurrent() {
        if (loadedVersion == 2) {
            loadedVersion = VERSION;
        }
    }

    /**
     * Copies the current file next to itself before a one-time migration.
     * Returns the backup path, or null when there is nothing to copy or the
     * copy failed; a caller must not migrate without the backup.
     */
    public Path backup(String label) {
        if (readFailed || !Files.exists(file)) {
            return null;
        }
        String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now());
        Path backup = file.resolveSibling(label + "-" + stamp + ".yml");
        try {
            Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            return backup;
        } catch (IOException exception) {
            plugin.getLogger().log(Level.SEVERE, "Could not back up stats.yml", exception);
            return null;
        }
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
                section.getLong("caught-at", 0),
                readSpecial(section.getString("special"))
        );
    }

    private static Map<String, SpeciesRecord> readSpecies(ConfigurationSection section) {
        ConfigurationSection entries = section.getConfigurationSection("species");
        if (entries == null) {
            return Map.of();
        }
        Map<String, SpeciesRecord> result = new LinkedHashMap<>();
        for (String key : entries.getKeys(false)) {
            ConfigurationSection entry = entries.getConfigurationSection(key);
            if (entry == null) {
                continue;
            }
            result.put(key, new SpeciesRecord(
                    key,
                    entry.getInt("count", 1),
                    entry.getDouble("best-kg", 0),
                    entry.getDouble("best-cm", 0),
                    entry.getLong("first-at", 0)
            ));
        }
        return result;
    }

    private static Set<String> readAchievements(ConfigurationSection section) {
        Set<String> achievements = new LinkedHashSet<>();
        for (String id : section.getStringList("achievements")) {
            if (id != null && !id.isBlank()) {
                achievements.add(id);
            }
        }
        return achievements;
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
                longValue(entry.get("caught-at")),
                readSpecial(entry.get("special"))
        );
    }

    private static SpecialFish readSpecial(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return SpecialFish.valueOf(String.valueOf(value).trim());
        } catch (IllegalArgumentException exception) {
            return null;
        }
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
        // Write only a version the data has actually reached. A skipped
        // migration therefore keeps the old marker and retries next boot,
        // while a file from a newer build is never downgraded.
        yaml.set("version", loadedVersion);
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
            yaml.set(base + "weight-level", stats.weightLevel());
            yaml.set(base + "bait-level", stats.baitLevel());
            yaml.set(base + "alerts-enabled", stats.alertsEnabled());
            if (!stats.unlockedAchievements().isEmpty()) {
                yaml.set(base + "achievements", new ArrayList<>(stats.unlockedAchievements()));
            }
            for (Map.Entry<String, SpeciesRecord> entry : stats.speciesRecords().entrySet()) {
                String speciesBase = base + "species." + entry.getKey() + ".";
                SpeciesRecord record = entry.getValue();
                yaml.set(speciesBase + "count", record.count());
                yaml.set(speciesBase + "best-kg", record.bestKg());
                yaml.set(speciesBase + "best-cm", record.bestCm());
                yaml.set(speciesBase + "first-at", record.firstAt());
            }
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
        if (record.special() != null) {
            yaml.set(base + "special", record.special().name());
        }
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
        if (record.special() != null) {
            map.put("special", record.special().name());
        }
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
