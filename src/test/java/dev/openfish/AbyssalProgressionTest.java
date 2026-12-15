package dev.openfish;

import dev.openfish.achievements.Achievement;
import dev.openfish.fishing.Bait;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import dev.openfish.rod.RodManager;
import dev.openfish.rod.RodRank;
import dev.openfish.stats.PlayerStats;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Abyssal Depths: the post-100 layer. A track that goes to 200 keeps the six
 * original ranks on levels 1-100 and adds four abyssal ranks, abyssal bait
 * (levels 6-8) opens fish tiers 11-15 once the rod reaches level 100, and the
 * new species feed the collection and achievements.
 */
class AbyssalProgressionTest extends PluginTestBase {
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
    void theTrackGoesToTwoHundredAndTheCurveContinues() {
        plugin.getConfig().set("rods.max-level", 200);

        assertEquals(200, plugin.rods().maxLevel());
        long at100 = plugin.rods().xpForLevel(100);
        long at200 = plugin.rods().xpForLevel(200);
        assertTrue(at200 > at100);
        assertEquals(200, plugin.rods().levelForXp(at200));
        assertEquals(199, plugin.rods().levelForXp(at200 - 1));
    }

    @Test
    void theConfigAcceptsTwoHundredLevelsAndRejectsTwoHundredOne() {
        assertEquals("200", plugin.config().setting("rods.max-level").validator().apply("200"));
        assertThrows(IllegalArgumentException.class,
                () -> plugin.config().setting("rods.max-level").validator().apply("201"));
        assertEquals("100", plugin.config().setting("rods.abyssal-unlock-level").defaultValue());
    }

    @Test
    void levelsPastOneHundredUseTheFourAbyssalRanks() {
        assertEquals(RodRank.LEGEND, RodRank.forLevel(100, 200));
        assertEquals(RodRank.ADMIRAL, RodRank.forLevel(101, 200));
        assertEquals(RodRank.CORSAIR, RodRank.forLevel(126, 200));
        assertEquals(RodRank.LEVIATHAN, RodRank.forLevel(151, 200));
        assertEquals(RodRank.TITAN, RodRank.forLevel(200, 200));
        assertEquals(101, RodRank.nextLevel(100, 200));
        assertEquals(-1, RodRank.nextLevel(200, 200), "Titan is the top rank");
        // The regular track keeps its six bands below level 101.
        assertEquals(RodRank.DECKHAND, RodRank.forLevel(1, 200));
        assertEquals(RodRank.LEGEND, RodRank.forLevel(26, 30));
    }

    @Test
    void levelOneHundredIsAnnouncedAsTheAbyssalUnlock() {
        plugin.getConfig().set("rods.max-level", 200);

        RodManager.Unlock unlock = plugin.rods().nextUnlock(99);
        assertNotNull(unlock);
        assertEquals(100, unlock.level());
        assertTrue(unlock.label().contains("abyssal"), unlock.label());
        assertTrue(plugin.rods().levelUpReward(99, 100).contains("abyssal bait unlocked"));
        assertTrue(plugin.rods().abyssalAvailable());
    }

    @Test
    void abyssalBaitIsLockedUntilLevelOneHundred() {
        plugin.getConfig().set("rods.max-level", 200);
        PlayerMock player = angler();
        plugin.rods().addCoins(player, 10_000);

        for (int upgrade = 0; upgrade < 4; upgrade++) {
            assertTrue(plugin.rods().upgradeBait(player));
        }
        assertEquals(5, plugin.rods().baitLevel(player));
        long balance = plugin.rods().getCoins(player);

        assertFalse(plugin.rods().upgradeBait(player), "abyssal bait needs rod level 100");
        assertEquals(5, plugin.rods().baitLevel(player));
        assertEquals(balance, plugin.rods().getCoins(player), "a refused upgrade is free");

        statsOf(player).setXp(plugin.rods().xpForLevel(100));
        assertTrue(plugin.rods().upgradeBait(player));
        assertEquals(6, plugin.rods().baitLevel(player));
        assertEquals(balance - 400, plugin.rods().getCoins(player));

        assertTrue(plugin.rods().upgradeBait(player));
        assertEquals(7, plugin.rods().baitLevel(player));
        assertTrue(plugin.rods().upgradeBait(player));
        assertEquals(8, plugin.rods().baitLevel(player));
        assertFalse(plugin.rods().upgradeBait(player), "bait 8 is the maximum");

        assertTrue(plugin.stats().saveNow());
        plugin.stats().load();
        assertEquals(8, plugin.rods().baitLevel(player), "abyssal bait has to survive a reload");
    }

