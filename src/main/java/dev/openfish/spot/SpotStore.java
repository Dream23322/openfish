package dev.openfish.spot;

import dev.openfish.OpenFishPlugin;
import dev.openfish.db.Database;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

/**
 * Fishing spots in the shared SQLite database.
 *
 * <p>A {@code spots.yml} from an older release is imported once and left on
 * disk untouched, so an admin can still read or restore it.</p>
 */
public final class SpotStore {
    private static final String META_IMPORTED = "spots_imported";

    private static final String[] SCHEMA = {
            Database.metaTable(),
            """
            CREATE TABLE IF NOT EXISTS spots (
                id {{text:64}} PRIMARY KEY,
                name {{text:64}} NOT NULL,
                world {{text:128}} NOT NULL,
                min_x INTEGER NOT NULL,
                min_y INTEGER NOT NULL,
                min_z INTEGER NOT NULL,
                max_x INTEGER NOT NULL,
                max_y INTEGER NOT NULL,
                max_z INTEGER NOT NULL,
                cells {{long}},
                volume INTEGER NOT NULL DEFAULT 0,
                quality INTEGER NOT NULL DEFAULT 0,
                spot_level INTEGER NOT NULL DEFAULT %d,
                shape {{text:16}} NOT NULL DEFAULT 'FLOOD',
                created_by {{text:36}},
                created_by_name {{text:32}} NOT NULL DEFAULT '?',
                created_at {{big}} NOT NULL DEFAULT 0,
                home_x REAL NOT NULL DEFAULT 0,
                home_y REAL NOT NULL DEFAULT 0,
                home_z REAL NOT NULL DEFAULT 0,
                home_yaw REAL NOT NULL DEFAULT 0,
                home_pitch REAL NOT NULL DEFAULT 0,
                enabled INTEGER NOT NULL DEFAULT 1
            ){{suffix}}
            """.formatted(Spot.DEFAULT_LEVEL)
    };

    private static final String INSERT_SPOT =
            "INSERT INTO spots (id, name, world, min_x, min_y, min_z, max_x, max_y, max_z, "
                    + "cells, volume, quality, spot_level, shape, created_by, created_by_name, created_at, "
                    + "home_x, home_y, home_z, home_yaw, home_pitch, enabled) "
                    + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";

    private final OpenFishPlugin plugin;
    private final Database database;
    private final Path legacyFile;
    private final Object ioLock = new Object();
    private final AtomicLong revision = new AtomicLong();
    private final AtomicLong persistedRevision = new AtomicLong();
    private final Set<String> skippedIds = new HashSet<>();
    private boolean readFailed;

    public SpotStore(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.database = new Database(plugin);
        this.legacyFile = plugin.getDataFolder().toPath().resolve("spots.yml");
    }

    public List<Spot> load() {
        readFailed = false;
        skippedIds.clear();
        try {
            database.createSchema(SCHEMA);
            // Older databases predate spot levels; the top level keeps bait as
            // the only tier limit for spots that already existed.
            database.addColumn("spots", "spot_level", "INTEGER NOT NULL DEFAULT " + Spot.DEFAULT_LEVEL);
            List<Spot> spots = readAll();
            if (spots.isEmpty() && Files.exists(legacyFile) && !legacyImported()) {
                spots = importLegacy();
            }
            return spots;
        } catch (Database.StorageException exception) {
            readFailed = true;
            plugin.getLogger().log(Level.SEVERE,
                    "Could not read " + database.describe() + "; keeping it untouched", exception);
            return List.of();
        }
    }

