package dev.openfish.config;

import dev.openfish.OpenFishPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * {@code /openfish reload} has to pick up edited values without rewriting
 * config.yml: saving would drop the comments and ordering an admin put in the
 * file.
 */
class ReloadConfigTest {
    private ServerMock server;
    private OpenFishPlugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(OpenFishPlugin.class);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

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
    void reloadDoesNotWriteTheFileAtAll() throws IOException, InterruptedException {
        Path config = configFile();
        Files.writeString(config, Files.readString(config, StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        FileTime written = Files.getLastModifiedTime(config);
        // Give the file system a distinct timestamp for the write a reload used
        // to perform, so the comparison cannot pass just because it was fast.
        Thread.sleep(25L);

        plugin.reloadRuntimeConfig();

        assertEquals(written, Files.getLastModifiedTime(config),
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
