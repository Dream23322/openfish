package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import dev.openfish.collection.CollectionManager;
import dev.openfish.stats.PlayerStats;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Legendary > record > new species > rank-up > trophy, one title per catch. */
class CatchFeedbackTest extends PluginTestBase {
    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        plugin.rods().giveCustomRod(player);
        return player;
    }

    private Catch trophy() {
        return new Catch(FishSpecies.COD, 1_000, 100,
                SizeTier.TROPHY, CatchTier.GREAT, "test", "Test Spot", 50,
                System.currentTimeMillis());
    }

    private PlayerStats.RecordUpdate plainUpdate() {
        return new PlayerStats.RecordUpdate(false, false, null, null, 0, 0);
    }

    @Test
    void aRankUpTitleBeatsATrophyTitle() {
        PlayerMock player = angler();
        FishingListener listener = new FishingListener(plugin, plugin.fishItems());

        boolean titleShown = listener.present(player, trophy(), player.getLocation(),
                plainUpdate(), 0, CollectionManager.Result.none(), true);

        assertFalse(titleShown, "the trophy title has to yield to the rank-up");
        assertFalse(FishingListener.trophyTitleAllowed(true, false));
        assertFalse(FishingListener.trophyTitleAllowed(true, true));
        assertTrue(FishingListener.trophyTitleAllowed(false, false));
        assertFalse(FishingListener.trophyTitleAllowed(false, true));
    }

    @Test
    void aLegendaryTitleStillBeatsARankUpTitle() {
        PlayerMock player = angler();
        FishingListener listener = new FishingListener(plugin, plugin.fishItems());
        Catch legendary = new Catch(FishSpecies.CLOWNFISH, 1, 10,
                SizeTier.AVERAGE, CatchTier.OUTSTANDING, "test", "Test Spot", 50,
                System.currentTimeMillis(), SpecialFish.NEMO);

        boolean titleShown = listener.present(player, legendary, player.getLocation(),
                plainUpdate(), 0, CollectionManager.Result.none(), true);

        assertTrue(titleShown, "the legendary title owns this catch");
    }

    @Test
    void aTrophyStillGetsItsTitleWithoutARankUp() {
        PlayerMock player = angler();
        FishingListener listener = new FishingListener(plugin, plugin.fishItems());

        boolean titleShown = listener.present(player, trophy(), player.getLocation(),
                plainUpdate(), 0, CollectionManager.Result.none(), false);

        assertTrue(titleShown, "a trophy still gets its title without a rank-up");
    }
}
