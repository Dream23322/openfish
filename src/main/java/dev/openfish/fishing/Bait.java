package dev.openfish.fishing;

/**
 * Bait progression: every upgrade unlocks two more fish tiers, up to tier 10.
 *
 * <p>Bait is bought with the same junk coins as rod levels. The five levels
 * cover the ten tiers, so level 1 catches tiers 1-2, level 2 catches 1-4 and
 * a fully upgraded bait reaches every species.</p>
 */
public final class Bait {
    public static final int MAX_LEVEL = 5;
    public static final int MAX_FISH_TIER = FishSpecies.MAX_TIER;

    /** Cost of the upgrade from level 1 to 2, 2 to 3, 3 to 4 and 4 to 5. */
    private static final long[] UPGRADE_COSTS = {100L, 150L, 200L, 250L};

    private Bait() {
    }

    /** Highest fish tier a bait level can hook. */
    public static int maxFishTier(int level) {
        return Math.min(MAX_FISH_TIER, Math.max(1, level) * 2);
    }

    /** Coins needed for the next level, or 0 when the bait is maxed. */
    public static long upgradeCost(int level) {
        if (level < 1 || level >= MAX_LEVEL) {
            return 0L;
        }
        return UPGRADE_COSTS[level - 1];
    }
}
