package dev.openfish.contest;

import dev.openfish.PluginTestBase;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import dev.openfish.stats.PlayerStats;
import org.bukkit.ChatColor;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Admin-run fishing contests count fish, rank anglers and pay the winner. */
class ContestTest extends PluginTestBase {
    private Catch fish(double kg) {
        return new Catch(FishSpecies.COD, kg, 30, SizeTier.AVERAGE, CatchTier.GOOD,
                "test", "Test Spot", 50, System.currentTimeMillis());
    }

    private String drain(PlayerMock player) {
        StringBuilder text = new StringBuilder();
        String message;
        while ((message = player.nextMessage()) != null) {
            text.append(ChatColor.stripColor(message)).append('\n');
        }
        return text.toString();
    }

    @Test
    void contestRanksAnglersAndPaysTheWinnerWhenTimeRunsOut() {
        plugin.getConfig().set("contest.reward-coins", 400);
        plugin.getConfig().set("contest.reward-xp", 100);
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        PlayerMock first = server.addPlayer("First");
        PlayerMock second = server.addPlayer("Second");
        plugin.stats().getOrCreate(first.getUniqueId(), first.getName());
        plugin.stats().getOrCreate(second.getUniqueId(), second.getName());

        admin.performCommand("openfish contest start 15");
        assertTrue(plugin.contests().isRunning());
        plugin.contests().recordCatch(first, fish(2));
        plugin.contests().recordCatch(first, fish(3));
        plugin.contests().recordCatch(second, fish(5));

        var standings = plugin.contests().standings();
        assertEquals(2, standings.size());
        assertEquals(first.getUniqueId(), standings.get(0).playerId());
        assertEquals(2, standings.get(0).fish());
        assertEquals(5.0, standings.get(0).totalWeight(), 1e-9);

        server.getScheduler().performTicks(16 * 20L);
        assertFalse(plugin.contests().isRunning(), "the timer has to finish the contest");
        PlayerStats firstStats = plugin.stats().get(first.getUniqueId());
        PlayerStats secondStats = plugin.stats().get(second.getUniqueId());
        assertEquals(400L, firstStats.coins());
        assertEquals(100L, firstStats.xp());
        assertEquals(0L, secondStats.coins());
        assertEquals(0L, secondStats.xp());
        assertTrue(drain(first).contains("CONTEST OVER"), "the result has to be broadcast");
    }

    @Test
    void statusAndEarlyStopCommandsWork() {
        plugin.getConfig().set("contest.reward-coins", 250);
        plugin.getConfig().set("contest.reward-xp", 50);
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        PlayerMock angler = server.addPlayer("Angler");
        plugin.stats().getOrCreate(angler.getUniqueId(), angler.getName());

        admin.performCommand("openfish contest start 60");
        plugin.contests().recordCatch(angler, fish(4));

        admin.performCommand("openfish contest status");
        String status = drain(admin);
        assertTrue(status.contains("Fishing Contest"), status);
        assertTrue(status.contains("Angler"), status);
        assertTrue(status.contains("1 fish"), status);

        admin.performCommand("openfish contest stop");
        assertFalse(plugin.contests().isRunning());
        assertEquals(250L, plugin.stats().get(angler.getUniqueId()).coins());
        admin.performCommand("openfish contest stop");
        assertTrue(drain(admin).contains("No fishing contest is running"));
    }

    @Test
    void contestCanBeDisabledAndAnEmptyContestStillEnds() {
        plugin.getConfig().set("contest.enabled", false);
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        admin.performCommand("openfish contest start");
        assertFalse(plugin.contests().isRunning());
        assertTrue(drain(admin).contains("turned off"));

        plugin.getConfig().set("contest.enabled", true);
        admin.performCommand("openfish contest start 10");
        assertTrue(plugin.contests().isRunning());
        server.getScheduler().performTicks(11 * 20L);
        assertFalse(plugin.contests().isRunning());
        assertTrue(drain(admin).contains("Nobody caught a fish"));
    }

    @Test
    void onlyTheTopThreeStandingsAreListed() {
        plugin.getConfig().set("contest.default-seconds", 30);
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        admin.performCommand("openfish contest start");
        for (int index = 0; index < 4; index++) {
            PlayerMock player = server.addPlayer("Angler" + index);
            plugin.contests().recordCatch(player, fish(index + 1));
        }

        admin.performCommand("openfish contest status");
        String status = drain(admin);
        assertTrue(status.contains("Angler3"), status);
        assertTrue(status.contains("Angler1"), status);
        assertFalse(status.contains("Angler0"), "only the top three are listed");

        assertEquals(4, plugin.contests().standings().size());
        assertEquals(UUID.class, plugin.contests().standings().get(0).playerId().getClass());
    }
}
