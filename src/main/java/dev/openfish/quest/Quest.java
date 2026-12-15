package dev.openfish.quest;

import dev.openfish.fishing.Catch;

/**
 * One daily or weekly fishing contract.
 *
 * <p>The id carries the period, so a stored progress row belongs to exactly
 * one rotation. A new period therefore starts at zero without a reset job: the
 * old ids simply stop being read.</p>
 *
 * @param id     stable storage key, for example {@code d20345-0}
 * @param type   what the quest counts
 * @param target progress needed to complete it
 * @param tier   lowest fish tier for {@link QuestType#CATCH_TIER}
 * @param minKg  lowest weight for {@link QuestType#CATCH_WEIGHT}
 * @param weekly true for the weekly slot
 * @param period rotation number the quest belongs to
 */
public record Quest(
        String id,
        QuestType type,
        int target,
        int tier,
        double minKg,
        boolean weekly,
        long period
) {
    public Quest {
        target = Math.max(1, target);
    }

    /** True when this catch moves the counter by one. */
    public boolean matches(Catch caught) {
        if (caught == null) {
            return false;
        }
        return switch (type) {
            case CATCH_FISH -> true;
            case CATCH_TIER -> caught.species().tier() >= tier;
            case CATCH_WEIGHT -> caught.weightKg() >= minKg;
            case CATCH_STREAK -> false;
        };
    }

    /** A streak quest records the best streak, not a count of catches. */
    public boolean streakBased() {
        return type == QuestType.CATCH_STREAK;
    }
}
