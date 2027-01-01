package dev.openfish.quest;

import dev.openfish.PluginTestBase;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import dev.openfish.stats.PlayerStats;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** Quest tracking, payout, rotation and the slower catch XP curve. */
class QuestManagerTest extends PluginTestBase {
    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return player;
    }

    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private Catch catchOf(FishSpecies species, double kg) {
        return new Catch(species, kg, species.minCm(), SizeTier.AVERAGE, CatchTier.GOOD,
                "test", "Test Spot", 50, System.currentTimeMillis());
    }

    private QuestManager managerAt(long day) {
        return new QuestManager(plugin, () -> day);
    }

    private QuestManager managerWith(QuestType type) {
        for (long day = 20_000L; day < 20_400L; day++) {
            QuestManager manager = managerAt(day);
            for (Quest quest : manager.active()) {
                if (quest.type() == type) {
                    return manager;
                }
            }
        }
        fail("no " + type + " quest was generated in 400 rotations");
        return null;
    }

    private static Quest firstOfType(QuestManager manager, QuestType type) {
        return manager.active().stream().filter(quest -> quest.type() == type)
                .findFirst().orElseThrow();
    }

    @Test
    void aCatchAdvancesAQuestAndPaysExactlyOnce() {
        plugin.getConfig().set("quests.daily-count", 1);
        plugin.getConfig().set("quests.weekly-count", 0);
        QuestManager quests = managerAt(20_000L);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);

        Quest quest = quests.active().get(0);
        assertEquals(QuestType.CATCH_FISH, quest.type());
        long coins = stats.coins();
        long xp = stats.xp();

        for (int index = 0; index < quest.target(); index++) {
            quests.trackCatch(player, catchOf(FishSpecies.COD, 1), 1);
        }

        PlayerStats.QuestState state = quests.progress(stats, quest);
        assertTrue(state.completed());
        assertEquals(quest.target(), state.progress());
        assertEquals(coins + plugin.config().questDailyRewardCoins(), stats.coins());
        assertEquals(xp + plugin.config().questDailyRewardXp(), stats.xp(),
                "the quest XP has to use the normal XP path");
        assertEquals(1, stats.questsCompleted());

        quests.trackCatch(player, catchOf(FishSpecies.COD, 1), 1);
        assertEquals(coins + plugin.config().questDailyRewardCoins(), stats.coins(),
                "a completed quest must not pay again");
        assertEquals(1, stats.questsCompleted());
    }

    @Test
    void aTierQuestCountsOnlyFishAtItsTier() {
        plugin.getConfig().set("quests.weekly-count", 0);
        QuestManager quests = managerWith(QuestType.CATCH_TIER);
        Quest quest = firstOfType(quests, QuestType.CATCH_TIER);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);

        FishSpecies low = Arrays.stream(FishSpecies.values())
                .filter(species -> species.tier() < quest.tier())
                .findFirst().orElseThrow();
        FishSpecies high = Arrays.stream(FishSpecies.values())
                .filter(species -> species.tier() >= quest.tier())
                .findFirst().orElseThrow();

        quests.trackCatch(player, catchOf(low, 1), 1);
        assertEquals(0, quests.progress(stats, quest).progress());

        quests.trackCatch(player, catchOf(high, 1), 1);
        assertEquals(1, quests.progress(stats, quest).progress());
    }

    @Test
    void aWeightQuestNeedsTheWeight() {
        QuestManager quests = managerWith(QuestType.CATCH_WEIGHT);
        Quest quest = firstOfType(quests, QuestType.CATCH_WEIGHT);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);

        quests.trackCatch(player, catchOf(FishSpecies.COD, 0.5), 1);
        assertEquals(0, quests.progress(stats, quest).progress());

        quests.trackCatch(player, catchOf(FishSpecies.BLUE_WHALE, quest.minKg() + 1), 1);
        assertEquals(1, quests.progress(stats, quest).progress());
    }

    @Test
    void aStreakQuestRecordsTheBestStreak() {
        QuestManager quests = managerWith(QuestType.CATCH_STREAK);
        Quest quest = firstOfType(quests, QuestType.CATCH_STREAK);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);

        quests.trackCatch(player, catchOf(FishSpecies.COD, 1), quest.target() - 1);
        assertFalse(quests.progress(stats, quest).completed());

        quests.trackCatch(player, catchOf(FishSpecies.COD, 1), quest.target());
        assertTrue(quests.progress(stats, quest).completed());
    }

    @Test
    void aNewDayRotatesTheBoardAndDropsOldRows() {
        plugin.getConfig().set("quests.daily-count", 1);
        plugin.getConfig().set("quests.weekly-count", 0);
        long[] day = {20_000L};
        QuestManager quests = new QuestManager(plugin, () -> day[0]);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);

        Quest old = quests.active().get(0);
        quests.trackCatch(player, catchOf(FishSpecies.COD, 1), 1);
        assertEquals(1, quests.progress(stats, old).progress());

        day[0] = 20_001L;
        assertTrue(quests.tick(), "the day changed, so the board has to rotate");
        Quest fresh = quests.active().get(0);
        assertNotEquals(old.id(), fresh.id());
        assertEquals(0, quests.progress(stats, fresh).progress());
        assertNull(stats.questState(old.id()), "the old rotation row has to be dropped");
        assertFalse(quests.tick(), "a second check on the same day changes nothing");
    }

    @Test
    void theWeeklyBoardChangesOnceAWeek() {
        long[] day = {20_000L};
        QuestManager quests = new QuestManager(plugin, () -> day[0]);
        Quest weekly = quests.weeklyQuests().get(0);

        day[0] += 1;
        quests.tick();
        assertEquals(weekly.id(), quests.weeklyQuests().get(0).id());

        day[0] += 7;
        quests.tick();
        assertNotEquals(weekly.id(), quests.weeklyQuests().get(0).id());
    }

    @Test
    void questsCanBeTurnedOff() {
        plugin.getConfig().set("quests.enabled", false);
        QuestManager quests = managerAt(20_000L);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);

        assertTrue(quests.active().isEmpty());
        assertEquals(0, quests.trackCatch(player, catchOf(FishSpecies.COD, 1), 1));
        assertTrue(stats.questStates().isEmpty());
    }

    @Test
    void theCatchXpMultiplierSlowsTheLevelTrack() {
        Catch caught = catchOf(FishSpecies.BLUE_WHALE, 1_000);
        plugin.getConfig().set("rods.catch-xp-multiplier", 1.0);
        long full = plugin.rods().catchXp(caught, 0);
        plugin.getConfig().set("rods.catch-xp-multiplier", 0.35);
        long slowed = plugin.rods().catchXp(caught, 0);

        assertTrue(full > 0);
        assertEquals(0.35, slowed / (double) full, 0.01);
        // Prestige still multiplies the slowed amount, not the old one.
        assertEquals(1.25, plugin.rods().withPrestigeBonus(slowed, 1) / (double) slowed, 0.02);
    }

    @Test
    void everyRotationHasTheConfiguredNumberOfQuests() {
        plugin.getConfig().set("quests.daily-count", 4);
        plugin.getConfig().set("quests.weekly-count", 2);
        QuestManager quests = managerAt(23_456L);

        assertEquals(4, quests.dailyQuests().size());
        assertEquals(2, quests.weeklyQuests().size());
        assertEquals(6, quests.active().size());
        assertEquals(4, quests.active().stream().filter(quest -> !quest.weekly()).count());
        assertNotNull(quests.nextUnfinished(statsOf(angler())));
    }
}
