package dev.openfish;

import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The first release reached the level cap in one day because a catch paid a
 * lot of XP and the curve was short. This test derives the pace from the real
 * formula and the shipped defaults instead of trusting the multiplier alone:
 * species spawn weights, the size curve, the quality and catch-tier bonuses,
 * the junk share and the catch XP multiplier all take part.
 */
class PacingTest extends PluginTestBase {
    /** A fast fisher lands one catch about every 15 seconds. */
    private static final double FAST_SECONDS_PER_CATCH = 15.0;
    /** A normal session is about two hours of fishing. */
    private static final double SESSION_HOURS = 2.0;

    /**
     * Expected XP for one fish, weighted by the species spawn table. Only the
     * regular tiers 1-10 count: the abyssal tiers 11-15 need abyssal bait,
     * which unlocks at level 100 and cannot be bought on the default track.
     */
    private double averageCatchXp() {
        int totalWeight = 0;
        for (FishSpecies species : FishSpecies.values()) {
            if (species.regular()) {
                totalWeight += species.weight();
            }
        }
        double raw = 0;
        for (FishSpecies species : FishSpecies.values()) {
            if (!species.regular()) {
                continue;
            }
            // E[u^3] is 0.25 at the size curve of 3; a quality 50 spot
            // multiplies the percentile by 1.15.
            double percentile = 0.25 * 1.15;
            double kg = species.minKg() + percentile * (species.maxKg() - species.minKg());
            Catch caught = new Catch(species, kg, species.minCm(), SizeTier.AVERAGE,
                    CatchTier.GOOD, "", "", 50, 0);
            raw += plugin.rods().xpFor(caught, 0) * (species.weight() / (double) totalWeight);
        }
        // CatchTier.roll: 89% GOOD (x1), 10% GREAT (x1.5), 1% OUTSTANDING (x2.5).
        double catchTier = 0.89 * 1.0 + 0.10 * 1.5 + 0.01 * 2.5;
        return raw * catchTier * plugin.config().rodCatchXpMultiplier();
    }

    @Test
    void theDefaultCurvePutsTheCapSeveralSessionsAway() {
        double xpPerFish = averageCatchXp();
        double fishPerAction = 1.0 - plugin.config().junkChance();
        double xpPerAction = xpPerFish * fishPerAction;

        long cap30 = plugin.rods().xpForLevel(plugin.rods().maxLevel());
        double actions30 = cap30 / xpPerAction;
        double hours30 = actions30 * FAST_SECONDS_PER_CATCH / 3600.0;

        int savedMax = plugin.config().rodMaxLevel();
        plugin.getConfig().set("rods.max-level", 50);
        long cap50 = plugin.rods().xpForLevel(50);
        plugin.getConfig().set("rods.max-level", savedMax);
        double actions50 = cap50 / xpPerAction;
        double hours50 = actions50 * FAST_SECONDS_PER_CATCH / 3600.0;

        System.out.printf(Locale.ROOT,
                "[pacing] avg fish XP=%.2f, per fishing action=%.2f, "
                        + "level 30: %.0f actions / %.1f h, "
                        + "level 50: %.0f actions / %.1f h (fast 15s pace)%n",
                xpPerFish, xpPerAction, actions30, hours30, actions50, hours50);

        assertTrue(hours30 >= SESSION_HOURS * 2,
                "the default 30-level cap has to take more than two sessions, was " + hours30);
        assertTrue(hours50 >= SESSION_HOURS * 4,
                "a 50-level track has to take more than four sessions, was " + hours50);
    }

    @Test
    void everyPrestigeMakesTheNextRunFasterAndPaysMoreCatchXp() {
        long base = plugin.rods().xpForLevel(30);
        long first = plugin.rods().xpForLevel(30, 1);
        long second = plugin.rods().xpForLevel(30, 2);

        assertEquals(1.10, first / (double) base, 0.01);
        assertEquals(1.20, second / (double) base, 0.01);
        assertEquals(1.25, plugin.rods().withPrestigeBonus(100, 1) / 100.0, 0.001);
        assertEquals(1.50, plugin.rods().withPrestigeBonus(100, 2) / 100.0, 0.001);

        double previousEffort = base;
        for (int prestige = 1; prestige <= plugin.rods().maxPrestige(); prestige++) {
            double effort = plugin.rods().xpForLevel(30, prestige)
                    / plugin.rods().prestigeXpMultiplier(prestige);
            assertTrue(effort < previousEffort,
                    "prestige " + prestige + " has to take fewer catches than prestige "
                            + (prestige - 1) + ", was " + effort + " vs " + previousEffort);
            previousEffort = effort;
        }
        System.out.println("[pacing] level 30 XP: base=" + base + ", prestige 1=" + first
                + ", prestige 2=" + second);
    }
}
