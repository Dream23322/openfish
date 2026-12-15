package dev.openfish.db;

import org.bukkit.configuration.MemoryConfiguration;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ServiceLoader;
import java.util.logging.Logger;

/**
 * Runs in its own JVM whose classpath holds the packaged plugin jar and no
 * other jar that ships a JDBC driver, and drives the production storage path
 * against a real server. Prints one line per step and exits non-zero on the
 * first failure.
 *
 * <p>Started by {@code ShadedDriverIT}; the arguments are the jar path, the
 * host, the port and the database name.</p>
 */
public final class ShadedDriverProbe {
    private ShadedDriverProbe() {
    }

    public static void main(String[] args) throws Exception {
        Path jar = Path.of(args[0]).toAbsolutePath().normalize();
        String host = args[1];
        int port = Integer.parseInt(args[2]);
        String database = args[3];

        List<Driver> drivers = new ArrayList<>();
        for (Driver driver : ServiceLoader.load(Driver.class)) {
            drivers.add(driver);
        }
        for (Driver driver : drivers) {
            System.out.println("DRIVER " + driver.getClass().getName() + " FROM " + location(driver));
        }
        check(drivers.size() == 2, "expected the two bundled drivers, found " + drivers.size());
        for (Driver driver : drivers) {
            check(jar.equals(location(driver)), driver.getClass().getName()
                    + " has to come out of the plugin jar, saw " + location(driver));
        }
        check(drivers.stream().anyMatch(driver ->
                        driver.getClass().getName().equals("org.mariadb.jdbc.Driver")),
                "org.mariadb.jdbc.Driver has to register through the service file");

        String url = "jdbc:mariadb://" + host + ":" + port + "/" + database;
        try (Connection connection = DriverManager.getConnection(url, "root", "")) {
            String product = connection.getMetaData().getDatabaseProductName();
            System.out.println("CONNECTED " + product + " "
                    + connection.getMetaData().getDatabaseProductVersion());
            check(connection.isValid(5), "the connection has to be alive");
        }

        MemoryConfiguration config = new MemoryConfiguration();
        config.set("database.type", "mysql");
        config.set("database.mysql.host", host);
        config.set("database.mysql.port", port);
        config.set("database.mysql.database", database);
        config.set("database.mysql.user", "root");
        config.set("database.mysql.password", "");
        config.set("database.mysql.ssl-mode", "disable");
        config.set("database.mysql.allow-public-key-retrieval", false);

        Database storage = new Database(config, Path.of("."), Logger.getLogger("openfish-probe"));

        String product = storage.read(connection ->
                connection.getMetaData().getDatabaseProductName());
        System.out.println("PRODUCT " + product);
        String lower = product.toLowerCase(Locale.ROOT);
        check(lower.contains("maria") || lower.contains("mysql"),
                "the plugin connection has to reach a MySQL family server, saw " + product);

        storage.createSchema(Database.metaTable());
        storage.write(connection -> {
            storage.setMeta(connection, "probe", "one");
            return null;
        });
        storage.write(connection -> {
            storage.setMeta(connection, "probe", "two");
            return null;
        });
        String value = storage.read(connection -> storage.meta(connection, "probe"));
        System.out.println("META " + value);
        check("two".equals(value), "the meta update path has to win, saw " + value);

        System.out.println("PROBE_OK");
    }

    private static Path location(Driver driver) {
        try {
            return Path.of(driver.getClass().getProtectionDomain().getCodeSource()
                    .getLocation().toURI()).toAbsolutePath().normalize();
        } catch (Exception exception) {
            throw new IllegalStateException("could not locate " + driver.getClass().getName(),
                    exception);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            System.err.println("PROBE_FAIL " + message);
            System.exit(1);
        }
    }
}
