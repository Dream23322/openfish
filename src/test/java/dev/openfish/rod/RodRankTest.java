package dev.openfish.rod;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Six named bands derived from the configured level track. */
class RodRankTest {
    @Test
    void theDefaultThirtyLevelTrackUsesFiveLevelBands() {
        assertEquals(RodRank.DECKHAND, RodRank.forLevel(1, 30));
        assertEquals(RodRank.DECKHAND, RodRank.forLevel(5, 30));
        assertEquals(RodRank.ANGLER, RodRank.forLevel(6, 30));
        assertEquals(RodRank.ANGLER, RodRank.forLevel(10, 30));
        assertEquals(RodRank.VETERAN, RodRank.forLevel(11, 30));
        assertEquals(RodRank.MARINER, RodRank.forLevel(16, 30));
        assertEquals(RodRank.CAPTAIN, RodRank.forLevel(21, 30));
        assertEquals(RodRank.LEGEND, RodRank.forLevel(26, 30));
        assertEquals(RodRank.LEGEND, RodRank.forLevel(30, 30));
    }

    @Test
    void nextLevelMovesToTheFirstLevelOfTheNextRank() {
        assertEquals(6, RodRank.nextLevel(1, 30));
        assertEquals(6, RodRank.nextLevel(5, 30));
        assertEquals(11, RodRank.nextLevel(6, 30));
        assertEquals(26, RodRank.nextLevel(25, 30));
        assertEquals(-1, RodRank.nextLevel(30, 30), "the top rank has no next level");
    }

    @Test
    void aLongerOrShorterTrackStillUsesAllSixRanks() {
        assertEquals(RodRank.DECKHAND, RodRank.forLevel(1, 100));
        assertEquals(RodRank.LEGEND, RodRank.forLevel(100, 100));
        assertEquals(RodRank.DECKHAND, RodRank.forLevel(1, 10));
        assertEquals(RodRank.LEGEND, RodRank.forLevel(10, 10));
    }
}
