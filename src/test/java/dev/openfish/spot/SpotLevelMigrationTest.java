package dev.openfish.spot;

import dev.openfish.OpenFishPlugin;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An {@code openfish.db} from before spot levels has a spots table without
 * {@code spot_level}. The upgrade must add it, load the old row at the top
 * level, and accept new level and quality values.
 */
class SpotLevelMigrationTest {
    private ServerMock server;
    private OpenFishPlugin plugin;

    @AfterEach
    void tearDown() {
        if (MockBukkit.isMocked()) {
            MockBukkit.unmock();
        }
    }

    private static String dataFolderName() throws IOException {
        try (InputStream stream = SpotLevelMigrationTest.class.getClassLoader()
                .getResourceAsStream("plugin.yml")) {
            assertNotNull(stream, "plugin.yml must be on the test classpath");
            YamlConfiguration description = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
            return description.getString("name") + "-" + description.getString("version");
        }
    }

    private static void seedOldDatabase(Path file) throws Exception {
        String cells = Base64.getEncoder().encodeToString(ByteBuffer.allocate(8).putLong(1L).array());
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + file.toAbsolutePath().toString());
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE spots (
                        id TEXT PRIMARY KEY,
                        name TEXT NOT NULL,
                        world TEXT NOT NULL,
                        min_x INTEGER NOT NULL,
                        min_y INTEGER NOT NULL,
                        min_z INTEGER NOT NULL,
                        max_x INTEGER NOT NULL,
                        max_y INTEGER NOT NULL,
                        max_z INTEGER NOT NULL,
                        cells TEXT,
                        volume INTEGER NOT NULL DEFAULT 0,
                        quality INTEGER NOT NULL DEFAULT 0,
                        shape TEXT NOT NULL DEFAULT 'FLOOD',
                        created_by TEXT,
                        created_by_name TEXT NOT NULL DEFAULT '?',
                        created_at INTEGER NOT NULL DEFAULT 0,
                        home_x REAL NOT NULL DEFAULT 0,
                        home_y REAL NOT NULL DEFAULT 0,
                        home_z REAL NOT NULL DEFAULT 0,
                        home_yaw REAL NOT NULL DEFAULT 0,
                        home_pitch REAL NOT NULL DEFAULT 0,
                        enabled INTEGER NOT NULL DEFAULT 1
                    )""");
            statement.executeUpdate("INSERT INTO spots (id, name, world, "
                    + "min_x, min_y, min_z, max_x, max_y, max_z, cells, volume, quality, shape, "
                    + "created_by, created_by_name, created_at, "
                    + "home_x, home_y, home_z, home_yaw, home_pitch, enabled) VALUES ("
                    + "'legacy-pond', 'Old Pond', 'world', "
                    + "0, 62, 0, 0, 62, 0, '" + cells + "', 1, 77, 'FLOOD', "
                    + "'11111111-2222-3333-4444-555555555555', 'OldAdmin', 1700000000, "
                    + "0.5, 63.0, 0.5, 0.0, 0.0, 1)");
        }
    }

    @Test
    void anOldSpotsTableGainsSpotLevelAndSavesEdits() throws Exception {
        server = MockBukkit.mock();
        server.addSimpleWorld("world");
        Path dataFolder = server.getPluginsFolder().toPath().resolve(dataFolderName());
        Files.createDirectories(dataFolder);
        Path database = dataFolder.resolve("openfish.db");
        seedOldDatabase(database);

        plugin = MockBukkit.load(OpenFishPlugin.class);

        assertTrue(plugin.isEnabled(), "the upgrade must not stop the plugin from enabling");
        assertFalse(plugin.spots().isReadOnly(), "the migrated database must be writable");
        Spot spot = plugin.spots().find("legacy-pond");
        assertNotNull(spot, "the old spot has to load after the migration");
        assertEquals(15, spot.level(), "an old spot keeps every fish tier reachable");
        assertEquals(77, spot.quality());

        plugin.spots().setLevel(spot, 4);
        plugin.spots().adjustQuality(spot, 5);
        plugin.spots().saveNow();
        plugin.spots().load();

        Spot reloaded = plugin.spots().find("legacy-pond");
        assertNotNull(reloaded);
        assertEquals(4, reloaded.level());
        assertEquals(82, reloaded.quality());

        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + database.toAbsolutePath().toString());
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT spot_level, quality FROM spots WHERE id = 'legacy-pond'")) {
            assertTrue(result.next(), "the migrated row must still exist");
            assertEquals(4, result.getInt("spot_level"));
            assertEquals(82, result.getInt("quality"));
        }
    }
}
