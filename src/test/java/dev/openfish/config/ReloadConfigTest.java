package dev.openfish.config;

import dev.openfish.PluginTestBase;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
