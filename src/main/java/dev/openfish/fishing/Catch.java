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
        long caughtAt,
        SpecialFish special
) {
    /** An ordinary catch with no legendary variant. */
    public Catch(FishSpecies species, double weightKg, double lengthCm, SizeTier sizeTier,
                 CatchTier catchTier, String spotId, String spotName, int spotQuality, long caughtAt) {
        this(species, weightKg, lengthCm, sizeTier, catchTier, spotId, spotName, spotQuality, caughtAt, null);
    }

    public String displayName() {
        return special == null ? species.displayName() : special.displayName();
    }

    public boolean legendary() {
        return special != null;
    }
}
