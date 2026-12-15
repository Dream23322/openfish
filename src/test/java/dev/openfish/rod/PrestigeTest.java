package dev.openfish.rod;

import dev.openfish.PluginTestBase;
import dev.openfish.stats.PlayerStats;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Prestige: it needs the cap, resets the run and makes the next run longer. */
class PrestigeTest extends PluginTestBase {
    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return player;
    }

    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    @Test
    void aPrestigeNeedsTheLevelCap() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        statsOf(player).setXp(plugin.rods().xpForLevel(10));

        assertEquals(RodManager.PrestigeResult.NOT_AT_MAX, plugin.rods().prestige(player));
        assertEquals(0, statsOf(player).prestige());
    }

    @Test
    void aPrestigeResetsTheRunAndPaysCoins() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel()));
        stats.setLureLevel(3);
        stats.setLuckLevel(2);
        stats.setWeightLevel(1);
        stats.setMultiHookLevel(2);
        long before = stats.coins();

        assertEquals(RodManager.PrestigeResult.DONE, plugin.rods().prestige(player));

        assertEquals(1, stats.prestige());
        assertEquals(0, stats.xp());
        assertEquals(0, stats.lureLevel());
        assertEquals(0, stats.luckLevel());
        assertEquals(0, stats.weightLevel());
        assertEquals(0, stats.multiHookLevel());
        assertTrue(plugin.outfits().items().hasFullSet(player),
                "prestige 1 has to hand over the fishing outfit");
        assertEquals(5000L, stats.coins() - before);
        assertEquals(1, plugin.rods().getRodLevel(player));
        assertEquals("★", plugin.rods().getCustomRod(player).prestigeStars());
    }

    @Test
    void aPrestigeRaisesTheXpEveryLevelNeeds() {
        long base = plugin.rods().xpForLevel(10);
        long first = plugin.rods().xpForLevel(10, 1);

        assertTrue(first > base);
        assertEquals(0.25, (first - base) / (double) base, 0.01);
        assertEquals(10, plugin.rods().levelForXp(first, 1));
        assertEquals(9, plugin.rods().levelForXp(first - 1, 1));
    }

    @Test
    void aPrestigePaysMoreCatchXp() {
        assertEquals(100, plugin.rods().withPrestigeBonus(100, 0));
        assertEquals(110, plugin.rods().withPrestigeBonus(100, 1));
        assertEquals(3, plugin.rods().levelForXp(plugin.rods().xpForLevel(3), 0));
    }

    @Test
    void theHighestPrestigeCannotBeExceeded() {
        plugin.getConfig().set("rods.max-prestige", 1);
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel(), 1));

        assertEquals(RodManager.PrestigeResult.MAX_PRESTIGE, plugin.rods().prestige(player));
        assertEquals(1, stats.prestige());
    }
}
