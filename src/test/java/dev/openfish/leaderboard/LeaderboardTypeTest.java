package dev.openfish.leaderboard;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A swing moves to the next ranking, visiting each one and wrapping around. */
class LeaderboardTypeTest {
    @Test
    void nextVisitsEveryRankingOnceAndWrapsAround() {
        LeaderboardType type = LeaderboardType.values()[0];
        Set<LeaderboardType> seen = EnumSet.noneOf(LeaderboardType.class);
        for (int step = 0; step < LeaderboardType.values().length; step++) {
            assertTrue(seen.add(type), "every ranking must be visited exactly once");
            type = type.next();
        }

        assertEquals(LeaderboardType.values()[0], type, "the cycle must wrap back to the first ranking");
        assertEquals(LeaderboardType.values().length, seen.size());
    }

    @Test
    void speciesHasNaturalAliases() {
        assertEquals(LeaderboardType.SPECIES, LeaderboardType.parse("species"));
        assertEquals(LeaderboardType.SPECIES, LeaderboardType.parse("collection"));
        assertEquals(LeaderboardType.SPECIES, LeaderboardType.parse("log"));
    }
}
