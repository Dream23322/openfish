package dev.openfish.fishing;

/**
 * Bait progression: every upgrade unlocks two more fish tiers, up to tier 15.
 *
 * <p>Bait is bought with the same junk coins as rod levels. The first five
 * levels cover tiers 1-10 (level 1 catches tiers 1-2, level 5 catches all ten
 * regular tiers). Levels 6-8 are the abyssal bait: they open tiers 11-15 and
 * need the rod to reach {@code rods.abyssal-unlock-level} (100 by default).</p>
 */
public final class Bait {
    public static final int MAX_LEVEL = 8;
    public static final int MAX_FISH_TIER = FishSpecies.MAX_TIER;
    /** First bait level that belongs to the abyssal depths. */
    public static final int ABYSSAL_BAIT_LEVEL = 6;

    /** Cost of each upgrade from level 1 up to level 8. */
    private static final long[] UPGRADE_COSTS = {100L, 150L, 200L, 250L, 400L, 650L, 900L};

    private Bait() {
    }

    /** Highest fish tier a bait level can hook. */
    public static int maxFishTier(int level) {
        int safe = Math.max(1, Math.min(MAX_LEVEL, level));
        if (safe < ABYSSAL_BAIT_LEVEL) {
            return Math.min(MAX_FISH_TIER, safe * 2);
        }
        return Math.min(MAX_FISH_TIER, 10 + (safe - 5) * 2);
    }

    /** True when the bait level itself is an abyssal upgrade (level 6 or higher). */
    public static boolean isAbyssalLevel(int level) {
        return level >= ABYSSAL_BAIT_LEVEL;
    }

    /** True when moving from {@code currentLevel} needs the abyssal unlock. */
    public static boolean needsAbyssalUnlock(int currentLevel) {
        return isAbyssalLevel(currentLevel + 1);
    }

    /** Coins needed for the next level, or 0 when the bait is maxed. */
    public static long upgradeCost(int level) {
        if (level < 1 || level >= MAX_LEVEL) {
            return 0L;
        }
        return level - 1 < UPGRADE_COSTS.length ? UPGRADE_COSTS[level - 1] : 0L;
    }
}
