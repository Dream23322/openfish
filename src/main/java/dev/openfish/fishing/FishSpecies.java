package dev.openfish.fishing;

import org.bukkit.Material;

import java.util.concurrent.ThreadLocalRandom;

public enum FishSpecies {
    COD("Cod", Material.COD, 0.35, 6.0, 25, 75, 45, 8),
    SALMON("Salmon", Material.SALMON, 1.0, 9.0, 30, 90, 30, 12),
    TROPICAL_FISH("Tropical Fish", Material.TROPICAL_FISH, 0.05, 1.2, 8, 30, 15, 18),
    PUFFERFISH("Pufferfish", Material.PUFFERFISH, 0.15, 2.0, 10, 35, 10, 16);

    private final String displayName;
    private final Material material;
    private final double minKg;
    private final double maxKg;
    private final double minCm;
    private final double maxCm;
    private final int weight;
    private final int baseXp;

    FishSpecies(String displayName, Material material, double minKg, double maxKg,
                double minCm, double maxCm, int weight, int baseXp) {
        this.displayName = displayName;
        this.material = material;
        this.minKg = minKg;
        this.maxKg = maxKg;
        this.minCm = minCm;
        this.maxCm = maxCm;
        this.weight = weight;
        this.baseXp = baseXp;
    }

    public String displayName() {
        return displayName;
    }

    public Material material() {
        return material;
    }

    public double minKg() {
        return minKg;
    }

    public double maxKg() {
        return maxKg;
    }

    public double minCm() {
        return minCm;
    }

    public double maxCm() {
        return maxCm;
    }

    public int weight() {
        return weight;
    }

    public int baseXp() {
        return baseXp;
    }

    public double meanKg() {
        return (minKg + maxKg) / 2.0;
    }

    public static FishSpecies fromMaterial(Material material) {
        for (FishSpecies species : values()) {
            if (species.material == material) {
                return species;
            }
        }
        return null;
    }

    public static FishSpecies random(ThreadLocalRandom random) {
        int roll = random.nextInt(100);
        int cursor = 0;
        for (FishSpecies species : values()) {
            cursor += species.weight;
            if (roll < cursor) {
                return species;
            }
        }
        return COD;
    }
}
