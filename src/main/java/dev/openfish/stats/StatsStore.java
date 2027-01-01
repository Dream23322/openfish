package dev.openfish.stats;

import dev.openfish.OpenFishPlugin;
import dev.openfish.db.Database;
import dev.openfish.fishing.SpecialFish;
import dev.openfish.outfit.OutfitTrim;
import dev.openfish.util.FileUtil;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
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

/**
 * Player stats in the shared SQLite database.
 *
 * <p>A server that still has a {@code stats.yml} imports it once on the first
 * start, keeps the YAML file as it was, and then reads and writes only the
 * database. The backup taken before the XP-curve migration is still a YAML
 * export, because that file is meant to be read by a person.</p>
 */
public final class StatsStore {
    /**
     * Stored stats format. Bumped when existing rows need a one-time
     * migration; {@link #loadedVersion()} says which version the data used.
     */
    public static final int VERSION = 4;
    /** Version 4 split outfit trim materials from trim patterns. */
    private static final int OUTFIT_MATERIALS_VERSION = 4;

    private static final String META_VERSION = "stats_version";
    private static final String META_IMPORTED = "stats_imported";

    private static final String[] SCHEMA = {
            Database.metaTable(),
            """
            CREATE TABLE IF NOT EXISTS players (
                uuid {{id}} PRIMARY KEY,
                name {{text:32}} NOT NULL DEFAULT '?',
                total_fish INTEGER NOT NULL DEFAULT 0,
                total_weight REAL NOT NULL DEFAULT 0,
                xp {{big}} NOT NULL DEFAULT 0,
                rod_name {{text:64}} NOT NULL DEFAULT '',
                rod_lore {{text:255}} NOT NULL DEFAULT '',
                lure_level INTEGER NOT NULL DEFAULT 0,
                luck_level INTEGER NOT NULL DEFAULT 0,
                weight_level INTEGER NOT NULL DEFAULT 0,
                bait_level INTEGER NOT NULL DEFAULT 1,
                alerts_enabled INTEGER NOT NULL DEFAULT 0,
                coins {{big}} NOT NULL DEFAULT 0,
                current_streak INTEGER NOT NULL DEFAULT 0,
                best_streak INTEGER NOT NULL DEFAULT 0,
                prestige INTEGER NOT NULL DEFAULT 0,
                quests_completed INTEGER NOT NULL DEFAULT 0,
                multi_hook_level INTEGER NOT NULL DEFAULT 0,
                outfit_color INTEGER NOT NULL DEFAULT 0,
                outfit_trim TEXT NOT NULL DEFAULT '',
                outfit_material TEXT NOT NULL DEFAULT '',
                owned_trims TEXT NOT NULL DEFAULT '',
                owned_materials TEXT NOT NULL DEFAULT ''
            ){{suffix}}
            """,
            """
            CREATE TABLE IF NOT EXISTS player_records (
                uuid {{id}} NOT NULL,
                kind {{text:16}} NOT NULL,
                species {{text:64}},
                species_name {{text:64}} NOT NULL DEFAULT '',
                weight REAL NOT NULL DEFAULT 0,
                length REAL NOT NULL DEFAULT 0,
                spot_id {{text:64}} NOT NULL DEFAULT '',
                spot_name {{text:64}} NOT NULL DEFAULT '',
                caught_at {{big}} NOT NULL DEFAULT 0,
                special {{text:32}},
                PRIMARY KEY (uuid, kind)
            ){{suffix}}
            """,
            """
            CREATE TABLE IF NOT EXISTS catch_history (
                uuid {{id}} NOT NULL,
                seq INTEGER NOT NULL,
                species {{text:64}},
                species_name {{text:64}} NOT NULL DEFAULT '',
                weight REAL NOT NULL DEFAULT 0,
                length REAL NOT NULL DEFAULT 0,
                spot_id {{text:64}} NOT NULL DEFAULT '',
                spot_name {{text:64}} NOT NULL DEFAULT '',
                caught_at {{big}} NOT NULL DEFAULT 0,
                special {{text:32}},
                PRIMARY KEY (uuid, seq)
            ){{suffix}}
            """,
            """
            CREATE TABLE IF NOT EXISTS species_records (
                uuid {{id}} NOT NULL,
                species {{text:64}} NOT NULL,
                count INTEGER NOT NULL DEFAULT 0,
                best_kg REAL NOT NULL DEFAULT 0,
                best_cm REAL NOT NULL DEFAULT 0,
                first_at {{big}} NOT NULL DEFAULT 0,
                PRIMARY KEY (uuid, species)
            ){{suffix}}
            """,
            """
            CREATE TABLE IF NOT EXISTS achievements (
                uuid {{id}} NOT NULL,
                id {{text:64}} NOT NULL,
                PRIMARY KEY (uuid, id)
            ){{suffix}}
            """,
            """
            CREATE TABLE IF NOT EXISTS quest_progress (
                uuid {{id}} NOT NULL,
                quest_id {{text:64}} NOT NULL,
                progress INTEGER NOT NULL DEFAULT 0,
                completed INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (uuid, quest_id)
            ){{suffix}}
            """
    };

