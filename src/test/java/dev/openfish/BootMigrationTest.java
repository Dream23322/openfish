package dev.openfish;

import org.bukkit.configuration.InvalidConfigurationException;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Proves the upgrade path where it actually happens: the plugin boots against a
 * config.yml written by the previous release and has to carry the configured
 * out-of-combat cooldown over into the new key.
 *
 * <p>This does not use {@link PluginTestBase} on purpose: the legacy file has to
 * be in the plugin's data folder before {@code onEnable} runs.</p>
 */
class BootMigrationTest {
    private ServerMock server;
    private OpenFishPlugin plugin;

    @AfterEach
    void tearDown() {
        if (MockBukkit.isMocked()) {
            MockBukkit.unmock();
        }
    }

    private static String legacyConfig() throws IOException {
        try (InputStream stream = BootMigrationTest.class.getClassLoader()
                .getResourceAsStream("legacy-config-1.0.yml")) {
            assertNotNull(stream, "the legacy config fixture must be on the test classpath");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8)
                    // A value that differs from the new default, otherwise the
                    // assertion could pass even when the migration is skipped.
                    .replace("damage-cooldown-seconds: 60", "damage-cooldown-seconds: 90");
        }
    }

    /**
     * MockBukkit names a plugin's data folder after {@code name-version} from
     * plugin.yml, so the fixture has to be seeded there before the plugin is
     * loaded.
     */
    private static String dataFolderName() throws IOException {
        try (InputStream stream = BootMigrationTest.class.getClassLoader()
                .getResourceAsStream("plugin.yml")) {
            assertNotNull(stream, "plugin.yml must be on the test classpath");
            YamlConfiguration description = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
            return description.getString("name") + "-" + description.getString("version");
        }
    }

    @Test
    void aServerUpgradingFromTheOldReleaseKeepsItsCooldown()
            throws IOException, InvalidConfigurationException {
        server = MockBukkit.mock();
        Path dataFolder = server.getPluginsFolder().toPath().resolve(dataFolderName());
        Files.createDirectories(dataFolder);
        Files.writeString(dataFolder.resolve("config.yml"), legacyConfig(), StandardCharsets.UTF_8);

        plugin = MockBukkit.load(OpenFishPlugin.class);

        assertTrue(plugin.isEnabled(), "the plugin must enable on an upgraded config");
        assertEquals(dataFolder.toFile().getCanonicalFile(),
                plugin.getDataFolder().getCanonicalFile(),
                "the fixture has to sit in the data folder the plugin really reads");
        assertEquals(90, plugin.config().combatSeconds(),
                "the value the server was using must survive the upgrade");

        String written = Files.readString(dataFolder.resolve("config.yml"), StandardCharsets.UTF_8);
        assertTrue(written.contains("out-of-combat-seconds: 90"),
                "the migrated value has to be written back to the file");
        assertFalse(written.contains("damage-cooldown-seconds"),
                "the obsolete key has to be removed from the file");
        assertFalse(written.contains("Fishing Rod Level"),
                "the old level-up text has to be replaced in the file");
        assertTrue(written.contains("You are now"),
                "the new level-up text has to be written to the file");
        assertFalse(written.contains("fishing level <level>"),
                "the old compact level-up text has to be replaced in the file");
        YamlConfiguration upgraded = new YamlConfiguration();
        upgraded.load(dataFolder.resolve("config.yml").toFile());
        assertTrue(upgraded.getString("messages.rod-level-up-compact", "").contains("You are now"),
                "the compact key has to be written to the file");
        assertTrue(upgraded.getBoolean("quests.enabled", false),
                "a new quest setting has to reach an old config");
        assertEquals(0.35, upgraded.getDouble("rods.catch-xp-multiplier", 1.0), 0.0001,
                "the slower catch XP default has to apply to an old config");
        assertFalse(upgraded.getString("messages.quests-header", "").isBlank(),
                "new quest messages have to reach an old config");
        assertFalse(written.contains("anticheat-alert"),
                "the alert is fixed in code, so the configurable key has to be gone");
        assertFalse(written.contains("OPENFISH >>"),
                "the old hardcoded alert wording must be gone from the written file");
    }
}
