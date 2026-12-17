package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lure slowly tunes the RNG as the catch streak grows. */
class LureTuningTest extends PluginTestBase {
    @Test
    void tuningGrowsSlowlyWithLureAndStreakAndCapsAtOne() {
        assertEquals(0.0, plugin.rods().lureTuning(0, 100), 1e-9);
        assertEquals(0.0, plugin.rods().lureTuning(5, 0), 1e-9);
        assertEquals(0.025, plugin.rods().lureTuning(2, 5), 1e-9);
        assertEquals(0.625, plugin.rods().lureTuning(10, 25), 1e-9);
        assertEquals(1.0, plugin.rods().lureTuning(10, 1000), 1e-9);

        plugin.getConfig().set("rods.lure-rng-per-step", 0.0);
        assertEquals(0.0, plugin.rods().lureTuning(10, 100), 1e-9);
    }

    @Test
    void rareSpeciesGainWeightOnlyWhenTuned() {
        assertEquals(FishSpecies.CARP.weight(), FishSpecies.CARP.rarityWeight(1.0), 1e-9,
                "tier 1 keeps its base weight");
        assertEquals(FishSpecies.BLUE_WHALE.weight() * (1.0 + 0.15 * 9),
                FishSpecies.BLUE_WHALE.rarityWeight(1.0), 1e-9);
        assertEquals(FishSpecies.MEGALODON.weight() * (1.0 + 0.15 * 14),
                FishSpecies.MEGALODON.rarityWeight(1.0), 1e-9);
        assertEquals(FishSpecies.BLUE_WHALE.weight(), FishSpecies.BLUE_WHALE.rarityWeight(0.0), 1e-9);
    }

    @Test
    void tunedSpeciesRollsSkewTowardHigherTiers() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int rounds = 20_000;
        long plain = 0;
        long tuned = 0;
        for (int round = 0; round < rounds; round++) {
            plain += FishSpecies.random(random, 10).tier();
            tuned += FishSpecies.random(random, 10, 1.0).tier();
        }
        assertTrue(tuned > plain + rounds * 0.2,
                "full tuning has to shift the species roll: plain=" + plain + ", tuned=" + tuned);
    }

    @Test
    void catchTierOddsImproveWithTuning() {
        assertEquals(0.01, CatchTier.outstandingChance(0.0), 1e-9);
        assertEquals(0.11, CatchTier.greatChance(0.0), 1e-9);
        assertEquals(0.03, CatchTier.outstandingChance(1.0), 1e-9);
        assertEquals(0.21, CatchTier.greatChance(1.0), 1e-9);
        assertEquals(CatchTier.outstandingChance(1.0), CatchTier.outstandingChance(5.0), 1e-9,
                "tuning is clamped to 0..1");
    }

    @Test
    void catchTierRollsUseTheTunedOdds() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int rounds = 40_000;
        int great = 0;
        int outstanding = 0;
        for (int round = 0; round < rounds; round++) {
            CatchTier tier = CatchTier.roll(random, 1.0);
            if (tier == CatchTier.OUTSTANDING) {
                outstanding++;
            } else if (tier == CatchTier.GREAT) {
                great++;
            }
        }
        double outstandingShare = outstanding / (double) rounds;
        double greatShare = great / (double) rounds;
        assertTrue(outstandingShare > 0.02 && outstandingShare < 0.04,
                "tuned OUTSTANDING share should sit near 3%: " + outstandingShare);
        assertTrue(greatShare > 0.15 && greatShare < 0.21,
                "tuned GREAT share should sit near 18%: " + greatShare);
    }

    @Test
    void tuningLowersJunkChanceAndRaisesLegendaryChance() {
        CatchRoller roller = new CatchRoller(plugin.config());

        assertEquals(0.15, roller.junkChance(0.0, 0.0), 1e-9);
        assertEquals(0.1125, roller.junkChance(0.0, 1.0), 1e-9);
        assertEquals(0.1875, roller.junkChance(0.10, 1.0), 1e-9,
                "Weight 10's extra 10 points are still cut by 25%");
        assertEquals(roller.legendaryChance(0.0) * 2.0, roller.legendaryChance(1.0), 1e-12);
    }
}
