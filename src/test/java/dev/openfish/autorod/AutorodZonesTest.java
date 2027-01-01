package dev.openfish.autorod;

import dev.openfish.PluginTestBase;
import org.bukkit.Location;
import org.bukkit.World;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A server can save more than one autorod zone, and /openfish rod can be
 * turned off as a way to get a rod.
 */
class AutorodZonesTest extends PluginTestBase {
    private void addZone(PlayerMock admin, int minX, int maxX) {
        World world = admin.getWorld();
        plugin.autorod().select(admin, world.getBlockAt(minX, 60, 0), true);
        plugin.autorod().select(admin, world.getBlockAt(maxX, 70, 10), false);
        assertTrue(plugin.autorod().saveSelection(admin), "the zone has to be saved");
    }

    @Test
    void severalZonesAreSavedAndBothHandOutRods() {
        PlayerMock admin = server.addPlayer("Admin");
        addZone(admin, 0, 10);
        addZone(admin, 100, 110);
        assertEquals(2, plugin.autorod().areas().size());

        PlayerMock first = server.addPlayer("First");
        first.teleport(new Location(first.getWorld(), 5.5, 64, 5.5));
        PlayerMock second = server.addPlayer("Second");
        second.teleport(new Location(second.getWorld(), 105.5, 64, 5.5));
        plugin.getConfig().set("combat.out-of-combat-seconds", 0);

        server.getScheduler().performTicks(41);

        assertTrue(plugin.rods().hasCustomRod(first), "the first zone hands out a rod");
        assertTrue(plugin.rods().hasCustomRod(second), "the second zone hands out a rod");
    }

    @Test
    void reloadKeepsEveryZone() {
        PlayerMock admin = server.addPlayer("Admin");
        addZone(admin, 0, 10);
        addZone(admin, 100, 110);

        plugin.autorod().load();

        assertEquals(2, plugin.autorod().areas().size(), "both zones must survive a reload");
        assertTrue(plugin.autorod().contains(new Location(admin.getWorld(), 5, 64, 5)));
        assertTrue(plugin.autorod().contains(new Location(admin.getWorld(), 105, 64, 5)));
    }

    @Test
    void removingOneZoneKeepsTheOther() {
        PlayerMock admin = server.addPlayer("Admin");
        addZone(admin, 0, 10);
        addZone(admin, 100, 110);

        assertTrue(plugin.autorod().remove(admin, 1));

        assertEquals(1, plugin.autorod().areas().size());
        assertFalse(plugin.autorod().contains(new Location(admin.getWorld(), 5, 64, 5)),
                "the removed zone is gone");
        assertTrue(plugin.autorod().contains(new Location(admin.getWorld(), 105, 64, 5)),
                "the other zone stays active");
    }

    @Test
    void theClaimCommandCanBeTurnedOff() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.getConfig().set("rods.claim-command", false);

        player.performCommand("openfish rod");

        assertFalse(plugin.rods().hasCustomRod(player),
                "the disabled command must not hand out a rod");
    }

    @Test
    void theClaimCommandWorksByDefault() {
        PlayerMock player = server.addPlayer("Angler");

        player.performCommand("openfish rod");

        assertTrue(plugin.rods().hasCustomRod(player),
                "the command still gives a rod by default");
    }

    @Test
    void theClaimCommandCanBeRestrictedToAutorodAreas() {
        PlayerMock admin = server.addPlayer("Admin");
        addZone(admin, 0, 10);
        plugin.getConfig().set("rods.claim-only-in-autorod", true);

        PlayerMock outsider = server.addPlayer("Outsider");
        outsider.teleport(new Location(outsider.getWorld(), 50.5, 64, 5.5));
        outsider.performCommand("openfish rod");

        assertFalse(plugin.rods().hasCustomRod(outsider),
                "outside an autorod area the command must not hand out a rod");

        outsider.teleport(new Location(outsider.getWorld(), 5.5, 64, 5.5));
        outsider.performCommand("openfish rod claim");

        assertTrue(plugin.rods().hasCustomRod(outsider),
                "inside the saved autorod area the claim command still works");
    }
}
