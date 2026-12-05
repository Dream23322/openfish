package dev.openfish.leaderboard;

import dev.openfish.PluginTestBase;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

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
class LeaderboardFileTest extends PluginTestBase {
    private Path file() {
        return plugin.getDataFolder().toPath().resolve("leaderboards.yml");
    }

    private void seedBoards(String... ids) throws IOException {
        StringBuilder yaml = new StringBuilder("boards:\n");
        for (int i = 0; i < ids.length; i++) {
            yaml.append("  ").append(ids[i]).append(":\n")
                    .append("    type: TOTAL_FISH\n")
                    .append("    world: world\n")
                    .append("    x: ").append(i).append(".5\n")
                    .append("    y: 100.0\n")
                    .append("    z: 0.5\n");
        }
        Files.writeString(file(), yaml.toString(), StandardCharsets.UTF_8);
        plugin.leaderboards().load();
    }

    private YamlConfiguration parse(String content) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(content);
        return yaml;
    }

    private void assertNoBoardsButReadable(String content)
            throws InvalidConfigurationException {
        assertFalse(content.isBlank(), "a cleared leaderboards.yml must not be 0 bytes");
        assertTrue(content.contains("/openfish leaderboard create"),
                "the empty file should say how to create one");
        assertFalse(parse(content).isConfigurationSection("boards"));
    }

    @Test
    void anEmptyBoardSetWritesACommentInsteadOfNothing() throws IOException, InvalidConfigurationException {
        assertNoBoardsButReadable(plugin.leaderboards().fileContent());
    }

    @Test
    void aSeedBoardIsWrittenWithItsTypeWorldAndPosition()
            throws IOException, InvalidConfigurationException {
        seedBoards("abc12345");

        YamlConfiguration yaml = parse(plugin.leaderboards().fileContent());

        assertEquals("TOTAL_FISH", yaml.getString("boards.abc12345.type"));
        assertEquals("world", yaml.getString("boards.abc12345.world"));
        assertEquals(100.0, yaml.getDouble("boards.abc12345.y"));
    }

    @Test
    void clearingEveryBoardLeavesAReadableFile() throws IOException, InvalidConfigurationException {
        seedBoards("first001", "second02");

        assertEquals(2, plugin.leaderboards().clear());

        assertNoBoardsButReadable(Files.readString(file(), StandardCharsets.UTF_8));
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
        seedBoards("abc12345");

        plugin.leaderboards().load();

        assertEquals(1, plugin.leaderboards().count());
        assertEquals("abc12345", plugin.leaderboards().ids().get(0));
    }
}
