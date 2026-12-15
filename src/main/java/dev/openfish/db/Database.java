package dev.openfish.db;

import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.Properties;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The database behind every OpenFish store: an embedded SQLite file by default,
 * or an external MySQL/MariaDB server when {@code database.type} says so.
 *
 * <p>Each call opens its own connection, so no connection is ever shared
 * between the server thread and an asynchronous save. Writes take one global
 * lock and run in a transaction, so a half-applied save never becomes
 * visible.</p>
 *
 * <p>The two servers differ in column types and in the syntax that inserts a
 * metadata row once, so a store writes its schema through {@link #ddl(String)}:
 * the placeholders in the template ({@code {{id}}}, {@code {{text:64}}},
 * {@code {{big}}}, {@code {{long}}}, {@code {{suffix}}}) become the type that
 * the configured server accepts. MySQL refuses a primary key on a plain TEXT
 * column and is 32-bit for INTEGER, so the same statement cannot run on both
 * servers unchanged.</p>
 */
public final class Database {
    /** One writer at a time, across every store and plugin instance. */
    private static final Object WRITE_LOCK = new Object();


    private static final String SQLITE_DRIVER = "org.sqlite.JDBC";
    private static final String MARIADB_DRIVER = "org.mariadb.jdbc.Driver";
    private static final String FILE_NAME = "openfish.db";

    private static final Pattern TYPE_TOKEN = Pattern.compile("\\{\\{([a-z]+)(?::(\\d+))?\\}\\}");

    private final boolean mysql;
    private final Path file;
    private final String url;
    private final String user;
    private final String password;
    private final String describe;
    private final String configurationError;

    public Database(Plugin plugin) {
        this(plugin.getConfig(), plugin.getDataFolder().toPath(), plugin.getLogger());
    }

    /**
     * A database for an explicit configuration, so the storage layer can be
     * driven without a plugin instance (for example the packaged-jar check
     * that runs the jar outside a server).
     */
    Database(Configuration config, Path dataFolder, Logger logger) {
        String type = config.getString("database.type", "sqlite").trim().toLowerCase(Locale.ROOT);
        this.mysql = type.equals("mysql") || type.equals("mariadb");
        if (mysql) {
            ConfigurationSection section = config.getConfigurationSection("database.mysql");
            String host = text(section, "host", "localhost");
            int port = section == null ? 3306 : section.getInt("port", 3306);
            String name = text(section, "database", "");
            this.user = text(section, "user", "");
            String secret = section == null ? null : section.getString("password");
            this.password = secret == null ? "" : secret;
            String sslMode = text(section, "ssl-mode", "disable").toLowerCase(Locale.ROOT);
            if (!sslMode.equals("disable") && !sslMode.equals("trust")
                    && !sslMode.equals("verify-ca") && !sslMode.equals("verify-full")) {
                logger.warning("Unknown database.mysql.ssl-mode '" + sslMode
                        + "'; using disable");
                sslMode = "disable";
            }
            boolean allowPublicKey = section != null
                    && section.getBoolean("allow-public-key-retrieval", false);
            this.file = null;
            this.url = "jdbc:mariadb://" + host + ":" + port + "/" + name
                    + "?sslMode=" + sslMode + "&characterEncoding=UTF-8"
                    + "&allowPublicKeyRetrieval=" + allowPublicKey
                    + "&connectTimeout=5000&socketTimeout=30000";
            this.describe = "the MySQL database '" + name + "' on " + host + ":" + port;
            String missing = null;
            if (host.isBlank()) {
                missing = "database.mysql.host";
            } else if (name.isBlank()) {
                missing = "database.mysql.database";
            } else if (user.isBlank()) {
                missing = "database.mysql.user";
            }
            this.configurationError = missing == null ? null
                    : missing + " must be set when database.type is mysql";
        } else {
            if (!type.equals("sqlite")) {
                logger.warning("Unknown database.type '" + type
                        + "'; using the embedded SQLite file");
            }
            this.file = dataFolder.resolve(FILE_NAME);
            this.url = "jdbc:sqlite:" + file.toAbsolutePath();
            this.user = null;
            this.password = null;
            this.describe = FILE_NAME;
            this.configurationError = null;
        }
        if (configurationError != null) {
            logger.severe("MySQL is selected but " + configurationError);
        }
    }

    private static String text(ConfigurationSection section, String key, String fallback) {
        String value = section == null ? null : section.getString(key);
        return value == null ? fallback : value.trim();
    }

    public Path file() {
        return file;
    }

    /** Where the data lives, for log and command messages. */
    public String describe() {
        return describe;
    }

    /** A unit of work against one open connection. */
    public interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    public <T> T read(Work<T> work) {
        try (Connection connection = open()) {
            return work.run(connection);
        } catch (SQLException exception) {
            throw new StorageException("Could not read " + describe, exception);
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
                throw new StorageException("Could not write " + describe, exception);
            }
        }
    }

    /** Creates the tables a store needs; safe to run on every start. */
    public void createSchema(String... statements) {
        write(connection -> {
            try (Statement statement = connection.createStatement()) {
                for (String template : statements) {
                    statement.execute(ddl(template));
                }
            }
            return null;
        });
    }

    /**
     * Adds a column to an existing table once. {@code CREATE TABLE IF NOT
     * EXISTS} leaves a table from an older release as it is, so a new column
     * needs its own migration step on both SQLite and MySQL.
     */
    public void addColumn(String table, String column, String definition) {
        boolean exists;
        try {
            // A zero-row select is the one check both servers answer the same
            // way; driver metadata reports table-name case differently.
            exists = read(connection -> {
                try (Statement statement = connection.createStatement()) {
                    statement.executeQuery("SELECT " + column + " FROM " + table
                            + " WHERE 1 = 0").close();
                }
                return true;
            });
        } catch (StorageException missing) {
            exists = false;
        }
        if (exists) {
            return;
        }
        write(connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE " + table + " ADD COLUMN "
                        + column + " " + definition);
            }
            return null;
        });
    }

    public String meta(Connection connection, String key) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT `value` FROM `meta` WHERE `key` = ?")) {
            statement.setString(1, key);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        }
    }

    public void setMeta(Connection connection, String key, String value) throws SQLException {
        String sql = mysql
                ? "INSERT INTO `meta` (`key`, `value`) VALUES (?, ?) "
                        + "ON DUPLICATE KEY UPDATE `value` = VALUES(`value`)"
                : "INSERT INTO `meta` (`key`, `value`) VALUES (?, ?) "
                        + "ON CONFLICT(`key`) DO UPDATE SET `value` = excluded.`value`";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, key);
            statement.setString(2, value);
            statement.executeUpdate();
        }
    }

    public static String metaTable() {
        return "CREATE TABLE IF NOT EXISTS `meta` "
                + "(`key` {{text:64}} PRIMARY KEY, `value` {{text:255}}){{suffix}}";
    }

    /**
     * Turns a schema template into one statement the configured server
     * accepts. Placeholders: {@code {{id}}} (a UUID), {@code {{text:N}}} (short
     * text of up to N characters), {@code {{big}}} (a 64-bit number),
     * {@code {{long}}} (unbounded text) and {@code {{suffix}}} (the table
     * options).
     */
    public String ddl(String template) {
        Matcher matcher = TYPE_TOKEN.matcher(template);
        StringBuilder sql = new StringBuilder(template.length() + 32);
        while (matcher.find()) {
            String replacement = switch (matcher.group(1)) {
                case "id" -> text(36);
                case "text" -> text(matcher.group(2) == null ? 255 : Integer.parseInt(matcher.group(2)));
                case "big" -> mysql ? "BIGINT" : "INTEGER";
                case "long" -> mysql ? "MEDIUMTEXT" : "TEXT";
                case "suffix" -> suffix();
                default -> matcher.group();
            };
            matcher.appendReplacement(sql, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sql);
        return sql.toString();
    }

    /** Short text: a key-safe VARCHAR on MySQL, TEXT on SQLite. */
    private String text(int length) {
        return mysql ? "VARCHAR(" + length + ")" : "TEXT";
    }

    private String suffix() {
        return mysql ? " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4" : "";
    }

    private Connection open() throws SQLException {
        if (configurationError != null) {
            throw new SQLException(configurationError);
        }
        return mysql ? openMysql() : openSqlite();
    }

    private Connection openSqlite() throws SQLException {
        loadDriver(SQLITE_DRIVER);
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            try {
                Files.createDirectories(parent);
            } catch (IOException exception) {
                throw new SQLException("Could not create the plugin data folder", exception);
            }
        }
        Connection connection = DriverManager.getConnection(url);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout = 5000");
            statement.execute("PRAGMA journal_mode = WAL");
            statement.execute("PRAGMA synchronous = NORMAL");
        } catch (SQLException exception) {
            connection.close();
            throw exception;
        }
        return connection;
    }

    private Connection openMysql() throws SQLException {
        loadDriver(MARIADB_DRIVER);
        Properties properties = new Properties();
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        return DriverManager.getConnection(url, properties);
    }

    private static void loadDriver(String className) throws SQLException {
        try {
            Class.forName(className);
        } catch (ClassNotFoundException exception) {
            throw new SQLException("The " + className + " driver is missing from the jar", exception);
        }
    }

    /** A storage failure the server cannot fix; the caller keeps its old data. */
    public static final class StorageException extends RuntimeException {
        public StorageException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
