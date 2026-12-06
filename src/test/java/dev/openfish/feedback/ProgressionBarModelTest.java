package dev.openfish.feedback;

import dev.openfish.util.Fmt;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pure part of the HUD: fill fraction, placeholders and streak cap. */
class ProgressionBarModelTest {
    @Test
    void progressRunsFromZeroToTheNextThreshold() {
        ProgressionBarModel.View start = ProgressionBarModel.view(
                250, 2, 30, 250, 575, 0, 10, 0.05);
        assertEquals(0.0f, start.progress(), 0.0001f);

        ProgressionBarModel.View middle = ProgressionBarModel.view(
                50, 1, 30, 0, 100, 0, 10, 0.05);
        assertEquals(0.5f, middle.progress(), 0.0001f);

        ProgressionBarModel.View above = ProgressionBarModel.view(
                999, 2, 30, 250, 575, 0, 10, 0.05);
        assertEquals(1.0f, above.progress(), 0.0001f);
    }

    @Test
    void aNewLevelStartsEmptyAgain() {
        ProgressionBarModel.View view = ProgressionBarModel.view(
                575, 3, 30, 575, 975, 0, 10, 0.05);

        assertEquals(0.0f, view.progress(), 0.0001f);
        assertEquals("boss-bar-level", view.messageKey());
        assertEquals("575", view.placeholders().get("xp"));
        assertEquals("975", view.placeholders().get("next"));
    }

    @Test
    void theMaximumLevelIsFullAndUsesTheMaxMessage() {
        ProgressionBarModel.View view = ProgressionBarModel.view(
                37_700, 30, 30, 37_700, 37_700, 0, 10, 0.05);

        assertEquals(1.0f, view.progress(), 0.0001f);
        assertTrue(view.maxed());
        assertEquals("boss-bar-max", view.messageKey());
        assertEquals("37,700", view.placeholders().get("xp"));
    }

    @Test
    void theStreakBonusStopsAtTheConfiguredStepCap() {
        ProgressionBarModel.View view = ProgressionBarModel.view(
                100, 1, 30, 0, 250, 50, 10, 0.05);

        assertEquals("10", view.placeholders().get("streak"));
        assertEquals("50", view.placeholders().get("bonus"));
        assertFalse(view.maxed());
    }

    @Test
    void aDegenerateGapDoesNotDivideByZero() {
        ProgressionBarModel.View view = ProgressionBarModel.view(
                10, 1, 30, 10, 10, 0, 10, 0.05);

        assertEquals(0.0f, view.progress(), 0.0001f);
    }

    @Test
    void theTextBarFillsExactlyAndClamps() {
        assertEquals("▱▱▱▱", Fmt.bar(0, 10, 4));
        assertEquals("▰▰▱▱", Fmt.bar(5, 10, 4));
        assertEquals("▰▰▰▰", Fmt.bar(20, 10, 4));
        assertEquals("▱▱▱▱", Fmt.bar(0, 0, 4));
        assertEquals("▰▰▰▰", Fmt.bar(1, 0, 4));
    }
}
