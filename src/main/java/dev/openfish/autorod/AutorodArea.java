package dev.openfish.autorod;

import org.bukkit.Location;

public record AutorodArea(
        String world,
        int minX, int minY, int minZ,
        int maxX, int maxY, int maxZ
) {
    public AutorodArea {
        world = world == null ? "" : world;
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("autorod bounds are inverted");
        }
    }

    public long volume() {
        return (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
    }

    public String dimensions() {
        return (maxX - minX + 1) + "x" + (maxY - minY + 1) + "x" + (maxZ - minZ + 1);
    }

    public boolean contains(Location location) {
        if (location == null || location.getWorld() == null || !world.equals(location.getWorld().getName())) {
            return false;
        }
        return contains(location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX
                && y >= minY && y <= maxY
                && z >= minZ && z <= maxZ;
    }
}
