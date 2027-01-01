package dev.openfish.stats;

import dev.openfish.OpenFishPlugin;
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
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Version 3 bundled a trim pattern and its material into one purchase. Loading
 * that save must keep every trim the player bought and add the matching
 * materials instead of charging for them again.
 */
class OutfitMigrationTest {
    private static final UUID ANGLER = UUID.fromString("00000000-0000-0000-0000-000000000341");

    private ServerMock server;
    private OpenFishPlugin plugin;

    @AfterEach
    void tearDown() {
        if (MockBukkit.isMocked()) {
            MockBukkit.unmock();
        }
    }

    private static String dataFolderName() throws IOException {
        try (InputStream stream = OutfitMigrationTest.class.getClassLoader()
                .getResourceAsStream("plugin.yml")) {
            assertNotNull(stream, "plugin.yml must be on the test classpath");
            YamlConfiguration description = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
            return description.getString("name") + "-" + description.getString("version");
        }
    }

    @Test
    void aVersionThreeDatabaseGainsMaterialsAndKeepsOldTrimPurchases() throws Exception {
        server = MockBukkit.mock();
        Path folder = server.getPluginsFolder().toPath().resolve(dataFolderName());
        Files.createDirectories(folder);
        Path database = folder.resolve("openfish.db");
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + database.toAbsolutePath());
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE meta (`key` TEXT PRIMARY KEY, `value` TEXT)""");
            statement.executeUpdate("INSERT INTO meta (`key`, `value`) "
                    + "VALUES ('stats_version', '3'), ('stats_imported', '1')");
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
                        prestige INTEGER NOT NULL DEFAULT 0,
                        quests_completed INTEGER NOT NULL DEFAULT 0,
                        multi_hook_level INTEGER NOT NULL DEFAULT 0,
                        outfit_color INTEGER NOT NULL DEFAULT 0,
                        outfit_trim TEXT NOT NULL DEFAULT '',
                        outfit_style TEXT NOT NULL DEFAULT 'classic',
                        owned_trims TEXT NOT NULL DEFAULT '',
                        owned_styles TEXT NOT NULL DEFAULT 'classic'
                    )""");
            statement.executeUpdate("INSERT INTO players (uuid, name, prestige, outfit_color, "
                    + "outfit_trim, outfit_style, owned_trims, owned_styles) VALUES ('"
                    + ANGLER + "', 'Angler', 1, 3, 'silence', 'captain', "
                    + "'silence,tide', 'classic,captain')");
        }

        plugin = MockBukkit.load(OpenFishPlugin.class);

        PlayerStats stats = plugin.stats().get(ANGLER);
        assertNotNull(stats, "the old database row must load after the upgrade");
        assertEquals(3, stats.outfitColor());
        assertEquals("silence", stats.outfitTrim());
        assertEquals("netherite", stats.outfitMaterial(),
                "the selected old Silence trim must keep its netherite material");
        assertTrue(stats.ownsTrim("silence"));
        assertTrue(stats.ownsTrim("tide"));
        assertTrue(stats.ownsMaterial("netherite"));
        assertTrue(stats.ownsMaterial("lapis"));
        assertFalse(stats.ownsMaterial("diamond"));

        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + database.toAbsolutePath());
             Statement statement = connection.createStatement();
             ResultSet columns = statement.executeQuery("PRAGMA table_info(players)")) {
            boolean material = false;
            boolean materials = false;
            while (columns.next()) {
                String name = columns.getString("name");
                material |= name.equals("outfit_material");
                materials |= name.equals("owned_materials");
            }
            assertTrue(material, "the old table must gain outfit_material");
            assertTrue(materials, "the old table must gain owned_materials");
        }

        plugin.stats().markDirty();
        assertTrue(plugin.stats().saveNow(), "the upgraded table must accept a new save");
        plugin.stats().load();
        PlayerStats reloaded = plugin.stats().get(ANGLER);
        assertNotNull(reloaded);
        assertEquals("silence", reloaded.outfitTrim());
        assertEquals("netherite", reloaded.outfitMaterial());
        assertTrue(reloaded.ownsMaterial("netherite"));
        assertTrue(reloaded.ownsMaterial("lapis"));
        assertFalse(reloaded.ownsMaterial("diamond"));
    }

    @Test
    void oldTrimPurchasesBringTheirMaterialsAcross() throws IOException {
        server = MockBukkit.mock();
        Path folder = server.getPluginsFolder().toPath().resolve(dataFolderName());
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("stats.yml"),
                "version: 3\n"
                        + "players:\n"
                        + "  " + ANGLER + ":\n"
                        + "    name: Angler\n"
                        + "    prestige: 1\n"
                        + "    outfit-color: 2\n"
                        + "    outfit-trim: coast\n"
                        + "    outfit-style: captain\n"
                        + "    owned-trims:\n"
                        + "      - coast\n"
                        + "      - silence\n"
                        + "    owned-styles:\n"
                        + "      - classic\n"
                        + "      - captain\n",
                StandardCharsets.UTF_8);

        plugin = MockBukkit.load(OpenFishPlugin.class);

        PlayerStats stats = plugin.stats().get(ANGLER);
        assertNotNull(stats);
        assertEquals(2, stats.outfitColor());
        assertEquals("coast", stats.outfitTrim());
        assertEquals("copper", stats.outfitMaterial(),
                "the selected Coast trim must keep its old copper material");
        assertTrue(stats.ownsTrim("coast"));
        assertTrue(stats.ownsTrim("silence"));
        assertTrue(stats.ownsMaterial("copper"),
                "Coast used to include copper and must keep it after the upgrade");
        assertTrue(stats.ownsMaterial("netherite"),
                "Silence used to include netherite and must keep it after the upgrade");
        assertFalse(stats.ownsMaterial("diamond"),
                "the upgrade must not unlock materials the player never bought");

        assertEquals(StatsStore.VERSION, plugin.stats().loadedVersion());
        plugin.stats().saveNow();
        PlayerStats reloaded = new StatsStore(plugin).load().get(ANGLER);
        assertNotNull(reloaded);
        assertEquals("copper", reloaded.outfitMaterial());
        assertTrue(reloaded.ownsMaterial("copper"));
        assertTrue(reloaded.ownsMaterial("netherite"));
        assertFalse(reloaded.ownsMaterial("diamond"));
    }
}
