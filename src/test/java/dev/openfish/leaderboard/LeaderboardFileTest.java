package dev.openfish.leaderboard;

import dev.openfish.OpenFishPlugin;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Removing the last board used to leave a 0-byte leaderboards.yml behind. The
 * file now always contains something readable: the boards when there are any,
 * and a short explanation of how to create one when there are not.
 *
 * <p>Boards are seeded through leaderboards.yml and read back with the
 * manager's loader, so the test does not need a client or a display entity.</p>
 */
class LeaderboardFileTest {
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

    private Path file() {
        return plugin.getDataFolder().toPath().resolve("leaderboards.yml");
    }

    private void seedBoard(String id, LeaderboardType type) throws IOException {
        Files.writeString(file(), "boards:\n"
                + "  " + id + ":\n"
                + "    type: " + type.name() + "\n"
                + "    world: world\n"
                + "    x: 0.5\n"
                + "    y: 100.0\n"
                + "    z: 0.5\n", StandardCharsets.UTF_8);
        plugin.leaderboards().load();
    }

    private YamlConfiguration parse(String content) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(content);
        return yaml;
    }

    @Test
    void anEmptyBoardSetWritesACommentInsteadOfNothing() throws IOException {
        String content = plugin.leaderboards().fileContent();

        assertFalse(content.isBlank(), "an empty board set must not produce an empty document");
        assertTrue(content.trim().startsWith("#"));
        assertTrue(content.contains("/openfish leaderboard create"),
                "the empty file should say how to create one");
    }

    @Test
    void theEmptyFileIsStillValidYaml() throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = parse(plugin.leaderboards().fileContent());

        assertFalse(yaml.isConfigurationSection("boards"));
    }

    @Test
    void aSeedBoardIsWrittenWithItsTypeWorldAndPosition()
            throws IOException, InvalidConfigurationException {
        seedBoard("abc12345", LeaderboardType.TOTAL_FISH);

        YamlConfiguration yaml = parse(plugin.leaderboards().fileContent());

        assertEquals("TOTAL_FISH", yaml.getString("boards.abc12345.type"));
        assertEquals("world", yaml.getString("boards.abc12345.world"));
        assertEquals(100.0, yaml.getDouble("boards.abc12345.y"));
    }

    @Test
    void clearingTheLastBoardLeavesAReadableFile() throws IOException, InvalidConfigurationException {
        seedBoard("abc12345", LeaderboardType.BIGGEST);

        assertEquals(1, plugin.leaderboards().clear());

        String content = Files.readString(file(), StandardCharsets.UTF_8);
        assertFalse(content.isBlank(), "a cleared leaderboards.yml must not be 0 bytes");
        assertTrue(content.contains("/openfish leaderboard create"));
        assertFalse(parse(content).isConfigurationSection("boards"));
    }

    @Test
    void clearingTwoBoardsKeepsTheFileReadable() throws IOException, InvalidConfigurationException {
        Files.writeString(file(), "boards:\n"
                + "  first001:\n"
                + "    type: TOTAL_FISH\n"
                + "    world: world\n"
                + "    x: 0.5\n"
                + "    y: 100.0\n"
                + "    z: 0.5\n"
                + "  second02:\n"
                + "    type: BIGGEST\n"
                + "    world: world\n"
                + "    x: 4.5\n"
                + "    y: 100.0\n"
                + "    z: 4.5\n", StandardCharsets.UTF_8);
        plugin.leaderboards().load();

        assertEquals(2, plugin.leaderboards().clear());

        String content = Files.readString(file(), StandardCharsets.UTF_8);
        assertFalse(content.isBlank());
        assertFalse(parse(content).isConfigurationSection("boards"));
    }

    @Test
    void loadingTheEmptyFileKeepsZeroBoards() throws IOException {
        plugin.leaderboards().clear();
        Files.writeString(file(), plugin.leaderboards().fileContent(), StandardCharsets.UTF_8);

        plugin.leaderboards().load();

        assertEquals(0, plugin.leaderboards().count());
    }

    @Test
    void aBoardSurvivesAReload() throws IOException {
        seedBoard("abc12345", LeaderboardType.BEST_STREAK);

        plugin.leaderboards().load();

        assertEquals(1, plugin.leaderboards().count());
        assertEquals("abc12345", plugin.leaderboards().ids().get(0));
    }
}
