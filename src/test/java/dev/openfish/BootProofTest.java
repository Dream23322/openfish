package dev.openfish;

import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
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

/**
 * One sitting, three boots: a clean install, an install that upgrades from the
 * previous release (old {@code config.yml} and old {@code openfish.db}), and a
 * clean install with quests turned off.
 *
 * <p>Each test prints a short proof line so the boot can be read from the test
 * log, and each asserts that nothing was logged at SEVERE.</p>
 */
class BootProofTest {
    private static final String OLD_PLAYER = "11111111-2222-3333-4444-555555555555";

    private ServerMock server;
    private OpenFishPlugin plugin;
    private final List<LogRecord> severe = new ArrayList<>();
    private Handler capture;

    @BeforeEach
    void captureSevere() {
        capture = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.SEVERE.intValue()) {
                    severe.add(record);
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger.getLogger("").addHandler(capture);
    }

    @AfterEach
    void tearDown() {
        Logger.getLogger("").removeHandler(capture);
        if (MockBukkit.isMocked()) {
            MockBukkit.unmock();
        }
    }

    private void assertCleanBoot() {
        assertTrue(plugin.isEnabled(), "the plugin has to enable");
        assertFalse(plugin.stats().isReadOnly(), "the store has to stay writable");
        assertTrue(severe.isEmpty(), "nothing may be logged at SEVERE: " + severe);
    }

    private static String dataFolderName() throws IOException {
        try (InputStream stream = BootProofTest.class.getClassLoader()
                .getResourceAsStream("plugin.yml")) {
            assertNotNull(stream, "plugin.yml must be on the test classpath");
            YamlConfiguration description = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
            return description.getString("name") + "-" + description.getString("version");
        }
    }

    private static String legacyConfig() throws IOException {
        try (InputStream stream = BootProofTest.class.getClassLoader()
                .getResourceAsStream("legacy-config-1.0.yml")) {
            assertNotNull(stream, "the legacy config fixture must be on the test classpath");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String questAnswer(PlayerMock player) {
        assertTrue(Bukkit.dispatchCommand(player, "openfish quests"),
                "the quests command has to be registered");
        var answer = player.nextComponentMessage();
        assertNotNull(answer, "the quests command has to answer");
        return PlainTextComponentSerializer.plainText().serialize(answer);
    }

    @Test
    void aFreshInstallBootsAndAnswersTheQuestCommand() throws Exception {
        server = MockBukkit.mock();
        Path folder = server.getPluginsFolder().toPath().resolve(dataFolderName());

        plugin = MockBukkit.load(OpenFishPlugin.class);
        assertCleanBoot();

        assertFalse(plugin.quests().active().isEmpty(), "a fresh install has quests");
        PlayerMock player = server.addPlayer("Fresh");
        String answer = questAnswer(player);

        Path file = folder.resolve("openfish.db");
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + file.toAbsolutePath().toString())) {
            Set<String> tables = tables(connection);
            assertTrue(tables.contains("players"));
            assertTrue(tables.contains("quest_progress"));
            assertTrue(columns(connection, "players").contains("prestige"));
            assertTrue(columns(connection, "players").contains("quests_completed"));
            System.out.println("[boot-proof] fresh install: tables=" + tables);
        }

        assertTrue(answer.contains("Fishing Quests"), "saw " + answer);
        System.out.println("[boot-proof] fresh install: quests=" + plugin.quests().active().size()
                + ", answer=" + answer);
    }

    @Test
    void anOldInstallMigratesBothTheConfigAndTheDatabase() throws Exception {
        server = MockBukkit.mock();
        Path folder = server.getPluginsFolder().toPath().resolve(dataFolderName());
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("config.yml"), legacyConfig(), StandardCharsets.UTF_8);
        seedOldDatabase(folder.resolve("openfish.db"));

        plugin = MockBukkit.load(OpenFishPlugin.class);
        assertCleanBoot();

        PlayerStats old = plugin.stats().get(UUID.fromString(OLD_PLAYER));
        assertNotNull(old, "the old row has to load after the migration");
        assertEquals("OldAngler", old.name());
        assertEquals(2, old.prestige());

