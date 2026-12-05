package dev.openfish.spot;

import java.util.Set;

public record BuildResult(
        Set<Long> cells,
        int minX,
        int minY,
        int minZ,
        int maxX,
        int maxY,
        int maxZ,
        int quality,
        long elapsedMs,
        int volume,
        String error
) {
    public static BuildResult success(Set<Long> cells, int minX, int minY, int minZ,
                                      int maxX, int maxY, int maxZ, int quality, long elapsedMs) {
        return new BuildResult(cells, minX, minY, minZ, maxX, maxY, maxZ, quality, elapsedMs, cells.size(), null);
    }

    public static BuildResult error(String error, int volume) {
        return new BuildResult(Set.of(), 0, 0, 0, 0, 0, 0, 0, 0, volume, error);
    }

    public boolean success() {
        return error == null;
    }

    public int width() {
        return maxX - minX + 1;
    }

    public int height() {
        return maxY - minY + 1;
    }

    public int depth() {
        return maxZ - minZ + 1;
    }

    public String dimensions() {
        return width() + "x" + height() + "x" + depth();
    }
}
