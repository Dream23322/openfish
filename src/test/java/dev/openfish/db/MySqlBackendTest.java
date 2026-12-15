package dev.openfish.db;

import ch.vorburger.mariadb4j.DB;
import ch.vorburger.mariadb4j.DBConfigurationBuilder;
import dev.openfish.OpenFishPlugin;
import dev.openfish.fishing.SpecialFish;
import dev.openfish.spot.Spot;
import dev.openfish.spot.SpotShape;
import dev.openfish.spot.SpotStore;
import dev.openfish.stats.CatchRecord;
import dev.openfish.stats.PlayerStats;
import dev.openfish.stats.StatsStore;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs the plugin's MySQL backend against a real MariaDB server.
 *
 * <p>MariaDB4j starts the server from a bundled binary on an arbitrary free
 * port, so the test needs no installed database and no Docker. The plugin is
 * booted with the same {@code database} block an admin would write, which means
 * the connection URL, the bundled driver inside the shaded jar, the generated
 * DDL, the {@code ON DUPLICATE KEY UPDATE} meta write and a save/restart cycle
 * are all real. Every other OpenFish test stays on SQLite.</p>
 *
 * <p>The binary dependency is {@code mariaDB4j-db-winx64}, so the test skips on
 * another operating system instead of failing: add the matching
 * {@code mariaDB4j-db-<platform>} test dependency to run it there.</p>
 */
class MySqlBackendTest {
    private static final String DATABASE = "openfish_test";
    private static final String HOST = "127.0.0.1";
    private static final UUID ANGLER = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final long CAUGHT_AT = 1_700_000_000_123L;

    private static DB maria;
    private static int port;

    private ServerMock bukkit;
    private OpenFishPlugin plugin;
    private final List<String> console = new ArrayList<>();
    private final List<String> severe = new ArrayList<>();

    @BeforeAll
    static void startMariaDb() throws Exception {
        assumeTrue(System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows"),
                "the bundled MariaDB binary is Windows-only; add mariaDB4j-db-<platform> to run this test here");
        DBConfigurationBuilder config = DBConfigurationBuilder.newBuilder();
        config.setPort(0);
        config.setSecurityDisabled(true);
        maria = DB.newEmbeddedDB(config.build());
        maria.start();
        maria.createDB(DATABASE, "root", "");
        port = config.getPort();
    }

    @AfterAll
    static void stopMariaDb() throws Exception {
        if (maria != null) {
            maria.stop();
            maria = null;
        }
    }

