package dev.openfish.db;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Adding a column to a table an older release already created. */
class DatabaseColumnTest {
    @TempDir
    Path temp;

    @Test
    void aNewColumnIsAddedToAnExistingTableOnce() {
        Database database = new Database(new YamlConfiguration(), temp, Logger.getLogger("test"));
        database.createSchema("CREATE TABLE IF NOT EXISTS players "
                + "(uuid {{text:36}} PRIMARY KEY, name {{text:32}}){{suffix}}");
        database.write(connection -> {
            try (var statement = connection.createStatement()) {
                statement.executeUpdate(
                        "INSERT INTO players (uuid, name) VALUES ('a', 'b')");
            }
            return null;
        });

        database.addColumn("players", "prestige", "INTEGER NOT NULL DEFAULT 0");
        database.addColumn("players", "prestige", "INTEGER NOT NULL DEFAULT 0");

        int stored = database.read(connection -> {
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery("SELECT prestige FROM players")) {
                return result.next() ? result.getInt(1) : -1;
            }
        });
        assertEquals(0, stored);
    }
}
