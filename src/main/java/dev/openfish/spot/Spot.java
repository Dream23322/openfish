package dev.openfish.spot;

import dev.openfish.fishing.FishSpecies;
import org.bukkit.Location;

import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.UUID;

public final class Spot {
    public static final int MIN_LEVEL = 1;
    public static final int MAX_LEVEL = FishSpecies.MAX_TIER;
    public static final int DEFAULT_LEVEL = MAX_LEVEL;
    public static final int MIN_QUALITY = 0;
    public static final int MAX_QUALITY = 100;

    private final String id;
    private final String worldName;
    private final int minX;
    private final int minY;
    private final int minZ;
    private final int maxX;
    private final int maxY;
    private final int maxZ;
    private final long[] cells;
    private final int volume;
    private int quality;
    private int level;
    private final SpotShape shape;
    private final UUID createdBy;
    private final String createdByName;
    private final long createdAt;
    private final Location home;

    private String name;
    private boolean enabled;

    public Spot(String id, String name, String worldName,
                int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                long[] cells, int volume, int quality, SpotShape shape,
                UUID createdBy, String createdByName, long createdAt,
                Location home, boolean enabled) {
        this(id, name, worldName, minX, minY, minZ, maxX, maxY, maxZ,
                cells, volume, quality, DEFAULT_LEVEL, shape, createdBy, createdByName,
                createdAt, home, enabled);
    }

    public Spot(String id, String name, String worldName,
                int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                long[] cells, int volume, int quality, int level, SpotShape shape,
                UUID createdBy, String createdByName, long createdAt,
                Location home, boolean enabled) {
        this.id = id;
        this.name = name;
        this.worldName = worldName;
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxY = maxY;
        this.maxZ = maxZ;
        this.cells = cells.clone();
        int requiredWords = (int) (((long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1) + 63) / 64);
        if (this.cells.length < requiredWords) {
            throw new IllegalArgumentException("cell data does not cover the recorded bounds");
        }
        this.volume = volume;
        this.quality = Math.max(MIN_QUALITY, Math.min(MAX_QUALITY, quality));
        this.level = Math.max(MIN_LEVEL, Math.min(MAX_LEVEL, level));
        this.shape = shape;
        this.createdBy = createdBy;
        this.createdByName = createdByName;
        this.createdAt = createdAt;
        this.home = home.clone();
        this.enabled = enabled;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String worldName() {
        return worldName;
    }

    public int minX() {
        return minX;
    }

    public int minY() {
        return minY;
    }

    public int minZ() {
        return minZ;
    }

    public int maxX() {
        return maxX;
    }

    public int maxY() {
        return maxY;
    }

    public int maxZ() {
        return maxZ;
    }

    public int volume() {
        return volume;
    }

    public int quality() {
        return quality;
    }

    public void setQuality(int quality) {
        this.quality = Math.max(MIN_QUALITY, Math.min(MAX_QUALITY, quality));
    }

    /** Highest fish tier this spot can yield; bait caps it too. */
    public int level() {
        return level;
    }

    public void setLevel(int level) {
        this.level = Math.max(MIN_LEVEL, Math.min(MAX_LEVEL, level));
    }

    public SpotShape shape() {
        return shape;
    }

    public UUID createdBy() {
        return createdBy;
    }

    public String createdByName() {
        return createdByName;
    }

    public long createdAt() {
        return createdAt;
    }

    public Location home() {
        return home.clone();
    }

    public boolean enabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean contains(Location location) {
        if (location.getWorld() == null) {
            return false;
        }
        return contains(location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    public boolean contains(String world, int x, int y, int z) {
        if (!worldName.equals(world)) {
            return false;
        }
        if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ) {
            return false;
        }
        int index = index(x, y, z);
        if (index < 0 || index >= cells.length * 64) {
            return false;
        }
        return (cells[index >>> 6] & (1L << (index & 63))) != 0;
    }

    public boolean containsPacked(String world, long packed) {
        return contains(world, PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
    }

    private int index(int x, int y, int z) {
        int width = maxX - minX + 1;
        int depth = maxZ - minZ + 1;
        return ((y - minY) * depth + (z - minZ)) * width + (x - minX);
    }

    public boolean overlapsCells(Iterable<Long> candidate) {
        for (long packed : candidate) {
            if (containsPacked(worldName, packed)) {
                return true;
            }
        }
        return false;
    }

    public String dimensions() {
        return (maxX - minX + 1) + "x" + (maxY - minY + 1) + "x" + (maxZ - minZ + 1);
    }

    public String encodeCells() {
        ByteBuffer buffer = ByteBuffer.allocate(cells.length * Long.BYTES);
        buffer.asLongBuffer().put(cells);
        return Base64.getEncoder().encodeToString(buffer.array());
    }

    public static long[] bitsetFromCells(java.util.Set<Long> packedCells,
                                         int minX, int minY, int minZ,
                                         int maxX, int maxY, int maxZ) {
        int width = maxX - minX + 1;
        int height = maxY - minY + 1;
        int depth = maxZ - minZ + 1;
        long bboxVolume = (long) width * height * depth;
        long[] bits = new long[(int) ((bboxVolume + 63) / 64)];
        for (long packed : packedCells) {
            int x = PackedPos.x(packed);
            int y = PackedPos.y(packed);
            int z = PackedPos.z(packed);
            int index = ((y - minY) * depth + (z - minZ)) * width + (x - minX);
            if (index < 0 || index >= bits.length * 64) {
                continue;
            }
            bits[index >>> 6] |= 1L << (index & 63);
        }
        return bits;
    }

    public static long[] decodeCells(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            throw new IllegalArgumentException("missing cell data");
        }
        byte[] bytes = Base64.getDecoder().decode(encoded);
        if (bytes.length % Long.BYTES != 0) {
            throw new IllegalArgumentException("cell data is not a long array");
        }
        long[] result = new long[bytes.length / Long.BYTES];
        ByteBuffer.wrap(bytes).asLongBuffer().get(result);
        return result;
    }

    public static String qualityLabel(int quality) {
        if (quality < 40) {
            return "BASIC";
        }
        if (quality < 60) {
            return "DECENT";
        }
        if (quality < 80) {
            return "GOOD";
        }
        if (quality < 95) {
            return "EXCELLENT";
        }
        return "PERFECT";
    }

    public static String qualityColor(int quality) {
        if (quality < 40) {
            return "#9CA3AF";
        }
        if (quality < 60) {
            return "#4ADE80";
        }
        if (quality < 80) {
            return "#38BDF8";
        }
        if (quality < 95) {
            return "#A78BFA";
        }
        return "#F59E0B";
    }
}
