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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Quest state has to survive the database round trip a restart performs. */
class QuestPersistenceTest extends PluginTestBase {
    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private Catch catchOf(FishSpecies species) {
        return new Catch(species, 5, species.minCm(), SizeTier.AVERAGE, CatchTier.GOOD,
                "test", "Test Spot", 50, System.currentTimeMillis());
    }

    @Test
    void questProgressSurvivesAReload() {
        PlayerMock player = server.addPlayer("Saver");
        PlayerStats stats = statsOf(player);
        stats.setQuestState("d20000-0", 5, false);
        stats.setQuestState("d20000-1", 10, true);
        stats.incrementQuestsCompleted();
        plugin.stats().markDirty();

        assertTrue(plugin.stats().saveNow());
        plugin.stats().load();

        PlayerStats reloaded = plugin.stats().get(player.getUniqueId());
        assertNotNull(reloaded);
        assertEquals(5, reloaded.questState("d20000-0").progress());
        assertFalse(reloaded.questState("d20000-0").completed());
        assertEquals(10, reloaded.questState("d20000-1").progress());
        assertTrue(reloaded.questState("d20000-1").completed());
        assertEquals(1, reloaded.questsCompleted());
    }

    @Test
    void aCompletedQuestRowDoesNotPayAgainAfterAReload() {
        plugin.getConfig().set("quests.daily-count", 1);
        plugin.getConfig().set("quests.weekly-count", 0);
        QuestManager quests = new QuestManager(plugin, () -> 20_000L);
        PlayerMock player = server.addPlayer("Payer");
        PlayerStats stats = statsOf(player);
        Quest quest = quests.active().get(0);

        for (int index = 0; index < quest.target(); index++) {
            quests.trackCatch(player, catchOf(FishSpecies.COD), 1);
        }
        long coins = stats.coins();
        assertEquals(1, stats.questsCompleted());
        plugin.stats().saveNow();
        plugin.stats().load();

        PlayerStats reloaded = plugin.stats().get(player.getUniqueId());
        assertTrue(reloaded.questState(quest.id()).completed());
        QuestManager sameDay = new QuestManager(plugin, () -> 20_000L);
        int paid = sameDay.trackCatch(player, catchOf(FishSpecies.COD), 1);

        assertEquals(0, paid, "a stored completion must not pay again");
        assertEquals(coins, reloaded.coins());
        assertEquals(1, reloaded.questsCompleted());
    }
}