        YamlConfiguration upgraded = new YamlConfiguration();
        upgraded.load(folder.resolve("config.yml").toFile());
        assertTrue(upgraded.getBoolean("quests.enabled", false),
                "the old config has to gain quests.enabled");
        assertEquals(0.35, upgraded.getDouble("rods.catch-xp-multiplier", 1.0), 1e-9,
                "the old config has to gain the slower catch XP default");
        assertFalse(upgraded.getString("messages.quests-header", "").isBlank(),
                "the old config has to gain the quest messages");
        System.out.println("[boot-proof] upgrade: quests.enabled="
                + upgraded.getBoolean("quests.enabled") + ", catch-xp-multiplier="
                + upgraded.getDouble("rods.catch-xp-multiplier"));

        Path file = folder.resolve("openfish.db");
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + file.toAbsolutePath().toString())) {
            assertTrue(tables(connection).contains("quest_progress"),
                    "the quest table has to be created");
            assertTrue(columns(connection, "players").contains("quests_completed"),
                    "the players table has to gain the quest column");
            System.out.println("[boot-proof] upgrade: players columns="
                    + columns(connection, "players"));
        }

        old.setQuestState("d20000-0", 3, false);
        plugin.stats().markDirty();
        assertTrue(plugin.stats().saveNow(), "the migrated schema has to accept a write");
        plugin.stats().load();
        assertEquals(3, plugin.stats().get(UUID.fromString(OLD_PLAYER))
                .questState("d20000-0").progress());

        PlayerMock player = server.addPlayer("OldAngler");
        String answer = questAnswer(player);
        assertTrue(answer.contains("Fishing Quests"), "saw " + answer);
        System.out.println("[boot-proof] upgrade: quest answer=" + answer);
    }

    @Test
    void disabledQuestsBootAndTheCommandExplains() throws Exception {
        server = MockBukkit.mock();
        Path folder = server.getPluginsFolder().toPath().resolve(dataFolderName());
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("config.yml"),
                "quests:\n  enabled: false\n", StandardCharsets.UTF_8);

        plugin = MockBukkit.load(OpenFishPlugin.class);
        assertCleanBoot();

        assertTrue(plugin.quests().active().isEmpty(), "no quests may exist when disabled");
        PlayerMock player = server.addPlayer("Off");
        String answer = questAnswer(player);
        assertTrue(answer.contains("turned off"), "saw " + answer);
        System.out.println("[boot-proof] quests disabled: answer=" + answer);
    }

    private static void seedOldDatabase(Path file) throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + file.toAbsolutePath().toString());
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE players (
                        uuid TEXT PRIMARY KEY,
                        name TEXT NOT NULL DEFAULT '?',
                        total_fish INTEGER NOT NULL DEFAULT 0,
                        total_weight REAL NOT NULL DEFAULT 0,
                        xp INTEGER NOT NULL DEFAULT 0,
                        rod_name TEXT NOT NULL DEFAULT '',
                        rod_lore TEXT NOT NULL DEFAULT '',
                        lure_level INTEGER NOT NULL DEFAULT 0,
                        luck_level INTEGER NOT NULL DEFAULT 0,
                        weight_level INTEGER NOT NULL DEFAULT 0,
                        bait_level INTEGER NOT NULL DEFAULT 1,
                        alerts_enabled INTEGER NOT NULL DEFAULT 0,
                        coins INTEGER NOT NULL DEFAULT 0,
                        current_streak INTEGER NOT NULL DEFAULT 0,
                        best_streak INTEGER NOT NULL DEFAULT 0,
                        prestige INTEGER NOT NULL DEFAULT 0
                    )""");
            statement.executeUpdate("INSERT INTO players (uuid, name, xp, coins, prestige) "
                    + "VALUES ('" + OLD_PLAYER + "', 'OldAngler', 5000, 900, 2)");
        }
    }

    private static Set<String> tables(Connection connection) throws SQLException {
        Set<String> names = new HashSet<>();
        try (ResultSet result = connection.getMetaData()
                .getTables(null, null, "%", new String[]{"TABLE"})) {
            while (result.next()) {
                names.add(result.getString("TABLE_NAME").toLowerCase(Locale.ROOT));
            }
        }
        return names;
    }

    private static Set<String> columns(Connection connection, String table) throws SQLException {
        Set<String> names = new HashSet<>();
        try (ResultSet result = connection.getMetaData().getColumns(null, null, table, "%")) {
            while (result.next()) {
                names.add(result.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
            }
        }
        return names;
    }
}
