package dev.openfish.stats;

import dev.openfish.fishing.SpecialFish;

public record CatchRecord(
        String speciesKey,
        String speciesName,
        double weightKg,
        double lengthCm,
        String spotId,
        String spotName,
        long caughtAt,
        SpecialFish special
) {
    public CatchRecord(String speciesKey, String speciesName, double weightKg, double lengthCm,
                       String spotId, String spotName, long caughtAt) {
        this(speciesKey, speciesName, weightKg, lengthCm, spotId, spotName, caughtAt, null);
    }
}
