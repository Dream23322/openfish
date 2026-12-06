package dev.openfish.stats;

/**
 * One entry of a player's fishing log.
 *
 * <p>The first catch fills the entry, later catches only raise the personal
 * bests and the count. Keys are {@link dev.openfish.fishing.FishSpecies} enum
 * names, so a retuned display name never splits an entry.</p>
 */
public record SpeciesRecord(
        String speciesKey,
        int count,
        double bestKg,
        double bestCm,
        long firstAt
) {
    public SpeciesRecord {
        speciesKey = speciesKey == null ? "" : speciesKey;
        count = Math.max(1, count);
        bestKg = Double.isNaN(bestKg) || bestKg < 0 ? 0 : bestKg;
        bestCm = Double.isNaN(bestCm) || bestCm < 0 ? 0 : bestCm;
        firstAt = Math.max(0, firstAt);
    }

    /** The entry after another catch of the same species. */
    public SpeciesRecord withCatch(double kg, double cm, long at) {
        return new SpeciesRecord(
                speciesKey,
                count + 1,
                Math.max(bestKg, kg),
                Math.max(bestCm, cm),
                firstAt <= 0 ? at : firstAt
        );
    }
}
