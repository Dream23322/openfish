package dev.openfish.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * The single SQLite file behind every OpenFish store.
 *
 * <p>Each call opens its own connection, so no connection is ever shared
 * between the server thread and an asynchronous save. Writes take one global
 * lock and run in a transaction: SQLite allows one writer at a time, and a
 * half-applied save must never become visible.</p>
 */
public final class Database {
    /** One writer at a time, across every store and plugin instance. */
    private static final Object WRITE_LOCK = new Object();

    private final Path file;

    public Database(org.bukkit.plugin.Plugin plugin) {
        this.file = plugin.getDataFolder().toPath().resolve("openfish.db");
    }

    public Path file() {
        return file;
    }

    /** A unit of work against one open connection. */
    public interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    public <T> T read(Work<T> work) {
        try (Connection connection = open()) {
            return work.run(connection);
        } catch (SQLException exception) {
            throw new StorageException("Could not read " + file.getFileName(), exception);
        }
    }

    public <T> T write(Work<T> work) {
        synchronized (WRITE_LOCK) {
            try (Connection connection = open()) {
                connection.setAutoCommit(false);
                try {
                    T result = work.run(connection);
                    connection.commit();
                    return result;
                } catch (SQLException | RuntimeException exception) {
                    connection.rollback();
                    throw exception;
                }
            } catch (SQLException exception) {
                throw new StorageException("Could not write " + file.getFileName(), exception);
            }
        }
    }

    /** Creates the tables a store needs; safe to run on every start. */
    public void createSchema(String... statements) {
        write(connection -> {
            try (Statement statement = connection.createStatement()) {
                for (String sql : statements) {
                    statement.execute(sql);
                }
            }
            return null;
        });
    }

    public static String meta(Connection connection, String key) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT value FROM meta WHERE key = ?")) {
            statement.setString(1, key);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        }
    }

    public static void setMeta(Connection connection, String key, String value) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO meta (key, value) VALUES (?, ?) "
                        + "ON CONFLICT(key) DO UPDATE SET value = excluded.value")) {
            statement.setString(1, key);
            statement.setString(2, value);
            statement.executeUpdate();
        }
    }

    public static String metaTable() {
        return "CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT)";
    }

    private Connection open() throws SQLException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            try {
                Files.createDirectories(parent);
            } catch (IOException exception) {
                throw new SQLException("Could not create the plugin data folder", exception);
            }
        }
        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout = 5000");
            statement.execute("PRAGMA journal_mode = WAL");
            statement.execute("PRAGMA synchronous = NORMAL");
        }
        return connection;
    }

    /** A storage failure the server cannot fix; the caller keeps its old data. */
    public static final class StorageException extends RuntimeException {
        public StorageException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
