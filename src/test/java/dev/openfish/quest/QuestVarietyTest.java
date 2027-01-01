package dev.openfish.quest;

import dev.openfish.PluginTestBase;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import dev.openfish.stats.PlayerStats;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Species/rating contracts and the per-player daily reroll. */
class QuestVarietyTest extends PluginTestBase {
    private PlayerMock angler(String name) {
        PlayerMock player = server.addPlayer(name);
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return player;
    }

    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private Catch catchOf(FishSpecies species, CatchTier tier) {
        return new Catch(species, 1, species.minCm(), SizeTier.AVERAGE, tier,
                "test", "Test Spot", 50, System.currentTimeMillis());
    }

    private QuestManager managerWith(QuestType type) {
        for (long day = 20_000L; day < 20_400L; day++) {
            final long epochDay = day;
            QuestManager manager = new QuestManager(plugin, () -> epochDay);
            for (Quest quest : manager.active()) {
                if (quest.type() == type) {
                    return manager;
                }
            }
        }
        throw new AssertionError("no " + type + " quest generated");
    }

    private static Quest firstOfType(QuestManager manager, QuestType type) {
        return manager.active().stream().filter(quest -> quest.type() == type)
                .findFirst().orElseThrow();
    }

    @Test
    void speciesQuestsCountOnlyTheirSpecies() {
        QuestManager quests = managerWith(QuestType.CATCH_SPECIES);
        Quest quest = firstOfType(quests, QuestType.CATCH_SPECIES);
        PlayerMock player = angler("SpeciesAngler");
        PlayerStats stats = statsOf(player);
        FishSpecies wanted = FishSpecies.byKey(quest.species());
        assertNotNull(wanted);
        FishSpecies other = wanted == FishSpecies.COD ? FishSpecies.SALMON : FishSpecies.COD;

        quests.trackCatch(player, catchOf(other, CatchTier.GOOD), 1);
        assertEquals(0, quests.progress(stats, quest).progress());
        quests.trackCatch(player, catchOf(wanted, CatchTier.GOOD), 1);
        assertEquals(1, quests.progress(stats, quest).progress());
        assertTrue(quests.description(quest).contains(wanted.displayName()),
                quests.description(quest));
    }

    @Test
    void ratingQuestsCountOnlyGreatOrBetterCatches() {
        QuestManager quests = managerWith(QuestType.CATCH_RATING);
        Quest quest = firstOfType(quests, QuestType.CATCH_RATING);
        PlayerMock player = angler("RatingAngler");
        PlayerStats stats = statsOf(player);

        quests.trackCatch(player, catchOf(FishSpecies.COD, CatchTier.GOOD), 1);
        assertEquals(0, quests.progress(stats, quest).progress());
        quests.trackCatch(player, catchOf(FishSpecies.COD, CatchTier.GREAT), 1);
        assertEquals(1, quests.progress(stats, quest).progress());
        quests.trackCatch(player, catchOf(FishSpecies.COD, CatchTier.OUTSTANDING), 1);
        assertEquals(2, quests.progress(stats, quest).progress());
        assertTrue(quests.description(quest).contains("GREAT"), quests.description(quest));
    }

    @Test
    void rerollSwapsOneUnfinishedDailyOnlyForThePlayerAndPersists() {
        plugin.getConfig().set("quests.daily-count", 1);
        plugin.getConfig().set("quests.weekly-count", 0);
        QuestManager quests = new QuestManager(plugin, () -> 20_000L);
        PlayerMock player = angler("Reroller");
        PlayerStats stats = statsOf(player);
        PlayerMock other = angler("Other");
        PlayerStats otherStats = statsOf(other);
        Quest original = quests.active(stats).get(0);
        assertEquals(QuestType.CATCH_FISH, original.type());
        quests.trackCatch(player, catchOf(FishSpecies.COD, CatchTier.GOOD), 1);
        assertEquals(1, quests.progress(stats, original).progress());

        QuestManager.RerollResult result = quests.rerollDaily(stats);

        assertEquals(QuestManager.RerollOutcome.REROLLED, result.outcome());
        assertNotNull(result.quest());
        assertNotEquals(original.id(), result.quest().id());
        assertTrue(result.quest().id().contains("-r1"), result.quest().id());
        assertEquals(0, result.remaining());
        assertEquals(result.quest().id(), quests.active(stats).get(0).id());
        assertEquals(0, quests.progress(stats, result.quest()).progress());
        assertNull(stats.questState(original.id()), "the replaced quest row is pruned");
        assertEquals(original.id(), quests.active(otherStats).get(0).id(),
                "another player still sees the shared board");

        QuestManager.RerollResult again = quests.rerollDaily(stats);
        assertEquals(QuestManager.RerollOutcome.LIMIT, again.outcome());

        QuestManager reloaded = new QuestManager(plugin, () -> 20_000L);
        assertEquals(result.quest().id(), reloaded.active(stats).get(0).id(),
                "the rerolled board survives a restart");
    }

    @Test
    void rerollSkipsACompletedDailyAndStopsWhenEverythingIsDone() {
        plugin.getConfig().set("quests.daily-count", 2);
        plugin.getConfig().set("quests.weekly-count", 0);
        plugin.getConfig().set("quests.daily-rerolls", 2);
        QuestManager quests = new QuestManager(plugin, () -> 20_000L);
        PlayerMock player = angler("TwoRerolls");
        PlayerStats stats = statsOf(player);
        Quest first = quests.active(stats).get(0);
        stats.setQuestState(first.id(), quests.target(first, stats), true);
        plugin.stats().markDirty();

        QuestManager.RerollResult result = quests.rerollDaily(stats);

        assertEquals(QuestManager.RerollOutcome.REROLLED, result.outcome());
        assertTrue(result.quest().id().contains("-1-r1"), result.quest().id());
        assertEquals(1, result.remaining());

        QuestManager.RerollResult second = quests.rerollDaily(stats);
        assertEquals(QuestManager.RerollOutcome.REROLLED, second.outcome());
        assertTrue(second.quest().id().contains("-1-r2"), second.quest().id());
        assertEquals(0, second.remaining());

        for (Quest quest : quests.active(stats)) {
            stats.setQuestState(quest.id(), quests.target(quest, stats), true);
        }
        QuestManager.RerollResult none = quests.rerollDaily(stats);
        assertEquals(QuestManager.RerollOutcome.LIMIT, none.outcome(),
                "used rerolls run out before the unfinished check");

        plugin.getConfig().set("quests.daily-rerolls", 3);
        assertEquals(QuestManager.RerollOutcome.NO_QUEST, quests.rerollDaily(stats).outcome(),
                "an already complete board has nothing left to reroll");
    }

    @Test
    void theRerollCommandAnswersAPlayer() {
        plugin.getConfig().set("quests.daily-count", 1);
        plugin.getConfig().set("quests.weekly-count", 0);
        PlayerMock player = angler("CommandReroller");

        player.performCommand("openfish quests reroll");
        var message = player.nextComponentMessage();
        assertNotNull(message);
        String text = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                .plainText().serialize(message);
        assertTrue(text.contains("New daily contract"), text);
    }
}
