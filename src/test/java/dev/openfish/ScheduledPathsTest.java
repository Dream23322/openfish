package dev.openfish;

import dev.openfish.fishing.Junk;
import dev.openfish.fishing.JunkType;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercises the two repeating tasks through the scheduler instead of calling
 * their code directly: the sweep is what sells junk automatically, and the
 * autorod check is what refuses to hand out a rod while the player is still in
 * combat.
 */
class ScheduledPathsTest extends PluginTestBase {
    private static final int VALUE = 42;

    private ItemStack agedJunk() {
        long lifetime = plugin.config().fishLifetimeSeconds() * 1000L;
        return plugin.junkItems().create(new Junk(JunkType.RUSTY_CAN, VALUE, "Test Spot",
                System.currentTimeMillis() - lifetime - 1_000L));
    }

    @Test
    void thePeriodicSweepSellsAgedJunkAndStaysAlive() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItem(0, agedJunk());

        // The sweep runs every 20 ticks from onEnable.
        server.getScheduler().performTicks(21);

        assertNull(player.getInventory().getItem(0), "the sweep must clear the aged junk");
        assertEquals(VALUE, plugin.stats().coins(player.getUniqueId()),
                "the sweep is what pays for junk automatically");
        assertTrue(plugin.fishExpiry().health().runs() >= 1, "the sweep task must have run");
        assertEquals(0, plugin.fishExpiry().health().failures());
    }

    @Test
    void freshJunkSurvivesTheSweep() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItem(0, plugin.junkItems().create(
                new Junk(JunkType.RUSTY_CAN, VALUE, "Test Spot", System.currentTimeMillis())));

        server.getScheduler().performTicks(21);

        assertTrue(plugin.junkItems().isJunk(player.getInventory().getItem(0)));
        assertEquals(0, plugin.stats().coins(player.getUniqueId()));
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
    void combatBlocksRodDeliveryUntilTheWindowIsOver() {
        PlayerMock player = server.addPlayer("Angler");
        createArea(player);
        plugin.getConfig().set("combat.out-of-combat-seconds", 60);
        plugin.autorod().recordCombat(player.getUniqueId());

        // The autorod check runs every 40 ticks and must leave the player alone.
        server.getScheduler().performTicks(41);

        assertFalse(plugin.rods().hasCustomRod(player), "no rod while the player is still in combat");
        assertTrue(plugin.autorod().inCombat(player.getUniqueId()));

        // With the window elapsed the same tick hands the rod out.
        plugin.getConfig().set("combat.out-of-combat-seconds", 0);
        server.getScheduler().performTicks(41);

        assertTrue(plugin.rods().hasCustomRod(player), "the rod arrives once the window is over");
        assertTrue(plugin.autorod().health().runs() >= 1);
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
