package dev.openfish.db;

import ch.vorburger.mariadb4j.DB;
import ch.vorburger.mariadb4j.DBConfigurationBuilder;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Proves the packaged plugin jar works on its own: a real MariaDB server is
 * started here, then a separate JVM gets the shaded jar, the probe classes and
 * the Paper API, and nothing else that ships a JDBC driver. In that JVM the
 * MariaDB driver has to register through {@code META-INF/services/java.sql.Driver}
 * from the jar, {@link java.sql.DriverManager} has to return a live connection,
 * and the production {@link Database} has to create its metadata table and take
 * the meta update path.
 *
 * <p>This runs in the {@code integration-test} phase, after the jar is shaded,
 * so {@code mvn verify} reruns it. The binary dependency is Windows-only; other
 * systems skip it and can add {@code mariaDB4j-db-<platform>} to run it.</p>
 */
class ShadedDriverIT {
    private static final String DATABASE = "openfish_probe";

    @Test
    void thePackagedJarSuppliesTheDriverAndTheStoragePath() throws Exception {
        assumeTrue(System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows"),
                "the bundled MariaDB binary is Windows-only; add mariaDB4j-db-<platform> to run this test here");

        Path jar = Path.of(System.getProperty("openfish.shadedJar", "target/OpenFish-1.2.0.jar"))
                .toAbsolutePath().normalize();
        assertTrue(Files.isRegularFile(jar), "mvn verify has to run after the shaded jar exists: " + jar);
        assertFalse(jar.toString().contains("mariadb-java-client"),
                "the check has to run against the plugin jar, not the driver jar");

        String classpath = childClasspath(jar);

        DBConfigurationBuilder config = DBConfigurationBuilder.newBuilder();
        config.setPort(0);
        config.setSecurityDisabled(true);
        DB maria = DB.newEmbeddedDB(config.build());
        maria.start();
        try {
            maria.createDB(DATABASE, "root", "");
            Process process = new ProcessBuilder(
                    javaBinary(), "-cp", classpath, ShadedDriverProbe.class.getName(),
                    jar.toString(), "127.0.0.1", Integer.toString(config.getPort()), DATABASE)
                    .redirectErrorStream(true)
                    .start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exit = process.waitFor();

            assertEquals(0, exit, "the packaged jar failed the probe:\n" + output);
            assertTrue(output.contains("PROBE_OK"), "the probe has to finish:\n" + output);
            assertTrue(output.lines().anyMatch(line ->
                            line.startsWith("DRIVER org.mariadb.jdbc.Driver FROM " + jar)),
                    "the MariaDB driver has to register from the jar:\n" + output);
            assertTrue(output.lines().anyMatch(line -> line.startsWith("META two")),
                    "the meta update path has to run through the jar:\n" + output);
            System.out.println(output);
        } finally {
            maria.stop();
        }
    }

    /**
     * The shaded jar, the probe classes and the dependencies the Paper API
     * needs, with every jar that ships a JDBC driver removed. Strip it and the
     * check would pass on a loose driver jar instead of the shade.
     */
    private static String childClasspath(Path jar) throws Exception {
        Path classpathFile = Path.of(System.getProperty("openfish.testClasspath",
                "target/test-classpath.txt"));
        assertTrue(Files.isRegularFile(classpathFile),
                "mvn verify has to resolve the test classpath first: " + classpathFile);

        List<String> entries = new ArrayList<>();
        entries.add(jar.toString());
        entries.add(codeSource(ShadedDriverIT.class));
        for (String entry : Files.readString(classpathFile, StandardCharsets.UTF_8)
                .trim().split(File.pathSeparator)) {
            if (entry.isBlank() || isDriverOrServer(entry)) {
                continue;
            }
            entries.add(entry);
        }
        for (String entry : entries) {
            assertFalse(isDriverOrServer(entry),
                    "no driver or server jar may sit on the probe classpath: " + entry);
        }
        return String.join(File.pathSeparator, entries);
    }

    private static boolean isDriverOrServer(String entry) {
        String lower = entry.toLowerCase(Locale.ROOT).replace('\\', '/');
        return lower.contains("mariadb-java-client") || lower.contains("mariadb4j")
                || lower.contains("mysql-connector") || lower.contains("sqlite-jdbc");
    }

    private static String codeSource(Class<?> type) throws Exception {
        return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
    }

    private static String javaBinary() {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT)
                .startsWith("windows");
        return Path.of(System.getProperty("java.home"), "bin",
                windows ? "java.exe" : "java").toString();
    }
}
