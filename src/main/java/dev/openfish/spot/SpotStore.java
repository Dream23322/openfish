package dev.openfish.spot;

import dev.openfish.OpenFishPlugin;
import dev.openfish.util.FileUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

public final class SpotStore {
    private final OpenFishPlugin plugin;
    private final Path file;
    private final Object ioLock = new Object();
    private final AtomicLong revision = new AtomicLong();
    private final AtomicLong persistedRevision = new AtomicLong();
    private final Map<String, Object> skippedEntries = new LinkedHashMap<>();
    private boolean readFailed;

    public SpotStore(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.file = plugin.getDataFolder().toPath().resolve("spots.yml");
    }

    public List<Spot> load() {
        skippedEntries.clear();
        readFailed = false;
        if (!Files.exists(file)) {
            return List.of();
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
        } catch (IOException | InvalidConfigurationException exception) {
            readFailed = true;
            plugin.getLogger().log(Level.SEVERE, "Could not read spots.yml; keeping it untouched", exception);
            return List.of();
        }

        ConfigurationSection root = yaml.getConfigurationSection("spots");
        if (root == null) {
            if (yaml.contains("spots")) {
                readFailed = true;
                plugin.getLogger().severe("spots.yml has a non-section 'spots' value; keeping it untouched");
            }
            return List.of();
        }

        List<Spot> spots = new ArrayList<>();
        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) {
                Object raw = root.get(id);
                if (raw != null) {
                    skippedEntries.put(id, raw);
                }
                plugin.getLogger().warning("Skipping invalid spot " + id + " (not a section); preserving its raw YAML");
                continue;
            }
            try {
                String worldName = section.getString("world");
                if (worldName == null || worldName.isBlank()) {
                    throw new IllegalArgumentException("world is missing");
                }
                World world = Bukkit.getWorld(worldName);
                if (world == null) {
                    plugin.getLogger().warning("Keeping spot " + id + " inert: world '" + worldName + "' is not loaded");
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

                String name = section.getString("name", id);
                SpotShape shape = SpotShape.valueOf(section.getString("shape", "FLOOD"));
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

                Spot spot = new Spot(
                        id, name, worldName,
                        min[0], min[1], min[2], max[0], max[1], max[2],
                        cells, volume, section.getInt("quality", 0), shape,
                        createdBy, section.getString("created-by-name", "?"),
                        section.getLong("created-at", System.currentTimeMillis()),
                        home, section.getBoolean("enabled", true)
                );
                spots.add(spot);
            } catch (RuntimeException exception) {
                skippedEntries.put(id, section.getValues(true));
                plugin.getLogger().warning("Skipping invalid spot " + id + ": " + exception.getMessage()
                        + "; preserving its YAML");
            }
        }
        return spots;
    }

    private static int[] vector(ConfigurationSection section, String key) {
        List<Integer> values = section.getIntegerList(key);
        if (values.size() != 3) {
            throw new IllegalArgumentException(key + " must have three coordinates");
        }
        return new int[]{values.get(0), values.get(1), values.get(2)};
    }

    public boolean isReadOnly() {
        return readFailed;
    }

    public boolean isSkipped(String id) {
        return id != null && skippedEntries.containsKey(id.toLowerCase(java.util.Locale.ROOT));
    }

    public void saveAsync(Collection<Spot> spots) {
        if (readFailed) {
            plugin.getLogger().warning("Not saving spots.yml because it could not be read; fix the file and restart");
            return;
        }
        String content = toYaml(spots);
        if (content == null) {
            return;
        }
        long revisionNumber = revision.incrementAndGet();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> write(content, revisionNumber));
    }

    public void saveNow(Collection<Spot> spots) {
        if (readFailed) {
            plugin.getLogger().warning("Not saving spots.yml because it could not be read; fix the file and restart");
            return;
        }
        String content = toYaml(spots);
        if (content != null) {
            write(content, revision.incrementAndGet());
        }
    }

    private String toYaml(Collection<Spot> spots) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("version", 1);
        for (Map.Entry<String, Object> entry : skippedEntries.entrySet()) {
            yaml.set("spots." + entry.getKey(), entry.getValue());
        }
        for (Spot spot : spots) {
            String base = "spots." + spot.id() + ".";
            yaml.set(base + "name", spot.name());
            yaml.set(base + "world", spot.worldName());
            yaml.set(base + "min", List.of(spot.minX(), spot.minY(), spot.minZ()));
            yaml.set(base + "max", List.of(spot.maxX(), spot.maxY(), spot.maxZ()));
            yaml.set(base + "volume", spot.volume());
            yaml.set(base + "quality", spot.quality());
            yaml.set(base + "shape", spot.shape().name());
            yaml.set(base + "enabled", spot.enabled());
            yaml.set(base + "created-by", spot.createdBy() == null ? "" : spot.createdBy().toString());
            yaml.set(base + "created-by-name", spot.createdByName());
            yaml.set(base + "created-at", spot.createdAt());
            yaml.set(base + "home.x", spot.home().getX());
            yaml.set(base + "home.y", spot.home().getY());
            yaml.set(base + "home.z", spot.home().getZ());
            yaml.set(base + "home.yaw", spot.home().getYaw());
            yaml.set(base + "home.pitch", spot.home().getPitch());
            yaml.set(base + "cells", spot.encodeCells());
        }
        return yaml.saveToString();
    }

    private void write(String content, long revisionNumber) {
        synchronized (ioLock) {
            if (revisionNumber <= persistedRevision.get()) {
                return;
            }
            try {
                FileUtil.writeAtomic(file, content);
                persistedRevision.set(revisionNumber);
            } catch (IOException exception) {
                plugin.getLogger().log(Level.SEVERE, "Could not write spots.yml", exception);
            }
        }
    }
}