    private static final String INSERT_PLAYER =
            "INSERT INTO players (uuid, name, total_fish, total_weight, xp, rod_name, rod_lore, "
                    + "lure_level, luck_level, weight_level, bait_level, alerts_enabled, coins, "
                    + "current_streak, best_streak, prestige, quests_completed, multi_hook_level, "
                    + "outfit_color, outfit_trim, outfit_material, owned_trims, owned_materials) "
                    + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
    private static final String INSERT_RECORD =
            "INSERT INTO player_records (uuid, kind, species, species_name, weight, length, "
                    + "spot_id, spot_name, caught_at, special) VALUES (?,?,?,?,?,?,?,?,?,?)";
    private static final String INSERT_HISTORY =
            "INSERT INTO catch_history (uuid, seq, species, species_name, weight, length, "
                    + "spot_id, spot_name, caught_at, special) VALUES (?,?,?,?,?,?,?,?,?,?)";
    private static final String INSERT_SPECIES =
            "INSERT INTO species_records (uuid, species, count, best_kg, best_cm, first_at) "
                    + "VALUES (?,?,?,?,?,?)";
    private static final String INSERT_ACHIEVEMENT =
            "INSERT INTO achievements (uuid, id) VALUES (?,?)";
    private static final String INSERT_QUEST =
            "INSERT INTO quest_progress (uuid, quest_id, progress, completed) VALUES (?,?,?,?)";

    private final OpenFishPlugin plugin;
    private final Database database;
    private final Path legacyFile;
    private final Object ioLock = new Object();
    private final AtomicLong revision = new AtomicLong();
    private final AtomicLong persistedRevision = new AtomicLong();
    private boolean readFailed;
    private int loadedVersion = VERSION;

    public StatsStore(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.database = new Database(plugin);
        this.legacyFile = plugin.getDataFolder().toPath().resolve("stats.yml");
    }

    public Map<UUID, PlayerStats> load() {
        readFailed = false;
        Map<UUID, PlayerStats> result = new LinkedHashMap<>();
        try {
            database.createSchema(SCHEMA);
            // Releases before prestige wrote a players table without the
            // column; CREATE TABLE IF NOT EXISTS cannot add it afterwards.
            database.addColumn("players", "prestige", "INTEGER NOT NULL DEFAULT 0");
            database.addColumn("players", "quests_completed", "INTEGER NOT NULL DEFAULT 0");
            database.addColumn("players", "multi_hook_level", "INTEGER NOT NULL DEFAULT 0");
            database.addColumn("players", "outfit_color", "INTEGER NOT NULL DEFAULT 0");
            database.addColumn("players", "outfit_trim", "TEXT NOT NULL DEFAULT ''");
            database.addColumn("players", "outfit_material", "TEXT NOT NULL DEFAULT ''");
            database.addColumn("players", "owned_trims", "TEXT NOT NULL DEFAULT ''");
            database.addColumn("players", "owned_materials", "TEXT NOT NULL DEFAULT ''");
            int storedVersion = readVersion();
            Map<UUID, PlayerStats> loaded = readAll();
            if (storedVersion < OUTFIT_MATERIALS_VERSION) {
                for (PlayerStats stats : loaded.values()) {
                    migrateLegacyOutfit(stats);
                }
            }
            result.putAll(loaded);
            loadedVersion = storedVersion;
            if (result.isEmpty() && Files.exists(legacyFile) && !legacyImported()) {
                importLegacy(result);
            }
        } catch (Database.StorageException exception) {
            readFailed = true;
            plugin.getLogger().log(Level.SEVERE,
                    "Could not read " + database.describe() + "; keeping it untouched", exception);
            return Map.of();
        }
        return result;
    }

