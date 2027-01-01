package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Trophy and legendary fish can be kept instead of expiring. */
class TrophyKeepTest extends PluginTestBase {
    private ItemStack fish(FishSpecies species, double kg, SizeTier size, SpecialFish special,
                           long caughtAt) {
        Catch caught = new Catch(species, kg, species.maxCm(), size, CatchTier.GOOD,
                "test", "Test Spot", 50, caughtAt, special);
        return plugin.fishItems().create(caught);
    }

    private FishExpiry.Sales sweep(PlayerMock player) {
        return plugin.fishExpiry().sweepInventory(player.getInventory(),
                System.currentTimeMillis(), plugin.config().fishLifetimeSeconds() * 1000L);
    }

    @Test
    void trophyAndLegendaryFishAreKeptWhileOtherFishStillExpire() {
        plugin.getConfig().set("fishing.keep-trophy-catches", true);
        PlayerMock player = server.addPlayer("Collector");
        long old = System.currentTimeMillis()
                - plugin.config().fishLifetimeSeconds() * 1000L - 5_000L;
        player.getInventory().setItem(0, fish(FishSpecies.COD, 12.0, SizeTier.TROPHY,
                null, old));
        player.getInventory().setItem(1, fish(FishSpecies.CLOWNFISH, 0.1, SizeTier.TROPHY,
                SpecialFish.NEMO, old));
        player.getInventory().setItem(2, fish(FishSpecies.COD, 2.0, SizeTier.AVERAGE,
                null, old));

        sweep(player);

        assertNotNull(player.getInventory().getItem(0), "a Trophy catch stays");
        assertNotNull(player.getInventory().getItem(1), "a legendary find stays");
        assertNull(player.getInventory().getItem(2), "an ordinary aged fish still expires");
    }

    @Test
    void theDefaultStillLetsTrophyFishExpire() {
        PlayerMock player = server.addPlayer("Collector");
        long old = System.currentTimeMillis()
                - plugin.config().fishLifetimeSeconds() * 1000L - 5_000L;
        player.getInventory().setItem(0, fish(FishSpecies.COD, 12.0, SizeTier.TROPHY,
                null, old));

        sweep(player);

        assertNull(player.getInventory().getItem(0));
    }

    @Test
    void theKeepsakeCheckRecognisesTrophyAndLegendaryItems() {
        long now = System.currentTimeMillis();
        assertTrue(plugin.fishItems().isKeepsake(
                fish(FishSpecies.COD, 12.0, SizeTier.AVERAGE, null, now)));
        assertTrue(plugin.fishItems().isKeepsake(
                fish(FishSpecies.COD, 2.0, SizeTier.AVERAGE, SpecialFish.DORY, now)));
        assertFalse(plugin.fishItems().isKeepsake(
                fish(FishSpecies.COD, 2.0, SizeTier.AVERAGE, null, now)));
    }
}
