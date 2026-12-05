package dev.openfish.fishing;

public record Catch(
        FishSpecies species,
        double weightKg,
        double lengthCm,
        SizeTier sizeTier,
        CatchTier catchTier,
        String spotId,
        String spotName,
        int spotQuality,
        long caughtAt
) {
}
