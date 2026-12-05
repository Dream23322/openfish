package dev.openfish;

import dev.openfish.fishing.JunkType;
import dev.openfish.util.TaskGuard;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercises the repeating tasks through the scheduler instead of calling their
 * code directly: the sweep is what sells junk automatically, the autorod check
 * is what refuses to hand out a rod while the player is still in combat, and a
 * guard is what keeps a throwing task scheduled.
 */
class ScheduledPathsTest extends PluginTestBase {
    @Test
    void thePeriodicSweepSellsAgedJunkAndStaysAlive() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItem(0, agedJunk());

        // The sweep runs every 20 ticks from onEnable.
        server.getScheduler().performTicks(21);

        assertNull(player.getInventory().getItem(0), "the sweep must clear the aged junk");
        assertEquals(42, plugin.stats().coins(player.getUniqueId()),
                "the sweep is what pays for junk automatically");
        assertTrue(plugin.fishExpiry().health().runs() >= 1, "the sweep task must have run");
        assertEquals(0, plugin.fishExpiry().health().failures());
    }

    @Test
    void freshJunkSurvivesTheSweep() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItem(0, junk(JunkType.RUSTY_CAN, 42, System.currentTimeMillis()));

        server.getScheduler().performTicks(21);

        assertTrue(plugin.junkItems().isJunk(player.getInventory().getItem(0)));
        assertEquals(0, plugin.stats().coins(player.getUniqueId()));
    }

    @Test
    void aThrowingRepeatingTaskKeepsRunningOnTheScheduler() {
        TaskGuard guard = new TaskGuard("scheduled", plugin.getLogger());
        AtomicInteger ran = new AtomicInteger();
        server.getScheduler().runTaskTimer(plugin, guard.wrap(() -> {
            ran.incrementAndGet();
            throw new IllegalStateException("boom");
        }), 1L, 1L);

        server.getScheduler().performTicks(5);

        assertTrue(ran.get() >= 4, "the task must keep firing after the first failure");
        assertEquals(ran.get(), guard.runs());
        assertEquals(ran.get(), guard.failures(), "every one of those runs threw");
    }

    private void createArea(PlayerMock player) {
        World world = player.getWorld();
        player.teleport(new Location(world, 5.5, 64, 5.5));
        Block first = world.getBlockAt(0, 60, 0);
        Block second = world.getBlockAt(10, 70, 10);
        plugin.autorod().select(player, first, true);
        plugin.autorod().select(player, second, false);
        assertTrue(plugin.autorod().saveSelection(player), "the area has to be saved");
    }

    @Test
    void combatBlocksRodDelivery() {
        PlayerMock player = server.addPlayer("Angler");
        createArea(player);
        plugin.getConfig().set("combat.out-of-combat-seconds", 60);
        plugin.autorod().recordCombat(player.getUniqueId());

        // The autorod check runs every 40 ticks and must leave the player alone.
        server.getScheduler().performTicks(41);

        assertFalse(plugin.rods().hasCustomRod(player), "no rod while the player is still in combat");
        assertTrue(plugin.autorod().inCombat(player.getUniqueId()));
        assertTrue(plugin.autorod().health().runs() >= 1, "the rod check must run through its guard");
        assertEquals(0, plugin.autorod().health().failures());
    }

    @Test
    void theLeaderboardRefreshRunsThroughItsGuard() {
        // The refresh interval is 10 seconds, and the first refresh at enable
        // time is not scheduled, so this waits for a real timer run.
        server.getScheduler().performTicks(201);

        assertTrue(plugin.leaderboards().health().runs() >= 1,
                "the leaderboard refresh must run through its guard");
        assertEquals(0, plugin.leaderboards().health().failures());
    }

    @Test
    void theRodArrivesOnceTheWindowActuallyElapses() throws InterruptedException {
        PlayerMock player = server.addPlayer("Angler");
        createArea(player);
        plugin.getConfig().set("combat.out-of-combat-seconds", 1);
        plugin.autorod().recordCombat(player.getUniqueId());

        server.getScheduler().performTicks(41);
        assertFalse(plugin.rods().hasCustomRod(player), "still in combat after the first check");

        Thread.sleep(1_100L);

        server.getScheduler().performTicks(41);

        assertTrue(plugin.rods().hasCustomRod(player),
                "the rod has to arrive once the cooldown has really passed");
        assertEquals(0, plugin.autorod().health().failures());
    }

    @Test
    void aPlayerOutsideTheAreaGetsNothing() {
        PlayerMock player = server.addPlayer("Angler");
        createArea(player);
        player.teleport(new Location(player.getWorld(), 200.5, 64, 200.5));
        plugin.getConfig().set("combat.out-of-combat-seconds", 0);

        server.getScheduler().performTicks(41);

        assertFalse(plugin.rods().hasCustomRod(player));
    }
}
