package dev.openfish.spot;

import dev.openfish.config.OpenFishConfig;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class SpotBuilder {
    private static final int[][] FACES = {
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}
    };

    private SpotBuilder() {
    }

    public static BuildResult build(World world, Block seed, CreateRequest request, OpenFishConfig config) {
        long started = System.nanoTime();
        int cap = config.maxVolume();
        Set<Long> cells;

        if (request.shape() == SpotShape.FLOOD) {
            cells = flood(world, seed, config, cap);
            if (cells == null) {
                return BuildResult.error("TOO_LARGE", cap + 1);
            }
        } else {
            cells = shaped(world, seed, request.radius(), request.shape(), config, cap);
            if (cells == null) {
                return BuildResult.error("TOO_LARGE", cap + 1);
            }
        }

        if (cells.isEmpty()) {
            return BuildResult.error("NO_WATER", 0);
        }
        if (cells.size() < config.minVolume()) {
            return BuildResult.error("TOO_SMALL", cells.size());
        }

        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        Map<Long, int[]> columns = new HashMap<>();

        for (long packed : cells) {
            int x = PackedPos.x(packed);
            int y = PackedPos.y(packed);
            int z = PackedPos.z(packed);
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);

            long columnKey = (((long) x) << 32) | (z & 0xFFFFFFFFL);
            int[] range = columns.get(columnKey);
            if (range == null) {
                columns.put(columnKey, new int[]{y, y});
            } else {
                range[0] = Math.min(range[0], y);
                range[1] = Math.max(range[1], y);
            }
        }

        int quality = quality(world, cells.size(), columns, maxY, config);
        long elapsedMs = Math.max(0, (System.nanoTime() - started) / 1_000_000L);
        return BuildResult.success(cells, minX, minY, minZ, maxX, maxY, maxZ, quality, elapsedMs);
    }

    private static Set<Long> flood(World world, Block seed, OpenFishConfig config, int cap) {
        Set<Long> cells = new LinkedHashSet<>();
        Set<Long> seen = new HashSet<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();

        long start = PackedPos.pack(seed.getX(), seed.getY(), seed.getZ());
        seen.add(start);
        queue.add(start);

        while (!queue.isEmpty()) {
            long packed = queue.removeFirst();
            int x = PackedPos.x(packed);
            int y = PackedPos.y(packed);
            int z = PackedPos.z(packed);
            if (!isFishable(world.getBlockAt(x, y, z), config)) {
                continue;
            }
            cells.add(packed);
            if (cells.size() > cap) {
                return null;
            }
            for (int[] face : FACES) {
                int nx = x + face[0];
                int ny = y + face[1];
                int nz = z + face[2];
                long neighbor = PackedPos.pack(nx, ny, nz);
                if (seen.add(neighbor)) {
                    queue.addLast(neighbor);
                }
            }
        }
        return cells;
    }

    private static Set<Long> shaped(World world, Block seed, int radius, SpotShape shape,
                                    OpenFishConfig config, int cap) {
        Set<Long> cells = new LinkedHashSet<>();
        int cx = seed.getX();
        int cy = seed.getY();
        int cz = seed.getZ();
        int radiusSquared = radius * radius;

        for (int dy = -radius; dy <= radius; dy++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    if (shape == SpotShape.CIRCLE && dx * dx + dz * dz > radiusSquared) {
                        continue;
                    }
                    Block block = world.getBlockAt(cx + dx, cy + dy, cz + dz);
                    if (!isFishable(block, config)) {
                        continue;
                    }
                    cells.add(PackedPos.pack(block.getX(), block.getY(), block.getZ()));
                    if (cells.size() > cap) {
                        return null;
                    }
                }
            }
        }
        return cells;
    }

    private static int quality(World world, int volume, Map<Long, int[]> columns, int maxY, OpenFishConfig config) {
        double sizeScore = Math.log10(Math.max(1, volume)) / Math.log10(Math.max(10, config.maxVolume()));
        sizeScore = Math.max(0, Math.min(1, sizeScore));

        long depthSum = 0;
        for (int[] range : columns.values()) {
            depthSum += range[1] - range[0] + 1;
        }
        double averageDepth = columns.isEmpty() ? 0 : (double) depthSum / columns.size();
        double depthScore = Math.max(0, Math.min(1, averageDepth / 10.0));

        int open = 0;
        int sampled = 0;
        int step = Math.max(1, columns.size() / 32);
        int index = 0;
        for (long columnKey : columns.keySet()) {
            if (index++ % step != 0) {
                continue;
            }
            int x = (int) (columnKey >> 32);
            int z = (int) columnKey;
            int highest = world.getHighestBlockYAt(x, z);
            if (highest <= maxY) {
                open++;
            }
            sampled++;
        }
        double openScore = sampled == 0 ? 0 : (double) open / sampled;

        int score = (int) Math.round(sizeScore * 45.0 + depthScore * 35.0 + openScore * 20.0);
        return Math.max(0, Math.min(100, score));
    }

    public static boolean isFishable(Block block, OpenFishConfig config) {
        Material type = block.getType();
        if (type == Material.WATER
                || type == Material.KELP
                || type == Material.KELP_PLANT
                || type == Material.SEAGRASS
                || type == Material.TALL_SEAGRASS) {
            return true;
        }
        if (config.allowBubbleColumns() && type == Material.BUBBLE_COLUMN) {
            return true;
        }
        BlockData data = block.getBlockData();
        return data instanceof Waterlogged waterlogged && waterlogged.isWaterlogged();
    }
}
