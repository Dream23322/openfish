package dev.openfish.spot;

import dev.openfish.PluginTestBase;
import dev.openfish.fishing.CatchRoller;
import dev.openfish.fishing.FishSpecies;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Spot level and quality are stored values, and spot level caps the fish tier. */
class SpotLevelTest extends PluginTestBase {
    private static final int TOP = 101;

    private PlayerMock player;

    private Spot createSpot() throws Exception {
        player = server.addPlayer("Angler");
        World world = player.getWorld();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                for (int y = TOP - 1; y <= TOP; y++) {
                    world.getBlockAt(x, y, z).setType(Material.WATER);
                }
            }
        }
        player.teleport(new Location(world, 1.5, TOP + 1, 1.5));
        return plugin.spots().create(player, new CreateRequest(null, SpotShape.FLOOD, "pond")).spot();
    }

    @Test
    void newSpotsStartAtTheTopLevelAndBothValuesSurviveAReload() throws Exception {
        Spot spot = createSpot();
        assertEquals(FishSpecies.MAX_TIER, Spot.MAX_LEVEL,
                "spot level must be able to unlock every fish tier");
        assertEquals(15, spot.level());

        plugin.spots().setLevel(spot, 4);
        plugin.spots().setQuality(spot, 73);
        plugin.spots().saveNow();
        plugin.spots().load();

        Spot reloaded = plugin.spots().find("pond");
        assertEquals(4, reloaded.level());
        assertEquals(73, reloaded.quality());
    }

    @Test
    void outOfRangeValuesAreRejected() throws Exception {
        Spot spot = createSpot();

        SpotException lowLevel = assertThrows(SpotException.class,
                () -> plugin.spots().setLevel(spot, 0));
        assertEquals("spot-level-invalid", lowLevel.messageKey());
        SpotException highLevel = assertThrows(SpotException.class,
                () -> plugin.spots().setLevel(spot, 16));
        assertEquals("spot-level-invalid", highLevel.messageKey());
        SpotException lowQuality = assertThrows(SpotException.class,
                () -> plugin.spots().setQuality(spot, -1));
        assertEquals("spot-quality-invalid", lowQuality.messageKey());
        SpotException highQuality = assertThrows(SpotException.class,
                () -> plugin.spots().setQuality(spot, 101));
        assertEquals("spot-quality-invalid", highQuality.messageKey());
        assertEquals(15, spot.level());
    }

    @Test
    void spotLevelCapsTheFishTierAndBaitStillCapsItToo() throws Exception {
        Spot spot = createSpot();
        plugin.getConfig().set("fishing.legendary-chance", 0.0);
        CatchRoller roller = new CatchRoller(plugin.config());

        plugin.spots().setLevel(spot, 1);
        for (int roll = 0; roll < 2_000; roll++) {
            assertTrue(roller.roll(null, false, false, spot, 5).species().tier() <= 1,
                    "a level 1 spot must stay in fish tier 1");
        }

        plugin.spots().setLevel(spot, 15);
        for (int roll = 0; roll < 2_000; roll++) {
            assertTrue(roller.roll(null, false, false, spot, 1).species().tier() <= 2,
                    "bait level 1 must still cap the tier at 2");
        }
    }
}
