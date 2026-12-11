package dev.openfish.config;

import dev.openfish.PluginTestBase;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * {@code /openfish reload} has to pick up edited values without writing
 * config.yml: saving would rewrite the admin's file instead of leaving it alone.
 */
class ReloadConfigTest extends PluginTestBase {
    private Path configFile() {
        return plugin.getDataFolder().toPath().resolve("config.yml");
    }

    private void setOnDisk(String value) throws IOException {
        String text = Files.readString(configFile(), StandardCharsets.UTF_8);
        String replaced = text.replaceFirst("(?m)^  out-of-combat-seconds: .*$",
                "  out-of-combat-seconds: " + value);
        assertNotEquals(text, replaced,
                "the generated config.yml must contain combat.out-of-combat-seconds");
        Files.writeString(configFile(), replaced, StandardCharsets.UTF_8);
    }

    @Test
    void reloadAppliesAnEditedValue() throws IOException {
        setOnDisk("15");

        plugin.reloadRuntimeConfig();

        assertEquals(15, plugin.config().combatSeconds());
    }

    @Test
    void theAutoFishAlertIsNotReadFromTheConfig()
            throws IOException, InvalidConfigurationException {
        String old = "<gray>OPENFISH >> <white><player> <gray>might be using AutoFish"
                + " <dark_gray>(<checks>)";
        Path config = configFile();
        // The messages section is last, so an indented tail still belongs to it.
        // test-line is a positive control: the reload must really re-read these.
        Files.writeString(config,
                Files.readString(config, StandardCharsets.UTF_8)
                        + "\n  anticheat-alert: \"" + old + "\""
                        + "\n  test-line: \"hello <player>\"\n",
                StandardCharsets.UTF_8);
        YamlConfiguration seeded = new YamlConfiguration();
        seeded.load(config.toFile());
        assertEquals(old, seeded.getString("messages.anticheat-alert"),
                "the fixture must really put the retired key on disk");
        assertEquals("hello <player>", seeded.getString("messages.test-line"),
                "the positive control must be on disk too");
        String onDisk = Files.readString(config, StandardCharsets.UTF_8);

        plugin.reloadRuntimeConfig();

        assertEquals("hello <player>", plugin.messages().raw("test-line"),
                "the reload must really re-read the edited file");
        assertEquals("", plugin.messages().raw("anticheat-alert"),
                "the alert is fixed in code, so a config copy must be ignored");
        assertEquals(onDisk, Files.readString(config, StandardCharsets.UTF_8),
                "a reload must drop the key in memory without rewriting config.yml");
    }

    @Test
    void reloadHealsTheOldLevelUpMessageWithoutWritingTheFile() throws IOException {
        String old = "<aqua>Fishing Rod Level <white><level></white> <dark_gray>| <aqua><xp> XP";
        Path config = configFile();
        String text = Files.readString(config, StandardCharsets.UTF_8);
        // The generated file folds a long message over indented continuation
        // lines. Replace the whole block, not just its first line, or the
        // leftover continuation makes the fixture invalid YAML.
        String replaced = text.replaceFirst("(?m)^  rod-level-up: .*(?:\\R {4}[^\\n]*)*",
                java.util.regex.Matcher.quoteReplacement("  rod-level-up: \"" + old + "\""));
        assertNotEquals(text, replaced,
                "the generated config.yml must contain messages.rod-level-up");
        Files.writeString(config, replaced, StandardCharsets.UTF_8);
        String onDisk = Files.readString(config, StandardCharsets.UTF_8);

        plugin.reloadRuntimeConfig();

        assertFalse(plugin.messages().raw("rod-level-up").contains("Fishing Rod Level"),
                plugin.messages().raw("rod-level-up"));
        assertEquals(onDisk, Files.readString(config, StandardCharsets.UTF_8),
                "a reload must heal the message in memory without rewriting config.yml");
    }

    @Test
    void reloadLeavesTheFileByteForByteUntouched() throws IOException {
        String marked = "# kept by the admin\n" + Files.readString(configFile(), StandardCharsets.UTF_8);
        Files.writeString(configFile(), marked, StandardCharsets.UTF_8);

        plugin.reloadRuntimeConfig();

        assertEquals(marked, Files.readString(configFile(), StandardCharsets.UTF_8),
                "reload must not rewrite config.yml");
    }

    @Test
    void reloadDoesNotWriteTheFileAtAll() throws IOException {
        Path config = configFile();
        // A write sets the modification time to now, so pinning the stamp makes
        // a write visible no matter how fast it is.
        FileTime pinned = FileTime.fromMillis(946_684_800_000L); // 2000-01-01
        Files.setLastModifiedTime(config, pinned);

        plugin.reloadRuntimeConfig();

        assertEquals(pinned, Files.getLastModifiedTime(config),
                "a reload must not write config.yml");
    }

    @Test
    void aMissingKeyFallsBackToItsDefaultWithoutBeingWrittenToTheFile() throws IOException {
        String text = Files.readString(configFile(), StandardCharsets.UTF_8);
        String stripped = text.replaceFirst("(?m)^  out-of-combat-seconds: .*\\R", "");
        assertNotEquals(text, stripped, "the generated config.yml must contain the key");
        Files.writeString(configFile(), stripped, StandardCharsets.UTF_8);

        plugin.reloadRuntimeConfig();

        assertEquals(60, plugin.config().combatSeconds(),
                "a newer key must fall back to its default after a reload");
        assertEquals(stripped, Files.readString(configFile(), StandardCharsets.UTF_8),
                "reload must not write defaults into the file");
    }
}
