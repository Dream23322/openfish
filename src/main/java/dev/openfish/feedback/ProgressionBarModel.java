package dev.openfish.feedback;

import dev.openfish.util.Fmt;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure math and text data for the progression boss bar.
 *
 * <p>The rendered bar is client-side and cannot be asserted by MockBukkit, so
 * every decision that can be wrong — the filled fraction, the max-level state,
 * the placeholders and the streak cap — is computed here and covered by unit
 * tests. {@link ProgressionBarManager} only feeds this view to Adventure.</p>
 */
public final class ProgressionBarModel {
    private ProgressionBarModel() {
    }

    public record View(
            String messageKey,
            Map<String, String> placeholders,
            float progress,
            boolean maxed
    ) {
    }

    /**
     * Builds the bar view for one player.
     *
     * @param xp             stored XP
     * @param level          displayed level, at least 1
     * @param maxLevel       configured maximum
     * @param levelStartXp   XP threshold of the current level
     * @param nextLevelXp    XP threshold of the next level (or max-level total)
     * @param streak         current catch streak
     * @param maxStreakSteps streak steps the bonus is capped at
     * @param bonusPerStep   bonus fraction per streak step, e.g. 0.05
     */
    public static View view(long xp, int level, int maxLevel,
                            long levelStartXp, long nextLevelXp,
                            int streak, int maxStreakSteps, double bonusPerStep) {
        int safeLevel = Math.max(1, level);
        int safeMax = Math.max(1, maxLevel);
        boolean maxed = safeLevel >= safeMax;
        long start = Math.max(0, levelStartXp);
        long next = Math.max(start, nextLevelXp);
        float progress;
        if (maxed) {
            progress = 1.0f;
        } else if (next <= start) {
            // A degenerate curve (for example a 0 XP gap) must not divide by
            // zero; the bar simply stays empty until the next level exists.
            progress = 0.0f;
        } else {
            double ratio = (xp - start) / (double) (next - start);
            progress = (float) Math.max(0.0, Math.min(1.0, ratio));
        }
        int steps = Math.max(0, Math.min(streak, Math.max(0, maxStreakSteps)));
        int bonus = (int) Math.round(steps * Math.max(0.0, bonusPerStep) * 100.0);
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("level", Integer.toString(safeLevel));
        placeholders.put("max", Integer.toString(safeMax));
        placeholders.put("xp", Fmt.number(xp));
        placeholders.put("next", Fmt.number(next));
        placeholders.put("streak", Integer.toString(steps));
        placeholders.put("bonus", Integer.toString(bonus));
        return new View(maxed ? "boss-bar-max" : "boss-bar-level",
                Map.copyOf(placeholders), progress, maxed);
    }
}
