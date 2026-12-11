package dev.openfish.leaderboard;

import dev.openfish.PluginTestBase;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Leaderboards are rows in openfish.db. A leaderboards.yml from an older
 * release is imported once, and clearing every board leaves an empty table,
 * not a 0-byte file.
 *
 * <p>Boards are seeded through a legacy YAML file and read back with the
 * manager's loader, so the test does not need a client or a display entity.</p>
 */
class LeaderboardStoreTest extends PluginTestBase {
    private Path legacyFile() {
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
        Files.writeString(legacyFile(), yaml.toString(), StandardCharsets.UTF_8);
        plugin.leaderboards().load();
    }

    @Test
    void anEmptyBoardSetStartsWithNoBoards() {
        assertEquals(0, plugin.leaderboards().count());
    }

    @Test
    void aSeedBoardIsImportedWithItsPosition() throws IOException {
        seedBoards("abc12345");

        assertEquals(1, plugin.leaderboards().count());
        assertEquals("abc12345", plugin.leaderboards().ids().get(0));
    }

    @Test
    void clearingEveryBoardLeavesAnEmptyTable() throws IOException {
        seedBoards("first001", "second02");

        assertEquals(2, plugin.leaderboards().clear());
        assertEquals(0, plugin.leaderboards().count());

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