    @Test
    void baitLevelsSixToEightOpenTiersElevenToFifteen() {
        assertEquals(10, Bait.maxFishTier(5));
        assertEquals(12, Bait.maxFishTier(6));
        assertEquals(14, Bait.maxFishTier(7));
        assertEquals(15, Bait.maxFishTier(8));
        assertEquals(400L, Bait.upgradeCost(5));
        assertEquals(650L, Bait.upgradeCost(6));
        assertEquals(900L, Bait.upgradeCost(7));
        assertEquals(0L, Bait.upgradeCost(Bait.MAX_LEVEL));
        assertTrue(Bait.isAbyssalLevel(6));
        assertFalse(Bait.isAbyssalLevel(5));
    }

    @Test
    void everyAbyssalTierIsPopulatedAndOnlyAbyssalBaitReachesIt() {
        int[] counted = new int[FishSpecies.MAX_TIER + 1];
        for (FishSpecies species : FishSpecies.values()) {
            int tier = species.tier();
            assertTrue(tier >= 1 && tier <= FishSpecies.MAX_TIER,
                    () -> species + " has an invalid tier " + tier);
            counted[tier]++;
        }
        for (int tier = 1; tier <= FishSpecies.MAX_TIER; tier++) {
            assertTrue(counted[tier] > 0, "tier " + tier + " needs at least one species");
        }
        assertEquals(10, FishSpecies.abyssalCount());

        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int roll = 0; roll < 20_000; roll++) {
            assertFalse(FishSpecies.random(random, 10).abyssal(),
                    "maxed regular bait must never reach the abyssal tiers");
        }
        boolean reached = false;
        for (int roll = 0; roll < 500_000 && !reached; roll++) {
            reached = FishSpecies.random(random, Bait.maxFishTier(Bait.MAX_LEVEL)).tier() == 15;
        }
        assertTrue(reached, "maxed abyssal bait has to make tier 15 hookable");
    }

    @Test
    void abyssalCatchesFeedTheCollectionAndAchievements() {
        plugin.getConfig().set("rods.max-level", 200);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(100));
        plugin.achievements().check(player);
        assertTrue(stats.hasAchievement(Achievement.ROD_LEVEL_100.id()));

        Catch first = catchOf(FishSpecies.VAMPIRE_SQUID);
        plugin.collection().record(player, first);
        plugin.achievements().checkCatch(player, first);
        assertTrue(stats.hasAchievement(Achievement.ABYSSAL_CATCH.id()));
        assertFalse(stats.hasAchievement(Achievement.ABYSSAL_MASTER.id()));

        for (FishSpecies species : FishSpecies.values()) {
            if (!species.abyssal()) {
                continue;
            }
            Catch caught = catchOf(species);
            plugin.collection().record(player, caught);
            plugin.achievements().checkCatch(player, caught);
        }
        assertTrue(stats.hasAchievement(Achievement.ABYSSAL_MASTER.id()));
        assertEquals(FishSpecies.values().length, plugin.collection().totalSpecies());
        assertTrue(plugin.collection().totalSpecies() > 92, "the log has to grow with the abyssal species");
    }

    @Test
    void anAbyssalFishIsWorthMoreXpThanTheBiggestRegularFish() {
        Catch whale = new Catch(FishSpecies.BLUE_WHALE, 100_000, 2_500,
                SizeTier.AVERAGE, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis());
        Catch megalodon = new Catch(FishSpecies.MEGALODON, 30_000, 1_800,
                SizeTier.AVERAGE, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis());

        assertTrue(plugin.rods().xpFor(megalodon) > plugin.rods().xpFor(whale),
                "a tier-15 catch has to beat the tier-10 Blue Whale at the same weight");
    }
}
