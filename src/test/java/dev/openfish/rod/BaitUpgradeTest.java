package dev.openfish.rod;

import dev.openfish.PluginTestBase;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Bait is bought with junk coins, caps at level 5 and survives a stats reload. */
class BaitUpgradeTest extends PluginTestBase {
    @Test
    void baitUpgradesCostTheListedCoinsAndStopAtTheMaximum() {
        Player player = server.addPlayer("Angler");
        assertEquals(1, plugin.rods().baitLevel(player), "everyone starts on bait 1");

        plugin.rods().addCoins(player, 100);
        assertTrue(plugin.rods().upgradeBait(player));
        assertEquals(2, plugin.rods().baitLevel(player));
        assertEquals(0, plugin.rods().getCoins(player));
        assertFalse(plugin.rods().upgradeBait(player), "the next upgrade costs 150");
        assertEquals(2, plugin.rods().baitLevel(player));

        plugin.rods().addCoins(player, 150 + 200 + 250);
        assertTrue(plugin.rods().upgradeBait(player));
        assertTrue(plugin.rods().upgradeBait(player));
        assertTrue(plugin.rods().upgradeBait(player));
        assertEquals(5, plugin.rods().baitLevel(player));
        assertEquals(0, plugin.rods().getCoins(player));
        assertFalse(plugin.rods().upgradeBait(player), "bait 5 is the maximum");

        plugin.stats().saveNow();
        plugin.stats().load();
        assertEquals(5, plugin.rods().baitLevel(player), "bait has to survive a reload");
    }
}