    /** Each test starts from an empty schema, so one test cannot seed another. */
    @BeforeEach
    void resetSchema() throws SQLException {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS `" + DATABASE + "`");
            statement.execute("CREATE DATABASE `" + DATABASE + "`");
        }
    }

    @AfterEach
    void tearDown() {
        if (MockBukkit.isMocked()) {
            MockBukkit.unmock();
        }
        console.clear();
        severe.clear();
    }

    private void assertNoSevere() {
        assertTrue(severe.isEmpty(), "the boot must not log SEVERE, saw " + severe);
    }

    private String questAnswer(PlayerMock player) {
        assertTrue(Bukkit.dispatchCommand(player, "openfish quests"),
                "the quests command has to be registered");
        var message = player.nextComponentMessage();
        assertNotNull(message, "the quests command has to answer");
        return PlainTextComponentSerializer.plainText().serialize(message);
    }

    @Test
    void thePluginCreatesItsTablesOnTheServerAndNamesTheBackend() throws Exception {
        boot(mysqlConfig("disable", false));

        assertTrue(console.contains("Storage backend: the MySQL database '" + DATABASE
                        + "' on " + HOST + ":" + port),
                "the console has to name the MySQL backend, saw " + console);

        try (Connection connection = connect()) {
            assertEquals(Set.of("meta", "players", "player_records", "catch_history",
                            "species_records", "achievements", "spots", "leaderboards",
                            "quest_progress"),
                    tables(connection), "the plugin has to create every table on the server");

            // Types MySQL only accepts in this form: a TEXT primary key or a
            // 32-bit timestamp column would have failed or truncated.
            assertEquals("varchar", columnType(connection, "players", "uuid"));
            assertEquals(36, columnLength(connection, "players", "uuid"));
            assertEquals("bigint", columnType(connection, "players", "xp"));
            assertEquals("bigint", columnType(connection, "players", "coins"));
            assertEquals("varchar", columnType(connection, "player_records", "kind"));
            assertEquals(16, columnLength(connection, "player_records", "kind"));
            assertEquals("bigint", columnType(connection, "catch_history", "caught_at"));
            assertEquals("bigint", columnType(connection, "species_records", "first_at"));
            assertEquals("bigint", columnType(connection, "spots", "created_at"));
            assertEquals("mediumtext", columnType(connection, "spots", "cells"));
            assertEquals("varchar", columnType(connection, "meta", "key"));
            assertEquals(64, columnLength(connection, "meta", "key"));
            assertEquals("PRI", columnKey(connection, "players", "uuid"));
            assertEquals("PRI", columnKey(connection, "meta", "key"));

            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery(
                         "SELECT ENGINE, TABLE_COLLATION FROM information_schema.TABLES "
                                 + "WHERE TABLE_SCHEMA = DATABASE()")) {
                int seen = 0;
                while (result.next()) {
                    seen++;
                    assertEquals("InnoDB", result.getString(1));
                    assertTrue(result.getString(2).startsWith("utf8mb4"),
                            "table collation has to keep non-ASCII text, saw " + result.getString(2));
                }
                assertEquals(9, seen, "every table has to be checked");
            }
        }

        // The plugin's own connection has to be unencrypted, because
        // ssl-mode is disable.
        Database database = new Database(plugin);
        assertEquals("", database.read(connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'")) {
                return result.next() ? result.getString(2) : null;
            }
        }), "ssl-mode: disable has to reach the driver");
        assertTrue(console.stream().noneMatch(line -> line.contains("Could not read")),
                "a reachable server must not put the stores in read-only mode, saw " + console);
    }

    /**
     * The same upgrade as the SQLite boot test, on the MySQL backend: a players
     * table written before quests existed has no {@code quests_completed} and
     * no quest table. The plugin has to ALTER it and create the table.
     */
    @Test
    void anOldPlayersTableGainsTheQuestColumnOnMysql() throws Exception {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE players ("
                    + "uuid VARCHAR(36) PRIMARY KEY,"
                    + "name VARCHAR(32) NOT NULL DEFAULT '?',"
                    + "total_fish INT NOT NULL DEFAULT 0,"
                    + "total_weight DOUBLE NOT NULL DEFAULT 0,"
                    + "xp BIGINT NOT NULL DEFAULT 0,"
                    + "rod_name VARCHAR(64) NOT NULL DEFAULT '',"
                    + "rod_lore VARCHAR(255) NOT NULL DEFAULT '',"
                    + "lure_level INT NOT NULL DEFAULT 0,"
                    + "luck_level INT NOT NULL DEFAULT 0,"
                    + "weight_level INT NOT NULL DEFAULT 0,"
                    + "bait_level INT NOT NULL DEFAULT 1,"
                    + "alerts_enabled INT NOT NULL DEFAULT 0,"
                    + "coins BIGINT NOT NULL DEFAULT 0,"
                    + "current_streak INT NOT NULL DEFAULT 0,"
                    + "best_streak INT NOT NULL DEFAULT 0,"
                    + "prestige INT NOT NULL DEFAULT 0)");
            statement.execute("INSERT INTO players (uuid, name, xp, coins, prestige) VALUES ('"
                    + ANGLER + "', 'OldAngler', 5000, 900, 2)");
        }

        boot(mysqlConfig("disable", false));

        assertFalse(plugin.stats().isReadOnly(), "the migration must leave the store writable");
        PlayerStats stats = plugin.stats().get(ANGLER);
        assertNotNull(stats, "the old row has to load after the ALTER");
        assertEquals(2, stats.prestige());
        assertEquals(900, stats.coins());
        assertEquals(0, stats.questsCompleted());
        try (Connection connection = connect()) {
            assertEquals("int", columnType(connection, "players", "quests_completed"));
            assertTrue(tables(connection).contains("quest_progress"));
            assertEquals("varchar", columnType(connection, "quest_progress", "quest_id"));
        }

        stats.setQuestState("d20000-0", 7, false);
        stats.incrementQuestsCompleted();
        plugin.stats().markDirty();
        assertTrue(plugin.stats().saveNow(), "the migrated schema has to accept a write");
        plugin.stats().load();
        assertEquals(7, plugin.stats().get(ANGLER).questState("d20000-0").progress());
        assertEquals(1, plugin.stats().get(ANGLER).questsCompleted());
    }

    /** The same three boots as the SQLite proof, on the MySQL backend. */
    @Test
    void aFreshMysqlInstallBootsAndAnswersTheQuestCommand() throws Exception {
        boot(mysqlConfig("disable", false));
        assertNoSevere();
        assertFalse(plugin.stats().isReadOnly(), "a fresh MySQL install has to be writable");
        assertFalse(plugin.quests().active().isEmpty(), "a fresh install has quests");

        try (Connection connection = connect()) {
            assertTrue(tables(connection).containsAll(Set.of("players", "quest_progress")));
            assertEquals("int", columnType(connection, "players", "quests_completed"));
            assertEquals("int", columnType(connection, "players", "prestige"));
            System.out.println("[mariadb-proof] fresh install: tables=" + tables(connection));
        }

        PlayerMock player = bukkit.addPlayer("Fresh");
        String answer = questAnswer(player);
        assertTrue(answer.contains("Fishing Quests"), "saw " + answer);
        System.out.println("[mariadb-proof] fresh install: quests="
                + plugin.quests().active().size() + ", answer=" + answer);
    }

    @Test
    void anOldMysqlInstallGainsTheQuestSchemaAndTheNewDefaults() throws Exception {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE players ("
                    + "uuid VARCHAR(36) PRIMARY KEY,"
                    + "name VARCHAR(32) NOT NULL DEFAULT '?',"
                    + "total_fish INT NOT NULL DEFAULT 0,"
                    + "total_weight DOUBLE NOT NULL DEFAULT 0,"
                    + "xp BIGINT NOT NULL DEFAULT 0,"
                    + "rod_name VARCHAR(64) NOT NULL DEFAULT '',"
                    + "rod_lore VARCHAR(255) NOT NULL DEFAULT '',"
                    + "lure_level INT NOT NULL DEFAULT 0,"
                    + "luck_level INT NOT NULL DEFAULT 0,"
                    + "weight_level INT NOT NULL DEFAULT 0,"
                    + "bait_level INT NOT NULL DEFAULT 1,"
                    + "alerts_enabled INT NOT NULL DEFAULT 0,"
                    + "coins BIGINT NOT NULL DEFAULT 0,"
                    + "current_streak INT NOT NULL DEFAULT 0,"
                    + "best_streak INT NOT NULL DEFAULT 0,"
                    + "prestige INT NOT NULL DEFAULT 0)");
            statement.execute("INSERT INTO players (uuid, name, xp, coins, prestige) VALUES ('"
                    + ANGLER + "', 'OldAngler', 5000, 900, 2)");
        }

        boot(legacyConfig() + "\n" + databaseBlock("mysql", "disable", false));
        assertNoSevere();
        assertFalse(plugin.stats().isReadOnly(), "the migration must leave the store writable");

        PlayerStats old = plugin.stats().get(ANGLER);
        assertNotNull(old, "the old row has to load after the migration");
        assertEquals("OldAngler", old.name());
        assertEquals(2, old.prestige());
        assertEquals(900, old.coins());

        YamlConfiguration upgraded = new YamlConfiguration();
        upgraded.load(plugin.getDataFolder().toPath().resolve("config.yml").toFile());
        assertTrue(upgraded.getBoolean("quests.enabled", false),
                "the old config has to gain quests.enabled");
        assertEquals(0.35, upgraded.getDouble("rods.catch-xp-multiplier", 1.0), 1e-9,
                "the old config has to gain the slower catch XP default");
        assertFalse(upgraded.getString("messages.quests-header", "").isBlank(),
                "the old config has to gain the quest messages");

        try (Connection connection = connect()) {
            assertTrue(columns(connection, "players").contains("quests_completed"),
                    "the players table has to gain the quest column");
            assertTrue(tables(connection).contains("quest_progress"),
                    "the quest table has to be created");
        }

        old.setQuestState("d20000-0", 5, false);
        plugin.stats().markDirty();
        assertTrue(plugin.stats().saveNow(), "the migrated schema has to accept a write");
        plugin.stats().load();
        assertEquals(5, plugin.stats().get(ANGLER).questState("d20000-0").progress());

        PlayerMock player = bukkit.addPlayer("OldAngler");
        String answer = questAnswer(player);
        assertTrue(answer.contains("Fishing Quests"), "saw " + answer);
        System.out.println("[mariadb-proof] upgrade: quests.enabled=true, catch-xp-multiplier="
                + upgraded.getDouble("rods.catch-xp-multiplier") + ", answer=" + answer);
    }

    @Test
    void questsDisabledOnMysqlBootsCleanly() throws Exception {
        boot(mysqlConfig("disable", false) + "quests:\n  enabled: false\n");
        assertNoSevere();
        assertFalse(plugin.stats().isReadOnly(), "disabling quests must not disturb the store");
        assertTrue(plugin.quests().active().isEmpty(), "no quests may exist when disabled");

        PlayerMock player = bukkit.addPlayer("Off");
        String answer = questAnswer(player);
        assertTrue(answer.contains("turned off"), "saw " + answer);
        System.out.println("[mariadb-proof] quests disabled: answer=" + answer);
    }

    @Test
    void statsSurviveARestartAndTheMetaUpsertTakesTheUpdatePath() throws Exception {
        boot(mysqlConfig("disable", false));
        assertFalse(plugin.stats().isReadOnly(), "the server is reachable, so stats must be writable");

        PlayerStats stats = plugin.stats().getOrCreate(ANGLER, "Angler");
        stats.setXp(13_125);
        stats.addCoins(900);
        stats.setLureLevel(3);
        stats.setRodName("Rod of Tests");
        stats.setRodLore("Köder ⚓");
        stats.setAlertsEnabled(true);
        stats.setBaitLevel(4);
        stats.add(new CatchRecord("cod", "Cod", 1.2345, 32.5, "pond01", "Pond", CAUGHT_AT,
                SpecialFish.NEMO), "Angler", 30);
        stats.recordSpecies("cod", 1.2345, 32.5, CAUGHT_AT);
        stats.unlockAchievement("first_catch");
        plugin.stats().saveNow();

        // The second and third writes run the meta insert again; with a plain
        // INSERT the duplicate primary key would fail here.
        plugin.stats().saveNow();
        plugin.stats().saveNow();

        Database database = new Database(plugin);
        database.write(connection -> {
            database.setMeta(connection, "probe", "one");
            return null;
        });
        database.write(connection -> {
            database.setMeta(connection, "probe", "two");
            return null;
        });
        assertEquals("two", database.read(connection -> database.meta(connection, "probe")),
                "the second write has to update the row");
        assertEquals(1L, database.read(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM `meta` WHERE `key` = 'probe'");
                 ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }).longValue(), "the upsert must leave one row, not throw a duplicate key error");

        MockBukkit.unmock();
        boot(mysqlConfig("disable", false));

        PlayerStats reloaded = plugin.stats().get(ANGLER);
        assertNotNull(reloaded, "the saved player has to load from the server");
        assertEquals("Angler", reloaded.name());
        assertEquals(13_125, reloaded.xp());
        assertEquals(900, reloaded.coins());
        assertEquals(3, reloaded.lureLevel());
        assertEquals("Rod of Tests", reloaded.rodName());
        assertEquals("Köder ⚓", reloaded.rodLore(), "the connection has to keep non-ASCII text");
        assertTrue(reloaded.alertsEnabled());
        assertEquals(4, reloaded.baitLevel());
        assertEquals(1, reloaded.totalFish());
        assertEquals(1.2345, reloaded.totalWeight(), 1e-9);
        assertEquals(1, reloaded.currentStreak());
        assertEquals(1, reloaded.bestStreak());
        assertEquals(CAUGHT_AT, reloaded.biggest().caughtAt(),
                "a millisecond timestamp has to survive a 64-bit column");
        assertEquals("cod", reloaded.biggest().speciesKey());
        assertEquals(SpecialFish.NEMO, reloaded.last().special());
        assertEquals(1, reloaded.history().size());
        assertEquals(1, reloaded.speciesRecord("cod").count());
        assertEquals(1.2345, reloaded.speciesRecord("cod").bestKg(), 1e-9);
        assertTrue(reloaded.hasAchievement("first_catch"));
        assertEquals(StatsStore.VERSION, plugin.stats().loadedVersion(),
                "the meta version has to come back from the server");
    }

    @Test
    void spotsSurviveARestartWithTheirCellsAndMillisecondTimestamp() throws Exception {
        boot(mysqlConfig("disable", false), "world");
        World world = bukkit.getWorld("world");
        Spot spot = new Spot("pond01", "Pond", "world",
                0, 62, 0, 0, 62, 0, new long[]{1L}, 1, 77, SpotShape.FLOOD,
                ANGLER, "Angler", CAUGHT_AT,
                new Location(world, 0.5, 63.0, 0.5, 90.0f, 15.0f), false);
        new SpotStore(plugin).saveNow(List.of(spot));
        // The manager owns the spots it saves again on shutdown, so it has to
        // hold this one the way a real create would leave it.
        plugin.spots().load();
        assertEquals(1, plugin.spots().count(), "the row has to load back from the server");

        MockBukkit.unmock();
        boot(mysqlConfig("disable", false), "world");
        assertEquals(1, plugin.spots().count(), "the server has to keep the saved spot");

        Spot reloaded = plugin.spots().find("pond01");
        assertNotNull(reloaded, "the saved spot has to load from the server");
        assertEquals("Pond", reloaded.name());
        assertEquals("world", reloaded.worldName());
        assertEquals(77, reloaded.quality());
        assertEquals(1, reloaded.volume());
        assertEquals(SpotShape.FLOOD, reloaded.shape());
        assertEquals(ANGLER, reloaded.createdBy());
        assertEquals("Angler", reloaded.createdByName());
        assertEquals(CAUGHT_AT, reloaded.createdAt());
        assertEquals(spot.encodeCells(), reloaded.encodeCells(), "the cell bitset has to survive");
        assertTrue(reloaded.contains("world", 0, 62, 0));
        assertFalse(reloaded.enabled());
        assertEquals(0.5, reloaded.home().getX(), 1e-9);
        assertEquals(63.0, reloaded.home().getY(), 1e-9);
        assertEquals(90.0f, reloaded.home().getYaw(), 1e-4);
        assertEquals(15.0f, reloaded.home().getPitch(), 1e-4);
    }

    @Test
    void leaderboardsAreStoredInTheServerAndReload() throws Exception {
        boot(mysqlConfig("disable", false));
        // The legacy file is the only public way to seed boards without a
        // TextDisplay entity; the rows still go through the real save path.
        Files.writeString(plugin.getDataFolder().toPath().resolve("leaderboards.yml"),
                "boards:\n"
                        + "  board001:\n"
                        + "    type: TOTAL_FISH\n"
                        + "    world: world\n"
                        + "    x: 12.5\n"
                        + "    y: 100.0\n"
                        + "    z: -3.5\n",
                StandardCharsets.UTF_8);
        plugin.leaderboards().load();
        assertEquals(List.of("board001"), plugin.leaderboards().ids());

        Database database = new Database(plugin);
        assertEquals(List.of("board001|TOTAL_FISH|world|12.5|100.0|-3.5"), boardRows(database));

        MockBukkit.unmock();
        boot(mysqlConfig("disable", false));

        assertEquals(List.of("board001"), plugin.leaderboards().ids(),
                "the board has to come back from the server");
        assertEquals(List.of("board001|TOTAL_FISH|world|12.5|100.0|-3.5"),
                boardRows(new Database(plugin)));
    }

    @Test
    void theMariadbTypeNameSelectsTheSameBackend() throws Exception {
        boot(backendConfig("mariadb", "disable", false));

        assertFalse(plugin.stats().isReadOnly(), "database.type: mariadb has to reach the same server");
        assertTrue(console.contains("Storage backend: the MySQL database '" + DATABASE
                        + "' on " + HOST + ":" + port),
                "the mariadb alias has to name the backend too, saw " + console);
    }

    @Test
    void anUnknownSslModeWarnsAndFallsBackWhileTheKeyOptionIsAccepted() throws Exception {
        boot(mysqlConfig("bogus", true));

        assertTrue(console.stream().anyMatch(line -> line.contains("Unknown database.mysql.ssl-mode")),
                "a bad ssl-mode has to be reported, saw " + console);
        assertFalse(plugin.stats().isReadOnly(),
                "the fallback has to leave a working connection, so allow-public-key-retrieval is accepted");
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(
                "jdbc:mariadb://" + HOST + ":" + port + "/" + DATABASE, "root", "");
    }

    private static String mysqlConfig(String sslMode, boolean allowPublicKey) {
        return backendConfig("mysql", sslMode, allowPublicKey);
    }

    private static String backendConfig(String type, String sslMode, boolean allowPublicKey) {
        return databaseBlock(type, sslMode, allowPublicKey)
                + "rods:\n"
                + "  max-level: 100\n";
    }

    private static String databaseBlock(String type, String sslMode, boolean allowPublicKey) {
        return "database:\n"
                + "  type: " + type + "\n"
                + "  mysql:\n"
                + "    host: " + HOST + "\n"
                + "    port: " + port + "\n"
                + "    database: " + DATABASE + "\n"
                + "    user: root\n"
                + "    password: \"\"\n"
                + "    ssl-mode: " + sslMode + "\n"
                + "    allow-public-key-retrieval: " + allowPublicKey + "\n";
    }

    /** The 1.0 config, which predates quests and the catch XP multiplier. */
    private static String legacyConfig() throws IOException {
        try (InputStream stream = MySqlBackendTest.class.getClassLoader()
                .getResourceAsStream("legacy-config-1.0.yml")) {
            assertNotNull(stream, "the legacy config fixture must be on the test classpath");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Set<String> columns(Connection connection, String table) throws SQLException {
        Set<String> names = new HashSet<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COLUMN_NAME FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?")) {
            statement.setString(1, table);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    names.add(result.getString(1).toLowerCase(Locale.ROOT));
                }
            }
        }
        return names;
    }

    /**
     * Boots OpenFish on a fresh mock server with the config written first, and
     * collects what reaches the console so the backend line can be asserted.
     */
    private void boot(String config, String... worlds) throws IOException {
        bukkit = MockBukkit.mock();
        for (String world : worlds) {
            bukkit.addSimpleWorld(world);
        }
        Path folder = bukkit.getPluginsFolder().toPath().resolve(dataFolderName());
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("config.yml"), config, StandardCharsets.UTF_8);

        Logger root = Logger.getLogger("");
        Handler capture = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getMessage() != null) {
                    console.add(record.getMessage());
                }
                if (record.getLevel().intValue() >= Level.SEVERE.intValue()) {
                    severe.add(record.getMessage()
                            + (record.getThrown() == null ? "" : " :: " + record.getThrown()));
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        root.addHandler(capture);
        try {
            plugin = MockBukkit.load(OpenFishPlugin.class);
        } finally {
            root.removeHandler(capture);
        }
    }

    /** MockBukkit names the data folder after {@code name-version}. */
    private static String dataFolderName() throws IOException {
        try (InputStream stream = MySqlBackendTest.class.getClassLoader()
                .getResourceAsStream("plugin.yml")) {
            assertNotNull(stream, "plugin.yml must be on the test classpath");
            YamlConfiguration description = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
            return description.getString("name") + "-" + description.getString("version");
        }
    }

    private static Set<String> tables(Connection connection) throws SQLException {
        Set<String> names = new HashSet<>();
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SHOW TABLES")) {
            while (result.next()) {
                names.add(result.getString(1).toLowerCase(Locale.ROOT));
            }
        }
        return names;
    }

    private static String columnType(Connection connection, String table, String column)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT DATA_TYPE FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?")) {
            statement.setString(1, table);
            statement.setString(2, column);
            try (ResultSet result = statement.executeQuery()) {
                assertTrue(result.next(), "missing column " + table + "." + column);
                return result.getString(1).toLowerCase(Locale.ROOT);
            }
        }
    }

    private static int columnLength(Connection connection, String table, String column)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?")) {
            statement.setString(1, table);
            statement.setString(2, column);
            try (ResultSet result = statement.executeQuery()) {
                assertTrue(result.next(), "missing column " + table + "." + column);
                return result.getInt(1);
            }
        }
    }

    private static String columnKey(Connection connection, String table, String column)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COLUMN_KEY FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?")) {
            statement.setString(1, table);
            statement.setString(2, column);
            try (ResultSet result = statement.executeQuery()) {
                assertTrue(result.next(), "missing column " + table + "." + column);
                return result.getString(1);
            }
        }
    }

    private static List<String> boardRows(Database database) {
        return database.read(connection -> {
            List<String> rows = new ArrayList<>();
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery(
                         "SELECT id, type, world, x, y, z FROM `leaderboards` ORDER BY id")) {
                while (result.next()) {
                    rows.add(result.getString(1) + "|" + result.getString(2) + "|"
                            + result.getString(3) + "|" + result.getDouble(4) + "|"
                            + result.getDouble(5) + "|" + result.getDouble(6));
                }
            }
            return rows;
        });
    }
}
