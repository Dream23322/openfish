package dev.openfish.fishing;

import org.junit.jupiter.api.Test;

import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Bait unlocks two fish tiers per level and every species has a 1-10 tier. */
class BaitTest {
    @Test
    void eachBaitLevelAddsTwoFishTiersUpToTen() {
        assertEquals(2, Bait.maxFishTier(0), "clamped levels still start at tier 1-2");
        assertEquals(2, Bait.maxFishTier(1));
        assertEquals(4, Bait.maxFishTier(2));
        assertEquals(6, Bait.maxFishTier(3));
        assertEquals(8, Bait.maxFishTier(4));
        assertEquals(10, Bait.maxFishTier(5));
    }

    @Test
    void theFourUpgradesCostOneHundredToTwoHundredFifty() {
        assertEquals(100L, Bait.upgradeCost(1));
        assertEquals(150L, Bait.upgradeCost(2));
        assertEquals(200L, Bait.upgradeCost(3));
        assertEquals(250L, Bait.upgradeCost(4));
        assertEquals(0L, Bait.upgradeCost(Bait.MAX_LEVEL));
        assertEquals(0L, Bait.upgradeCost(0));
    }

    @Test
    void everyFishHasATierAndEveryTierHasAtLeastOneFish() {
        boolean[] populated = new boolean[Bait.MAX_FISH_TIER + 1];
        for (FishSpecies species : FishSpecies.values()) {
            int tier = species.tier();
            assertTrue(tier >= 1 && tier <= Bait.MAX_FISH_TIER,
                    () -> species + " has an invalid tier " + tier);
            populated[tier] = true;
        }
        for (int tier = 1; tier <= Bait.MAX_FISH_TIER; tier++) {
            assertTrue(populated[tier], "tier " + tier + " needs at least one species");
        }
    }

    @Test
    void startingBaitNeverRollsAboveTierTwo() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int roll = 0; roll < 5_000; roll++) {
            FishSpecies species = FishSpecies.random(random, Bait.maxFishTier(1));
            assertTrue(species.tier() <= 2,
                    () -> "bait 1 rolled " + species + " at tier " + species.tier());
        }
    }

    @Test
    void maxedBaitCanReachTierTen() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        boolean reached = false;
        for (int roll = 0; roll < 200_000 && !reached; roll++) {
            reached = FishSpecies.random(random, Bait.maxFishTier(Bait.MAX_LEVEL)).tier() == 10;
        }
        assertTrue(reached, "bait 5 has to make tier 10 species hookable");
    }
}