    /** Version the loaded data was written with; the current one for a new database. */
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
     * Versions 2 and 3 only added stored fields, so loading them migrates the
     * data in memory. Recording the current version here stops every later save
     * from writing the old marker forever and from running the outfit material
     * migration again; version 1 stays untouched so the pending XP-curve
     * migration can still run.
     */
    public void markSchemaCurrent() {
        if (loadedVersion > 1 && loadedVersion < VERSION) {
            loadedVersion = VERSION;
        }
    }

    /**
     * Exports the current rows to a YAML file before a one-time migration.
     * The database itself is not copied: this file is the readable restore
     * point the migration warning points at. Returns null when the export
     * failed, and a caller must not migrate without it.
     */
    public Path backup(String label) {
        if (readFailed) {
            return null;
        }
        String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now());
        Path backup = legacyFile.resolveSibling(label + "-" + stamp + ".yml");
        try {
            FileUtil.writeAtomic(backup, toYaml(readAll().values()));
            return backup;
        } catch (IOException | RuntimeException exception) {
            plugin.getLogger().log(Level.SEVERE, "Could not back up the stats database", exception);
            return null;
        }
    }

    public boolean isReadOnly() {
        return readFailed;
    }

    public void writeAsync(Collection<PlayerStats> players, Runnable onFailure) {
        if (readFailed) {
            plugin.getLogger().warning(
                    "Not saving stats because the database could not be read; fix it and restart");
            return;
        }
        long revisionNumber = revision.incrementAndGet();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (!writeAt(players, revisionNumber)) {
                onFailure.run();
            }
        });
    }

    /** Writes the rows now; false means the database was not updated. */
    public boolean saveNow(Collection<PlayerStats> players) {
        if (readFailed) {
            plugin.getLogger().warning(
                    "Not saving stats because the database could not be read; fix it and restart");
            return false;
        }
        return writeAt(players, revision.incrementAndGet());
    }

    private boolean writeAt(Collection<PlayerStats> players, long revisionNumber) {
        synchronized (ioLock) {
            if (revisionNumber <= persistedRevision.get()) {
                return true;
            }
            try {
                writeAll(players);
                persistedRevision.set(revisionNumber);
                return true;
            } catch (RuntimeException exception) {
                plugin.getLogger().log(Level.SEVERE,
                        "Could not write " + database.describe(), exception);
                return false;
            }
        }
    }

    private void writeAll(Collection<PlayerStats> players) {
        database.write(connection -> {
            try (Statement statement = connection.createStatement()) {
                for (String table : List.of("players", "player_records", "catch_history",
                        "species_records", "achievements", "quest_progress")) {
                    statement.executeUpdate("DELETE FROM " + table);
                }
            }
            try (PreparedStatement insertPlayer = connection.prepareStatement(INSERT_PLAYER);
                 PreparedStatement insertRecord = connection.prepareStatement(INSERT_RECORD);
                 PreparedStatement insertHistory = connection.prepareStatement(INSERT_HISTORY);
                 PreparedStatement insertSpecies = connection.prepareStatement(INSERT_SPECIES);
                 PreparedStatement insertAchievement = connection.prepareStatement(INSERT_ACHIEVEMENT);
                 PreparedStatement insertQuest = connection.prepareStatement(INSERT_QUEST)) {
                for (PlayerStats stats : players) {
                    String id = stats.uuid().toString();
                    insertPlayer.setString(1, id);
                    insertPlayer.setString(2, stats.name());
                    insertPlayer.setInt(3, stats.totalFish());
                    insertPlayer.setDouble(4, stats.totalWeight());
                    insertPlayer.setLong(5, stats.xp());
                    insertPlayer.setString(6, stats.rodName());
                    insertPlayer.setString(7, stats.rodLore());
                    insertPlayer.setInt(8, stats.lureLevel());
                    insertPlayer.setInt(9, stats.luckLevel());
                    insertPlayer.setInt(10, stats.weightLevel());
                    insertPlayer.setInt(11, stats.baitLevel());
                    insertPlayer.setInt(12, stats.alertsEnabled() ? 1 : 0);
                    insertPlayer.setLong(13, stats.coins());
                    insertPlayer.setInt(14, stats.currentStreak());
                    insertPlayer.setInt(15, stats.bestStreak());
                    insertPlayer.setInt(16, stats.prestige());
                    insertPlayer.setInt(17, stats.questsCompleted());
                    insertPlayer.setInt(18, stats.multiHookLevel());
                    insertPlayer.setInt(19, stats.outfitColor());
                    insertPlayer.setString(20, stats.outfitTrim());
                    insertPlayer.setString(21, stats.outfitMaterial());
                    insertPlayer.setString(22, join(stats.ownedTrims()));
                    insertPlayer.setString(23, join(stats.ownedMaterials()));
                    insertPlayer.addBatch();

                    bindRecord(insertRecord, id, "biggest", stats.biggest());
                    bindRecord(insertRecord, id, "smallest", stats.smallest());
                    bindRecord(insertRecord, id, "last", stats.last());

                    int seq = 0;
                    for (CatchRecord record : stats.history()) {
                        bindHistory(insertHistory, id, seq++, record);
                    }
                    for (SpeciesRecord record : stats.speciesRecords().values()) {
                        insertSpecies.setString(1, id);
                        insertSpecies.setString(2, record.speciesKey());
                        insertSpecies.setInt(3, record.count());
                        insertSpecies.setDouble(4, record.bestKg());
                        insertSpecies.setDouble(5, record.bestCm());
                        insertSpecies.setLong(6, record.firstAt());
                        insertSpecies.addBatch();
                    }
                    for (String achievement : stats.unlockedAchievements()) {
                        insertAchievement.setString(1, id);
                        insertAchievement.setString(2, achievement);
                        insertAchievement.addBatch();
                    }
                    for (Map.Entry<String, PlayerStats.QuestState> entry
                            : stats.questStates().entrySet()) {
                        insertQuest.setString(1, id);
                        insertQuest.setString(2, entry.getKey());
                        insertQuest.setInt(3, entry.getValue().progress());
                        insertQuest.setInt(4, entry.getValue().completed() ? 1 : 0);
                        insertQuest.addBatch();
                    }
                }
                insertPlayer.executeBatch();
                insertRecord.executeBatch();
                insertHistory.executeBatch();
                insertSpecies.executeBatch();
                insertAchievement.executeBatch();
                insertQuest.executeBatch();
            }
            database.setMeta(connection, META_VERSION, Integer.toString(loadedVersion));
            database.setMeta(connection, META_IMPORTED, "1");
            return null;
        });
    }

    private static void bindRecord(PreparedStatement statement, String uuid, String kind,
                                   CatchRecord record) throws SQLException {
        if (record == null) {
            return;
        }
        statement.setString(1, uuid);
        statement.setString(2, kind);
        statement.setString(3, record.speciesKey());
        statement.setString(4, record.speciesName());
        statement.setDouble(5, record.weightKg());
        statement.setDouble(6, record.lengthCm());
        statement.setString(7, record.spotId());
        statement.setString(8, record.spotName());
        statement.setLong(9, record.caughtAt());
        statement.setString(10, record.special() == null ? null : record.special().name());
        statement.addBatch();
    }

    private static void bindHistory(PreparedStatement statement, String uuid, int seq,
                                    CatchRecord record) throws SQLException {
        statement.setString(1, uuid);
        statement.setInt(2, seq);
        bindRecordColumns(statement, 3, record);
        statement.addBatch();
    }

    private static void bindRecordColumns(PreparedStatement statement, int first, CatchRecord record)
            throws SQLException {
        statement.setString(first, record.speciesKey());
        statement.setString(first + 1, record.speciesName());
        statement.setDouble(first + 2, record.weightKg());
        statement.setDouble(first + 3, record.lengthCm());
        statement.setString(first + 4, record.spotId());
        statement.setString(first + 5, record.spotName());
        statement.setLong(first + 6, record.caughtAt());
        statement.setString(first + 7, record.special() == null ? null : record.special().name());
    }

    private Map<UUID, PlayerStats> readAll() {
        return database.read(connection -> {
            Map<String, CatchRecord> records = new LinkedHashMap<>();
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("SELECT * FROM player_records")) {
                while (result.next()) {
                    records.put(result.getString("uuid") + "|" + result.getString("kind"),
                            readRecord(result));
                }
            }

            Map<UUID, List<CatchRecord>> history = new LinkedHashMap<>();
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery(
                         "SELECT * FROM catch_history ORDER BY uuid, seq")) {
                while (result.next()) {
                    UUID uuid = UUID.fromString(result.getString("uuid"));
                    history.computeIfAbsent(uuid, ignored -> new ArrayList<>()).add(readRecord(result));
                }
            }

            Map<UUID, Map<String, SpeciesRecord>> species = new LinkedHashMap<>();
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("SELECT * FROM species_records")) {
                while (result.next()) {
                    UUID uuid = UUID.fromString(result.getString("uuid"));
                    String key = result.getString("species");
                    species.computeIfAbsent(uuid, ignored -> new LinkedHashMap<>()).put(key,
                            new SpeciesRecord(key, result.getInt("count"), result.getDouble("best_kg"),
                                    result.getDouble("best_cm"), result.getLong("first_at")));
                }
            }

            Map<UUID, Set<String>> achievements = new LinkedHashMap<>();
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("SELECT * FROM achievements")) {
                while (result.next()) {
                    UUID uuid = UUID.fromString(result.getString("uuid"));
                    achievements.computeIfAbsent(uuid, ignored -> new LinkedHashSet<>())
                            .add(result.getString("id"));
                }
            }

            Map<UUID, Map<String, PlayerStats.QuestState>> quests = new LinkedHashMap<>();
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("SELECT * FROM quest_progress")) {
                while (result.next()) {
                    UUID uuid = UUID.fromString(result.getString("uuid"));
                    quests.computeIfAbsent(uuid, ignored -> new LinkedHashMap<>()).put(
                            result.getString("quest_id"),
                            new PlayerStats.QuestState(result.getInt("progress"),
                                    result.getInt("completed") != 0));
                }
            }

            Map<UUID, PlayerStats> players = new LinkedHashMap<>();
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("SELECT * FROM players ORDER BY name")) {
                while (result.next()) {
                    UUID uuid = UUID.fromString(result.getString("uuid"));
                    String base = uuid + "|";
                    PlayerStats stats = new PlayerStats(
                            uuid,
                            result.getString("name"),
                            result.getInt("total_fish"),
                            result.getDouble("total_weight"),
                            records.get(base + "biggest"),
                            records.get(base + "smallest"),
                            records.get(base + "last"),
                            result.getLong("xp"),
                            result.getString("rod_name"),
                            result.getString("rod_lore"),
                            result.getInt("lure_level"),
                            result.getInt("luck_level"),
                            result.getInt("weight_level"),
                            result.getInt("bait_level"),
                            result.getInt("alerts_enabled") != 0,
                            result.getLong("coins"),
                            result.getInt("current_streak"),
                            result.getInt("best_streak"),
                            history.getOrDefault(uuid, List.of()),
                            achievements.getOrDefault(uuid, Set.of()),
                            species.getOrDefault(uuid, Map.of()),
                            result.getInt("prestige"),
                            quests.getOrDefault(uuid, Map.of()),
                            result.getInt("quests_completed")
                    );
                    stats.setMultiHookLevel(result.getInt("multi_hook_level"));
                    stats.setOutfitColor(result.getInt("outfit_color"));
                    stats.setOutfitTrim(result.getString("outfit_trim"));
                    stats.setOutfitMaterial(result.getString("outfit_material"));
                    stats.setOwnedTrims(csv(result.getString("owned_trims")));
                    stats.setOwnedMaterials(csv(result.getString("owned_materials")));
                    players.put(uuid, stats);
                }
            }
            return players;
        });
    }

    /**
     * Before version 4, owning or wearing a trim also supplied the material it
     * was sold with. Carry those purchases over so an upgrade never removes an
     * outfit the player already paid for.
     */
    private static void migrateLegacyOutfit(PlayerStats stats) {
        for (String id : stats.ownedTrims()) {
            OutfitTrim trim = OutfitTrim.byId(id);
            if (trim != null) {
                stats.unlockMaterial(trim.legacyMaterial().id());
            }
        }
        OutfitTrim selected = OutfitTrim.byId(stats.outfitTrim());
        if (selected != null && stats.ownsTrim(selected.id())
                && stats.outfitMaterial().isBlank()) {
            stats.setOutfitMaterial(selected.legacyMaterial().id());
        }
    }

    private static CatchRecord readRecord(ResultSet result) throws SQLException {
        String species = result.getString("species");
        if (species == null) {
            return null;
        }
        return new CatchRecord(
                species,
                result.getString("species_name"),
                result.getDouble("weight"),
                result.getDouble("length"),
                result.getString("spot_id"),
                result.getString("spot_name"),
                result.getLong("caught_at"),
                readSpecial(result.getString("special"))
        );
    }

    private int readVersion() {
        String raw = database.read(connection -> database.meta(connection, META_VERSION));
        if (raw == null) {
            return VERSION;
        }
        try {
            return Math.max(1, Integer.parseInt(raw));
        } catch (NumberFormatException exception) {
            return VERSION;
        }
    }

    private boolean legacyImported() {
        return "1".equals(database.read(connection -> database.meta(connection, META_IMPORTED)));
    }

    private void importLegacy(Map<UUID, PlayerStats> result) {
        Legacy legacy = readLegacyFile();
        if (readFailed || legacy == null) {
            return;
        }
        loadedVersion = Math.max(1, legacy.version());
        result.putAll(legacy.players());
        try {
            writeAll(result.values());
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.SEVERE,
                    "Could not import stats.yml into " + database.describe()
                            + "; the YAML file is untouched", exception);
            return;
        }
        plugin.getLogger().info("Imported " + legacy.players().size()
                + " player(s) from stats.yml into " + database.describe());
    }

    private Legacy readLegacyFile() {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(legacyFile.toFile());
        } catch (IOException | InvalidConfigurationException exception) {
            readFailed = true;
            plugin.getLogger().log(Level.SEVERE,
                    "Could not read stats.yml; keeping it untouched", exception);
            return null;
        }
        int version = Math.max(1, yaml.getInt("version", 1));
        ConfigurationSection players = yaml.getConfigurationSection("players");
        Map<UUID, PlayerStats> result = new LinkedHashMap<>();
        if (players == null) {
            if (yaml.contains("players")) {
                readFailed = true;
                plugin.getLogger().severe(
                        "stats.yml has a non-section 'players' value; keeping it untouched");
                return null;
            }
            return new Legacy(result, version);
        }
        for (String key : players.getKeys(false)) {
            ConfigurationSection section = players.getConfigurationSection(key);
            try {
                if (section == null) {
                    plugin.getLogger().warning("Skipping invalid stats entry " + key
                            + " (not a section); the stats.yml file stays as it is");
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
                        readSpecies(section),
                        section.getInt("prestige", 0),
                        readQuests(section),
                        section.getInt("quests-completed", 0)
                );
                stats.setMultiHookLevel(section.getInt("multi-hook-level", 0));
                stats.setOutfitColor(section.getInt("outfit-color", 0));
                stats.setOutfitTrim(section.getString("outfit-trim", ""));
                stats.setOutfitMaterial(section.getString("outfit-material", ""));
                stats.setOwnedTrims(section.getStringList("owned-trims"));
                stats.setOwnedMaterials(section.getStringList("owned-materials"));
                if (version < OUTFIT_MATERIALS_VERSION) {
                    migrateLegacyOutfit(stats);
                }
                result.put(uuid, stats);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Skipping invalid stats entry " + key + ": "
                        + exception.getMessage() + "; the stats.yml file stays as it is");
            }
        }
        return new Legacy(result, version);
    }

    private record Legacy(Map<UUID, PlayerStats> players, int version) {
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

    private static Map<String, PlayerStats.QuestState> readQuests(ConfigurationSection section) {
        ConfigurationSection entries = section.getConfigurationSection("quests");
        if (entries == null) {
            return Map.of();
        }
        Map<String, PlayerStats.QuestState> result = new LinkedHashMap<>();
        for (String key : entries.getKeys(false)) {
            ConfigurationSection entry = entries.getConfigurationSection(key);
            if (entry == null) {
                continue;
            }
            result.put(key, new PlayerStats.QuestState(
                    entry.getInt("progress", 0),
                    entry.getBoolean("completed", false)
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

    private static List<String> csv(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String part : value.split(",")) {
            if (!part.isBlank()) {
                result.add(part.trim());
            }
        }
        return result;
    }

    private static String join(Set<String> values) {
        return String.join(",", values);
    }

    private static double doubleValue(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0;
    }

    private static long longValue(Object value) {
        return value instanceof Number number ? number.longValue() : 0;
    }

    /** A readable YAML copy of the rows, used for migration backups only. */
    public String toYaml(Collection<PlayerStats> players) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("version", loadedVersion);
        for (PlayerStats stats : players) {
            String base = "players." + stats.uuid() + ".";
            yaml.set(base + "name", stats.name());
            yaml.set(base + "total", stats.totalFish());
            yaml.set(base + "total-weight", stats.totalWeight());
            yaml.set(base + "xp", stats.xp());
            yaml.set(base + "coins", stats.coins());
            yaml.set(base + "current-streak", stats.currentStreak());
            yaml.set(base + "best-streak", stats.bestStreak());
            yaml.set(base + "prestige", stats.prestige());
            yaml.set(base + "quests-completed", stats.questsCompleted());
            for (Map.Entry<String, PlayerStats.QuestState> entry : stats.questStates().entrySet()) {
                String questBase = base + "quests." + entry.getKey() + ".";
                yaml.set(questBase + "progress", entry.getValue().progress());
                yaml.set(questBase + "completed", entry.getValue().completed());
            }
            yaml.set(base + "rod-name", stats.rodName());
            yaml.set(base + "rod-lore", stats.rodLore());
            yaml.set(base + "lure-level", stats.lureLevel());
            yaml.set(base + "luck-level", stats.luckLevel());
            yaml.set(base + "weight-level", stats.weightLevel());
            yaml.set(base + "multi-hook-level", stats.multiHookLevel());
            yaml.set(base + "outfit-color", stats.outfitColor());
            yaml.set(base + "outfit-trim", stats.outfitTrim());
            yaml.set(base + "outfit-material", stats.outfitMaterial());
            if (!stats.ownedTrims().isEmpty()) {
                yaml.set(base + "owned-trims", new ArrayList<>(stats.ownedTrims()));
            }
            if (!stats.ownedMaterials().isEmpty()) {
                yaml.set(base + "owned-materials", new ArrayList<>(stats.ownedMaterials()));
            }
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
}
