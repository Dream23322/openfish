package dev.openfish.quest;

import dev.openfish.PluginTestBase;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Arrays;
import java.util.List;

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
    void questTargetsAndRewardsScaleWithLevel() {
        plugin.getConfig().set("quests.daily-count", 1);
        plugin.getConfig().set("quests.weekly-count", 1);
        QuestManager quests = managerAt(20_000L);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(10));
        assertEquals(10, quests.level(stats));

        Quest quest = quests.dailyQuests().get(0);
        int expectedTarget = (int) Math.round(quest.target() * 1.225);
        assertTrue(expectedTarget > quest.target(), "level 10 needs more catches than level 1");
        assertEquals(expectedTarget, quests.target(quest, stats));
        assertEquals(580L, quests.rewardCoins(quest, stats));
        assertEquals(580L, quests.rewardXp(quest, stats));
        assertTrue(quests.description(quest, stats).contains(Integer.toString(expectedTarget)));

        Quest weekly = quests.weeklyQuests().get(0);
        assertEquals(Math.round(weekly.target() * 1.225), quests.target(weekly, stats));
        assertEquals(3_625L, quests.rewardCoins(weekly, stats));
        assertEquals(3_625L, quests.rewardXp(weekly, stats));

        long coins = stats.coins();
        for (int index = 0; index < expectedTarget; index++) {
            quests.trackCatch(player, catchOf(FishSpecies.COD, 1), 1);
        }
        assertTrue(quests.progress(stats, quest).completed());
        assertEquals(expectedTarget, quests.progress(stats, quest).progress());
        assertEquals(coins + 580L, stats.coins(), "the payout has to use the scaled reward");
        assertEquals(1, stats.questsCompleted());
    }

    @Test
    void progressFollowsTheTargetWhenThePlayerLevelsUp() {
        plugin.getConfig().set("quests.daily-count", 1);
        plugin.getConfig().set("quests.weekly-count", 0);
        QuestManager quests = managerAt(20_000L);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        Quest quest = quests.active().get(0);

        for (int index = 0; index < 5; index++) {
            quests.trackCatch(player, catchOf(FishSpecies.COD, 1), 1);
        }
        assertEquals(5, quests.progress(stats, quest).progress());

        stats.setXp(plugin.rods().xpForLevel(10));
        int target = quests.target(quest, stats);
        assertTrue(target > quest.target());
        assertFalse(quests.progress(stats, quest).completed(), "the old progress must not finish a larger target");

        for (int index = 5; index < target; index++) {
            quests.trackCatch(player, catchOf(FishSpecies.COD, 1), 1);
        }
        assertTrue(quests.progress(stats, quest).completed());
        assertEquals(target, quests.progress(stats, quest).progress());
    }

    @Test
    void aCompletedQuestStaysCompleteAfterLevelUp() {
        plugin.getConfig().set("quests.daily-count", 1);
        plugin.getConfig().set("quests.weekly-count", 0);
        QuestManager quests = managerAt(20_000L);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        Quest quest = quests.active().get(0);

        for (int index = 0; index < quest.target(); index++) {
            quests.trackCatch(player, catchOf(FishSpecies.COD, 1), 1);
        }
        long coins = stats.coins();
        stats.setXp(plugin.rods().xpForLevel(10));
        int target = quests.target(quest, stats);
        assertTrue(target > quest.target());
        assertTrue(quests.progress(stats, quest).completed());
        assertEquals(target, quests.progressCount(stats, quest), "a complete quest shows a full bar");
        assertEquals(0, quests.trackCatch(player, catchOf(FishSpecies.COD, 1), 1));
        assertEquals(coins, stats.coins(), "leveling up must not reopen or repay a completed quest");
    }

    @Test
    void aQuestCompletionMessageKeepsTheTargetBeforeQuestXpLevelsUp() {
        plugin.getConfig().set("quests.target-scale-per-level", 0.1);
        plugin.getConfig().set("quests.daily-count", 1);
        plugin.getConfig().set("quests.weekly-count", 0);
        QuestManager quests = managerAt(20_000L);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(10) - 1);
        assertEquals(9, quests.level(stats));
        Quest quest = quests.active().get(0);
        int oldTarget = quests.target(quest, stats);
        String oldDescription = quests.description(quest, stats);

        for (int index = 0; index < oldTarget - 1; index++) {
            quests.trackCatch(player, catchOf(FishSpecies.COD, 1), 1);
        }
        while (player.nextComponentMessage() != null) {
            // Drop any earlier output before the completion line is checked.
        }
        quests.trackCatch(player, catchOf(FishSpecies.COD, 1), 1);

        assertEquals(10, quests.level(stats), "the quest XP has to level the player up");
        int newTarget = quests.target(quest, stats);
        assertNotEquals(oldTarget, newTarget, "the test needs a target that changes on level up");
        String newDescription = quests.description(quest, stats);
        boolean found = false;
        var message = player.nextComponentMessage();
        while (message != null) {
            String plain = PlainTextComponentSerializer.plainText().serialize(message);
            if (plain.contains("QUEST COMPLETE")) {
                found = true;
                assertTrue(plain.contains(oldDescription),
                        "completion must name the target from before the payout, saw " + plain);
                assertFalse(plain.contains(newDescription),
                        "completion must not use the new level's target, saw " + plain);
            }
            message = player.nextComponentMessage();
        }
        assertTrue(found, "the completion line has to be sent");
    }

    @Test
    void everyQuestOnOneCatchUsesTheScalingFromBeforeTheCatch() {
        plugin.getConfig().set("quests.target-scale-per-level", 0.1);
        plugin.getConfig().set("quests.daily-count", 3);
        plugin.getConfig().set("quests.weekly-count", 1);
        plugin.getConfig().set("rods.rank-reward-coins", 0);
        QuestManager quests = null;
        FishSpecies targetSpecies = FishSpecies.BLUE_WHALE;
        CatchTier targetTier = CatchTier.GOOD;
        for (long day = 20_000L; day < 20_100L && quests == null; day++) {
            QuestManager candidate = managerAt(day);
            FishSpecies species = FishSpecies.BLUE_WHALE;
            int minRating = 1;
            int minTier = 1;
            for (Quest quest : candidate.active()) {
                if (quest.type() == QuestType.CATCH_SPECIES) {
                    species = FishSpecies.byKey(quest.species());
                }
                if (quest.type() == QuestType.CATCH_RATING) {
                    minRating = Math.max(minRating, quest.minRating());
                }
                if (quest.type() == QuestType.CATCH_TIER) {
                    minTier = Math.max(minTier, quest.tier());
                }
            }
            if (species == null || species.tier() < minTier) {
                continue;
            }
            quests = candidate;
            targetSpecies = species;
            targetTier = minRating >= 3 ? CatchTier.OUTSTANDING
                    : minRating == 2 ? CatchTier.GREAT : CatchTier.GOOD;
        }
        assertNotNull(quests, "a board completable by one catch must exist");
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(10) - 1);
        double rewardScale = quests.rewardMultiplier(stats);
        List<Quest> board = quests.active();
        int[] oldTargets = new int[board.size()];
        long expectedCoins = 0;
        long expectedXp = 0;
        for (int index = 0; index < board.size(); index++) {
            Quest quest = board.get(index);
            oldTargets[index] = quests.target(quest, stats);
            stats.setQuestState(quest.id(), oldTargets[index] - 1, false);
            long baseCoins = quest.weekly()
                    ? plugin.config().questWeeklyRewardCoins()
                    : plugin.config().questDailyRewardCoins();
            long baseXp = quest.weekly()
                    ? plugin.config().questWeeklyRewardXp()
                    : plugin.config().questDailyRewardXp();
            expectedCoins += Math.round(baseCoins * rewardScale);
            expectedXp += Math.round(baseXp * rewardScale);
        }
        long coins = stats.coins();
        long xp = stats.xp();

        Catch completingCatch = new Catch(targetSpecies, 1_000, targetSpecies.maxCm(),
                SizeTier.AVERAGE, targetTier, "test", "Test Spot", 50,
                System.currentTimeMillis());
        int completed = quests.trackCatch(player, completingCatch, 10_000);

        assertEquals(board.size(), completed);
        assertTrue(quests.level(stats) > 10, "the payouts have to level the player up mid-catch");
        assertEquals(coins + expectedCoins, stats.coins(),
                "every payout uses the level from the start of the catch");
        assertEquals(xp + expectedXp, stats.xp());
        for (int index = 0; index < board.size(); index++) {
            PlayerStats.QuestState state = quests.progress(stats, board.get(index));
            assertTrue(state.completed());
            assertEquals(oldTargets[index], state.progress());
        }
    }

    @Test
    void levelScalingCanBeTurnedOff() {
        plugin.getConfig().set("quests.target-scale-per-level", 0.0);
        plugin.getConfig().set("quests.reward-scale-per-level", 0.0);
        plugin.getConfig().set("quests.daily-count", 1);
        plugin.getConfig().set("quests.weekly-count", 0);
        QuestManager quests = managerAt(20_000L);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(10));
        Quest quest = quests.active().get(0);

        assertEquals(quest.target(), quests.target(quest, stats));
        assertEquals(plugin.config().questDailyRewardCoins(), quests.rewardCoins(quest, stats));
        assertEquals(plugin.config().questDailyRewardXp(), quests.rewardXp(quest, stats));
    }

    @Test
    void tierAndWeightRequirementsDoNotScale() {
        QuestManager quests = managerWith(QuestType.CATCH_TIER);
        Quest tierQuest = firstOfType(quests, QuestType.CATCH_TIER);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(10));

        assertTrue(quests.target(tierQuest, stats) > tierQuest.target());
        assertTrue(quests.description(tierQuest, stats).contains("tier " + tierQuest.tier()));

        QuestManager weightManager = managerWith(QuestType.CATCH_WEIGHT);
        Quest weightQuest = firstOfType(weightManager, QuestType.CATCH_WEIGHT);
        assertTrue(weightManager.target(weightQuest, stats) > weightQuest.target());
        assertTrue(weightManager.description(weightQuest, stats).contains("over "
                + (long) weightQuest.minKg() + " kg"), "the weight threshold stays fixed");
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