    private List<Spot> readAll() {
        return database.read(connection -> {
            List<Spot> spots = new ArrayList<>();
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("SELECT * FROM spots")) {
                while (result.next()) {
                    try {
                        spots.add(readSpot(result));
                    } catch (RuntimeException exception) {
                        String id = result.getString("id");
                        skippedIds.add(id.toLowerCase(Locale.ROOT));
                        plugin.getLogger().warning("Skipping invalid spot " + id + ": "
                                + exception.getMessage());
                    }
                }
            }
            return spots;
        });
    }

    private Spot readSpot(ResultSet result) throws SQLException {
        String id = result.getString("id");
        String worldName = result.getString("world");
        if (worldName == null || worldName.isBlank()) {
            throw new IllegalArgumentException("world is missing");
        }
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            plugin.getLogger().warning("Keeping spot " + id + " inert: world '"
                    + worldName + "' is not loaded");
        }
        int[] min = {result.getInt("min_x"), result.getInt("min_y"), result.getInt("min_z")};
        int[] max = {result.getInt("max_x"), result.getInt("max_y"), result.getInt("max_z")};
        if (min[0] > max[0] || min[1] > max[1] || min[2] > max[2]) {
            throw new IllegalArgumentException("bounds are inverted");
        }
        int volume = result.getInt("volume");
        if (volume <= 0) {
            throw new IllegalArgumentException("volume is invalid");
        }
        long[] cells = Spot.decodeCells(result.getString("cells"));
        String rawCreator = result.getString("created_by");
        UUID createdBy = rawCreator == null || rawCreator.isBlank()
                ? null : UUID.fromString(rawCreator);
        Location home = new Location(
                world,
                result.getDouble("home_x"),
                result.getDouble("home_y"),
                result.getDouble("home_z"),
                (float) result.getDouble("home_yaw"),
                (float) result.getDouble("home_pitch")
        );
        String shape = result.getString("shape");
        return new Spot(
                id, result.getString("name"), worldName,
                min[0], min[1], min[2], max[0], max[1], max[2],
                cells, volume, result.getInt("quality"), result.getInt("spot_level"),
                shape == null ? SpotShape.FLOOD : SpotShape.valueOf(shape),
                createdBy, result.getString("created_by_name"),
                result.getLong("created_at"), home, result.getInt("enabled") != 0
        );
    }

    private List<Spot> importLegacy() {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(legacyFile.toFile());
        } catch (IOException | InvalidConfigurationException exception) {
            readFailed = true;
            plugin.getLogger().log(Level.SEVERE,
                    "Could not read spots.yml; keeping it untouched", exception);
            return List.of();
        }
        ConfigurationSection root = yaml.getConfigurationSection("spots");
        if (root == null) {
            if (yaml.contains("spots")) {
                readFailed = true;
                plugin.getLogger().severe(
                        "spots.yml has a non-section 'spots' value; keeping it untouched");
            }
            return List.of();
        }

        List<Spot> spots = new ArrayList<>();
        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) {
                skippedIds.add(id.toLowerCase(Locale.ROOT));
                plugin.getLogger().warning("Skipping invalid spot " + id
                        + " (not a section); the spots.yml file stays as it is");
                continue;
            }
            try {
                String worldName = section.getString("world");
                if (worldName == null || worldName.isBlank()) {
                    throw new IllegalArgumentException("world is missing");
                }
                World world = Bukkit.getWorld(worldName);
                if (world == null) {
                    plugin.getLogger().warning("Keeping spot " + id + " inert: world '"
                            + worldName + "' is not loaded");
                }
                int[] min = vector(section, "min");
                int[] max = vector(section, "max");
                if (min[0] > max[0] || min[1] > max[1] || min[2] > max[2]) {
                    throw new IllegalArgumentException("bounds are inverted");
                }
                int volume = section.getInt("volume", 0);
                if (volume <= 0) {
                    throw new IllegalArgumentException("volume is invalid");
                }
                long[] cells = Spot.decodeCells(section.getString("cells"));
                UUID createdBy = null;
                String createdByRaw = section.getString("created-by", "");
                if (!createdByRaw.isBlank()) {
                    createdBy = UUID.fromString(createdByRaw);
                }
                Location home = new Location(
                        world,
                        section.getDouble("home.x", (min[0] + max[0]) / 2.0 + 0.5),
                        section.getDouble("home.y", max[1] + 1.0),
                        section.getDouble("home.z", (min[2] + max[2]) / 2.0 + 0.5),
                        (float) section.getDouble("home.yaw", 0.0),
                        (float) section.getDouble("home.pitch", 0.0)
                );
                spots.add(new Spot(
                        id, section.getString("name", id), worldName,
                        min[0], min[1], min[2], max[0], max[1], max[2],
                        cells, volume, section.getInt("quality", 0),
                        section.getInt("spot-level", Spot.DEFAULT_LEVEL),
                        SpotShape.valueOf(section.getString("shape", "FLOOD")),
                        createdBy, section.getString("created-by-name", "?"),
                        section.getLong("created-at", System.currentTimeMillis()),
                        home, section.getBoolean("enabled", true)
                ));
            } catch (RuntimeException exception) {
                skippedIds.add(id.toLowerCase(Locale.ROOT));
                plugin.getLogger().warning("Skipping invalid spot " + id + ": "
                        + exception.getMessage() + "; the spots.yml file stays as it is");
            }
        }
        try {
            writeAll(spots);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.SEVERE,
                    "Could not import spots.yml into " + database.describe()
                            + "; the YAML file is untouched", exception);
            return spots;
        }
        plugin.getLogger().info("Imported " + spots.size() + " spot(s) from spots.yml into "
                + database.describe());
        return spots;
    }

    private static int[] vector(ConfigurationSection section, String key) {
        List<Integer> values = section.getIntegerList(key);
        if (values.size() != 3) {
            throw new IllegalArgumentException(key + " must have three coordinates");
        }
        return new int[]{values.get(0), values.get(1), values.get(2)};
    }

    private boolean legacyImported() {
        return "1".equals(database.read(connection -> database.meta(connection, META_IMPORTED)));
    }

    public boolean isReadOnly() {
        return readFailed;
    }

    public boolean isSkipped(String id) {
        return id != null && skippedIds.contains(id.toLowerCase(Locale.ROOT));
    }

    public void saveAsync(Collection<Spot> spots) {
        if (readFailed) {
            plugin.getLogger().warning(
                    "Not saving spots because the database could not be read; fix it and restart");
            return;
        }
        long revisionNumber = revision.incrementAndGet();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> writeAt(spots, revisionNumber));
    }

    public void saveNow(Collection<Spot> spots) {
        if (readFailed) {
            plugin.getLogger().warning(
                    "Not saving spots because the database could not be read; fix it and restart");
            return;
        }
        writeAt(spots, revision.incrementAndGet());
    }

    private void writeAt(Collection<Spot> spots, long revisionNumber) {
        synchronized (ioLock) {
            if (revisionNumber <= persistedRevision.get()) {
                return;
            }
            try {
                writeAll(spots);
                persistedRevision.set(revisionNumber);
            } catch (RuntimeException exception) {
                plugin.getLogger().log(Level.SEVERE,
                        "Could not write " + database.describe(), exception);
            }
        }
    }

    private void writeAll(Collection<Spot> spots) {
        database.write(connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("DELETE FROM spots");
            }
            try (PreparedStatement insert = connection.prepareStatement(INSERT_SPOT)) {
                for (Spot spot : spots) {
                    insert.setString(1, spot.id());
                    insert.setString(2, spot.name());
                    insert.setString(3, spot.worldName());
                    insert.setInt(4, spot.minX());
                    insert.setInt(5, spot.minY());
                    insert.setInt(6, spot.minZ());
                    insert.setInt(7, spot.maxX());
                    insert.setInt(8, spot.maxY());
                    insert.setInt(9, spot.maxZ());
                    insert.setString(10, spot.encodeCells());
                    insert.setInt(11, spot.volume());
                    insert.setInt(12, spot.quality());
                    insert.setInt(13, spot.level());
                    insert.setString(14, spot.shape().name());
                    insert.setString(15, spot.createdBy() == null ? null : spot.createdBy().toString());
                    insert.setString(16, spot.createdByName());
                    insert.setLong(17, spot.createdAt());
                    insert.setDouble(18, spot.home().getX());
                    insert.setDouble(19, spot.home().getY());
                    insert.setDouble(20, spot.home().getZ());
                    insert.setDouble(21, spot.home().getYaw());
                    insert.setDouble(22, spot.home().getPitch());
                    insert.setInt(23, spot.enabled() ? 1 : 0);
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            database.setMeta(connection, META_IMPORTED, "1");
            return null;
        });
    }
}
