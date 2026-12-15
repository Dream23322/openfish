package dev.openfish;

import dev.openfish.stats.PlayerStats;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The upgrade path where it really happens: an {@code openfish.db} written by
 * the previous release has a players table without {@code quests_completed}
 * and no quest table at all. The plugin must add both on boot and keep the old
 * row readable.
 */
class QuestSchemaMigrationTest {
    private static final String PLAYER_ID = "11111111-2222-3333-4444-555555555555";

    private ServerMock server;
    private OpenFishPlugin plugin;

    @AfterEach
    void tearDown() {
        if (MockBukkit.isMocked()) {
            MockBukkit.unmock();
        }
    }

    private static String dataFolderName() throws IOException {
        try (InputStream stream = QuestSchemaMigrationTest.class.getClassLoader()
                .getResourceAsStream("plugin.yml")) {
            assertNotNull(stream, "plugin.yml must be on the test classpath");
            YamlConfiguration description = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
            return description.getString("name") + "-" + description.getString("version");
        }
    }

    private static void seedOldDatabase(Path file) throws Exception {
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
                    + "VALUES ('" + PLAYER_ID + "', 'OldAngler', 5000, 900, 2)");
        }
    }

    @Test
    void anOldStatsDatabaseGainsTheQuestColumnAndTable() throws Exception {
        server = MockBukkit.mock();
        Path dataFolder = server.getPluginsFolder().toPath().resolve(dataFolderName());
        Files.createDirectories(dataFolder);
        Path database = dataFolder.resolve("openfish.db");
        seedOldDatabase(database);

        plugin = MockBukkit.load(OpenFishPlugin.class);

        assertTrue(plugin.isEnabled(), "the upgrade must not stop the plugin from enabling");
        PlayerStats stats = plugin.stats().get(UUID.fromString(PLAYER_ID));
        assertNotNull(stats, "the old row has to load after the migration");
        assertEquals("OldAngler", stats.name());
        assertEquals(2, stats.prestige());
        assertEquals(900, stats.coins());
        assertEquals(0, stats.questsCompleted());

        stats.setQuestState("d20000-0", 7, false);
        stats.incrementQuestsCompleted();
        plugin.stats().markDirty();
        assertTrue(plugin.stats().saveNow(), "the migrated schema has to accept a write");
        plugin.stats().load();

        PlayerStats reloaded = plugin.stats().get(UUID.fromString(PLAYER_ID));
        assertNotNull(reloaded);
        assertEquals(7, reloaded.questState("d20000-0").progress());
        assertEquals(1, reloaded.questsCompleted());
    }
}
