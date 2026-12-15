package dev.openfish;

import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.JunkType;
import dev.openfish.fishing.SizeTier;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Simulation of the Abyssal Depths layer, driven by the real XP formula and
 * the shipped defaults. It answers the design questions before a player can
 * feel them: does each abyssal bait upgrade raise the XP a catch pays, does
 * the level 100-200 climb stay inside its planned window, and does junk income
 * pay for the new bait in a sane amount of fishing?
 */
class AbyssalPacingTest extends PluginTestBase {
    /** A fast fisher lands one catch about every 15 seconds. */
    private static final double FAST_SECONDS_PER_CATCH = 15.0;
    /** A normal session is about two hours of fishing. */
    private static final double SESSION_HOURS = 2.0;

    /** Expected XP for one fishing action with bait that reaches maxTier. */
    private double averageActionXp(int maxTier) {
        int totalWeight = 0;
        for (FishSpecies species : FishSpecies.values()) {
            if (species.tier() <= maxTier) {
                totalWeight += species.weight();
            }
        }
        double raw = 0;
        for (FishSpecies species : FishSpecies.values()) {
            if (species.tier() > maxTier) {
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
        double perFish = raw * catchTier * plugin.config().rodCatchXpMultiplier();
        return perFish * (1.0 - plugin.config().junkChance());
    }

    /** Fast-pace hours to climb from one level to another at the given XP rate. */
    private double hours(double xpPerAction, int fromLevel, int toLevel) {
        long needed = plugin.rods().xpForLevel(toLevel) - plugin.rods().xpForLevel(fromLevel);
        double actions = needed / xpPerAction;
        return actions * FAST_SECONDS_PER_CATCH / 3600.0;
    }

    /** Average coins one fishing action pays as junk, with no enchants. */
    private double averageJunkCoinsPerAction() {
        int totalWeight = 0;
        double weightedValue = 0;
        for (JunkType type : JunkType.values()) {
            totalWeight += type.weight();
            weightedValue += ((type.minValue() + type.maxValue()) / 2.0) * type.weight();
        }
        double averageJunk = weightedValue / totalWeight;
        return plugin.config().junkChance() * averageJunk;
    }

    @Test
    void eachAbyssalBaitUpgradeRaisesTheXpOneActionPays() {
        double regular = averageActionXp(10);
        double bait6 = averageActionXp(12);
        double bait7 = averageActionXp(14);
        double bait8 = averageActionXp(15);

        System.out.printf(Locale.ROOT,
                "[abyssal pacing] XP per action: bait 5=%.2f, 6=%.2f, 7=%.2f, 8=%.2f%n",
                regular, bait6, bait7, bait8);

        assertTrue(bait6 > regular * 1.3, "bait 6 has to raise catch XP by at least 30%");
        assertTrue(bait7 > bait6, "bait 7 has to beat bait 6");
        assertTrue(bait8 > bait7, "bait 8 has to beat bait 7");
        assertTrue(bait8 >= regular * 2.0,
                "maxed abyssal bait has to at least double the catch XP, was "
                        + (bait8 / regular));
    }

    @Test
    void theHundredToTwoHundredClimbFitsItsPlannedWindow() {
        plugin.getConfig().set("rods.max-level", 200);

        double regularXp = averageActionXp(10);
        double abyssalXp = averageActionXp(FishSpecies.MAX_TIER);
        double regularHours = hours(regularXp, 100, 200);
        double abyssalHours = hours(abyssalXp, 100, 200);
        double firstHundredHours = hours(regularXp, 1, 100);
        double hoursPerBand = abyssalHours / 4.0;

        System.out.printf(Locale.ROOT,
                "[abyssal pacing] level 1->100 %.1f h; level 100->200: without abyssal "
                        + "bait %.1f h, with maxed abyssal bait %.1f h (%.1f h per 25-level "
                        + "band, %.1f sessions)%n",
                firstHundredHours, regularHours, abyssalHours, hoursPerBand,
                abyssalHours / SESSION_HOURS);

        assertTrue(abyssalHours >= 60.0,
                "the abyssal climb has to stay a long goal, was " + abyssalHours + " h");
        assertTrue(abyssalHours <= 110.0,
                "maxed abyssal bait has to finish 100->200 inside 110 fast-pace hours, was "
                        + abyssalHours + " h");
        assertTrue(regularHours / abyssalHours >= 2.0,
                "abyssal bait has to cut the post-100 climb by at least half, was "
                        + (regularHours / abyssalHours));
        assertTrue(abyssalHours <= firstHundredHours * 1.5,
                "the abyssal layer must not take much longer than the first 100 levels, was "
                        + (abyssalHours / firstHundredHours) + "x");
        assertTrue(abyssalHours >= firstHundredHours * 0.8,
                "the abyssal layer must not be shorter than the first 100 levels, was "
                        + (abyssalHours / firstHundredHours) + "x");

        plugin.getConfig().set("rods.max-level", 30);
    }

    @Test
    void theAbyssalBaitPriceIsPaidBackByAboutAnHourOfFishing() {
        double coinsPerAction = averageJunkCoinsPerAction();
        double hours6 = 400.0 / coinsPerAction * FAST_SECONDS_PER_CATCH / 3600.0;
        double hours7 = 650.0 / coinsPerAction * FAST_SECONDS_PER_CATCH / 3600.0;
        double hours8 = 900.0 / coinsPerAction * FAST_SECONDS_PER_CATCH / 3600.0;

        System.out.printf(Locale.ROOT,
                "[abyssal pacing] junk pays %.2f coins per action; bait 6/7/8 cost "
                        + "%.1f/%.1f/%.1f fast-pace hours%n",
                coinsPerAction, hours6, hours7, hours8);

        assertEquals(400L, plugin.rods().baitUpgradeCost(5), "bait 6 costs 400 coins");
        assertEquals(650L, plugin.rods().baitUpgradeCost(6), "bait 7 costs 650 coins");
        assertEquals(900L, plugin.rods().baitUpgradeCost(7), "bait 8 costs 900 coins");
        assertTrue(hours6 >= 0.15 && hours6 <= 0.6,
                "the first abyssal bait should take 10-35 fast minutes, was " + hours6 + " h");
        assertTrue(hours7 > hours6, "each abyssal bait upgrade costs more");
        assertTrue(hours8 > hours7, "each abyssal bait upgrade costs more");
        assertTrue(hours8 <= 1.25,
                "the last abyssal bait should be reachable in about an hour, was " + hours8 + " h");
    }
}
