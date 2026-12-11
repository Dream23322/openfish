package dev.openfish.rod;

import dev.openfish.PluginTestBase;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import dev.openfish.stats.PlayerStats;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The changed progression rules: rarity XP, streaks, ranks and respec. */
class RodProgressionTest extends PluginTestBase {
    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return player;
    }

    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private Catch catchOf(FishSpecies species) {
        return new Catch(species,
                species.minKg() + 0.5 * (species.maxKg() - species.minKg()),
                species.minCm() + 0.5 * (species.maxCm() - species.minCm()),
                SizeTier.AVERAGE, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis());
    }

    @Test
    void aHigherTierCatchIsWorthMoreXpAtTheSameWeight() {
        Catch caught = new Catch(FishSpecies.BLUE_WHALE, 1_000, 1_000,
                SizeTier.AVERAGE, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis());
        plugin.getConfig().set("rods.tier-xp-bonus", 0.0);
        long without = plugin.rods().xpFor(caught);
        plugin.getConfig().set("rods.tier-xp-bonus", 0.2);
        long with = plugin.rods().xpFor(caught);

        assertEquals(2.8, with / (double) without, 0.02,
                "a tier-10 catch should be 2.8x a tier-1 catch at 0.2");
    }

    @Test
    void theStreakMultiplierAppliesAndStopsAtTheStepCap() {
        Catch caught = catchOf(FishSpecies.COD);
        long plain = plugin.rods().xpFor(caught, 0);
        long five = plugin.rods().xpFor(caught, 5);
        long capped = plugin.rods().xpFor(caught, 10);
        long wayPast = plugin.rods().xpFor(caught, 200);

        assertEquals(1.25, five / (double) plain, 0.01);
        assertEquals(capped, wayPast, "the bonus has to stop at streak-max-steps");
    }

    @Test
    void reachingANewRankPaysItsCoinReward() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(5));
        long before = stats.coins();

        plugin.rods().addFishingXp(player, plugin.rods().xpForLevel(6) - stats.xp());

        assertEquals(150, stats.coins() - before, "the default rank reward is 150 coins");
        assertTrue(stats.xp() >= plugin.rods().xpForLevel(6));
    }

    @Test
    void anAdminXpJumpRefreshesTheBarWithoutPayingRankCoins() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(5));
        long before = stats.coins();

        plugin.rods().setFishingXp(player, plugin.rods().xpForLevel(6));

        assertEquals(before, stats.coins(), "an absolute setter must not mint rank rewards");
        assertTrue(stats.xp() >= plugin.rods().xpForLevel(6));
    }

    @Test
    void aRankUpTitleIsOnlyAllowedWhenTheCatchDidNotShowOne() {
        assertTrue(RodManager.rankUpTitleAllowed(false));
        assertFalse(RodManager.rankUpTitleAllowed(true));
    }

    @Test
    void theNextUnlockIsTheNearestGoalNotTheFurthestOne() {
        RodManager.Unlock lore = plugin.rods().nextUnlock(4);
        assertNotNull(lore);
        assertEquals(5, lore.level());
        assertTrue(lore.label().contains("lore"), lore.label());

        RodManager.Unlock name = plugin.rods().nextUnlock(9);
        assertNotNull(name);
        assertEquals(10, name.level());
        assertTrue(name.label().contains("name"), name.label());

        RodManager.Unlock rank = plugin.rods().nextUnlock(5);
        assertNotNull(rank);
        assertEquals(6, rank.level());
        assertTrue(rank.label().contains("Angler"), rank.label());

        RodManager.Unlock point = plugin.rods().nextUnlock(29);
        assertNotNull(point);
        assertEquals(30, point.level());
        assertTrue(point.label().contains("enchant"), point.label());
        assertEquals(null, plugin.rods().nextUnlock(30));
    }

    @Test
    void aLevelUpNamesTheRewardItActuallyGranted() {
        String early = plugin.rods().levelUpReward(1, 2);
        assertTrue(early.contains("1 enchant point"), early);

        String name = plugin.rods().levelUpReward(9, 10);
        assertTrue(name.contains("1 enchant point"), name);
        assertTrue(name.contains("custom name unlocked"), name);
    }

    @Test
    void aFishKeepsTheStreakAndJunkStyleBreakResetsIt() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);

        plugin.stats().record(player, catchOf(FishSpecies.COD));
        plugin.stats().record(player, catchOf(FishSpecies.SALMON));
        assertEquals(2, stats.currentStreak());
        assertEquals(2, stats.bestStreak());

        stats.breakStreak();

        assertEquals(0, stats.currentStreak());
        assertEquals(2, stats.bestStreak(), "the best streak survives the break");
    }

    @Test
    void respecClearsEveryEnchantAndChargesTheConfiguredCoins() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(20));
        stats.setLureLevel(3);
        stats.setLuckLevel(2);
        stats.setWeightLevel(1);
        stats.addCoins(1_000);

        assertTrue(plugin.rods().respecEnchants(player));

        assertEquals(0, stats.lureLevel());
        assertEquals(0, stats.luckLevel());
        assertEquals(0, stats.weightLevel());
        assertEquals(750, stats.coins(), "the default respec costs 250 coins");
    }

    @Test
    void respecNeedsTheEnchantPermissionThatTheGuiAndCommandAdvertise() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(20));
        stats.setLureLevel(2);
        stats.addCoins(1_000);
        player.addAttachment(plugin, "openfish.rod.enchant", false);

        assertFalse(plugin.rods().respecEnchants(player));

        assertEquals(2, stats.lureLevel());
        assertEquals(1_000, stats.coins());
    }

    @Test
    void respecRefusesAnEmptyBuildAndAnEmptyPurse() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(20));
        stats.addCoins(1_000);
        assertFalse(plugin.rods().respecEnchants(player), "nothing is spent yet");

        stats.setLureLevel(1);
        stats.spendCoins(stats.coins());
        long balance = stats.coins();
        assertFalse(plugin.rods().respecEnchants(player), "the respec must be paid for");
        assertEquals(1, stats.lureLevel(), "a refused respec keeps the build");
        assertEquals(balance, stats.coins());
    }
}
