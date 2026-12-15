package dev.openfish.fishing;

import java.util.concurrent.ThreadLocalRandom;

public enum CatchTier {
    GOOD("GOOD CATCH", "#4ADE80"),
    GREAT("GREAT CATCH", "#60A5FA"),
    OUTSTANDING("OUTSTANDING CATCH", "#F59E0B");

    private final String displayName;
    private final String color;

    CatchTier(String displayName, String color) {
        this.displayName = displayName;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public String color() {
        return color;
    }

    /** Base OUTSTANDING chance; Lure tuning adds up to 2 percentage points. */
    private static final double OUTSTANDING_BASE = 0.01;
    private static final double OUTSTANDING_TUNED = 0.02;
    /** Base GREAT-or-better chance; Lure tuning adds up to 10 percentage points. */
    private static final double GREAT_BASE = 0.11;
    private static final double GREAT_TUNED = 0.10;

    public static CatchTier roll(ThreadLocalRandom random) {
        return roll(random, 0.0);
    }

    /** Rolls a catch tier, with Lure's streak tuning (0-1) raising the odds. */
    public static CatchTier roll(ThreadLocalRandom random, double lureTuning) {
        double tuning = Math.max(0.0, Math.min(1.0, lureTuning));
        double roll = random.nextDouble();
        if (roll < OUTSTANDING_BASE + OUTSTANDING_TUNED * tuning) {
            return OUTSTANDING;
        }
        if (roll < GREAT_BASE + GREAT_TUNED * tuning) {
            return GREAT;
        }
        return GOOD;
    }

    /** OUTSTANDING chance at this tuning, exposed for tests and docs. */
    static double outstandingChance(double lureTuning) {
        double tuning = Math.max(0.0, Math.min(1.0, lureTuning));
        return OUTSTANDING_BASE + OUTSTANDING_TUNED * tuning;
    }

    /** GREAT-or-better chance at this tuning, exposed for tests and docs. */
    static double greatChance(double lureTuning) {
        double tuning = Math.max(0.0, Math.min(1.0, lureTuning));
        return GREAT_BASE + GREAT_TUNED * tuning;
    }
}
