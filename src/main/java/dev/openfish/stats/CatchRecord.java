package dev.openfish.stats;

public record CatchRecord(
        String speciesKey,
        String speciesName,
        double weightKg,
        double lengthCm,
        String spotId,
        String spotName,
        long caughtAt
) {
}
