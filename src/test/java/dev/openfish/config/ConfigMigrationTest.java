package dev.openfish.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Upgraded servers must keep the cooldown they were actually using.
 *
 * <p>copyDefaults used to run before the migration, so
 * {@code combat.out-of-combat-seconds} was already present with its default 60
 * and the old {@code autorod.damage-cooldown-seconds} value was dropped. The
 * tests below apply defaults first on purpose: that is the order in which the
 * bug appeared.</p>
 */
class ConfigMigrationTest {
    private static YamlConfiguration bundledDefaults() throws IOException, InvalidConfigurationException {
        try (InputStream stream = ConfigMigrationTest.class.getClassLoader()
                .getResourceAsStream("config.yml")) {
            assertNotNull(stream, "the bundled config.yml must be on the test classpath");
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
    }

    /** A config.yml written by the release before the combat window existed. */
    private static YamlConfiguration oldServerConfig() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("autorod.prevent-damage", false);
        config.set("autorod.damage-cooldown-seconds", 90);
        config.set("autorod.check-interval-ticks", 40);
        config.set("rods.require-permission", true);
        config.set("rods.enchant-levels", 3);
        return config;
    }

    @Test
    void legacyCooldownWinsEvenWhenDefaultsWereCopiedFirst()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = oldServerConfig();
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());
        // With defaults applied the new key already answers 60, which is exactly
        // what made the old "only fill in a missing key" migration a no-op.
        assertEquals(60, config.getInt("combat.out-of-combat-seconds"));

        ConfigMigrations.apply(config);

        assertEquals(90, config.getInt("combat.out-of-combat-seconds"),
                "the server's configured cooldown must be carried over, not the default");
        assertFalse(config.contains("autorod.damage-cooldown-seconds"),
                "the legacy key has to be removed so the migration runs once");
    }

    @Test
    void migrationIsReported() {
        YamlConfiguration config = oldServerConfig();

        List<String> notes = ConfigMigrations.apply(config);

        assertTrue(notes.stream().anyMatch(note -> note.contains("damage-cooldown-seconds")
                        && note.contains("90s")),
                "the upgrade must be visible in the log: " + notes);
    }

    @Test
    void obsoleteRodKeysAreRemoved() {
        YamlConfiguration config = oldServerConfig();

        ConfigMigrations.apply(config);

        assertFalse(config.contains("rods.require-permission"));
        assertFalse(config.contains("rods.enchant-levels"));
    }

    @Test
    void anExistingCombatSettingIsKept() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("combat.out-of-combat-seconds", 45);

        ConfigMigrations.apply(config);

        assertEquals(45, config.getInt("combat.out-of-combat-seconds"));
    }

    @Test
    void aFreshConfigKeepsTheDefault() throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);

        assertEquals(60, config.getInt("combat.out-of-combat-seconds"));
    }

    @Test
    void runningTheMigrationTwiceIsHarmless()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = oldServerConfig();
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);
        ConfigMigrations.apply(config);

        assertEquals(90, config.getInt("combat.out-of-combat-seconds"));
    }
}
