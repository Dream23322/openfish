package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Kelp and every seagrass block under a bobber add the flat size bonus. */
class WaterWeedsTest extends PluginTestBase {
    private World world;
    private Location bobber;

    @BeforeEach
    void water() {
        world = server.addPlayer("Angler").getWorld();
        for (int y = 60; y <= 64; y++) {
            world.getBlockAt(0, y, 0).setType(Material.WATER);
        }
        bobber = new Location(world, 0.5, 64.5, 0.5);
    }

    private void weed(int y, Material type) {
        world.getBlockAt(0, y, 0).setType(type);
    }

    @Test
    void clearWaterHasNoBonus() {
        assertFalse(WaterWeeds.below(bobber));
    }

    @Test
    void kelpPlantBelowCounts() {
        weed(62, Material.KELP_PLANT);
        assertTrue(WaterWeeds.below(bobber));
    }

    @Test
    void kelpTopBelowCounts() {
        weed(63, Material.KELP);
        assertTrue(WaterWeeds.below(bobber));
    }

    @Test
    void seagrassBelowCounts() {
        weed(61, Material.SEAGRASS);
        assertTrue(WaterWeeds.below(bobber));
    }

    @Test
    void tallSeagrassBelowCounts() {
        weed(61, Material.TALL_SEAGRASS);
        assertTrue(WaterWeeds.below(bobber));
    }

    @Test
    void aBobberInsideKelpCounts() {
        weed(64, Material.KELP_PLANT);
        assertTrue(WaterWeeds.below(bobber));
    }

    @Test
    void aBobberInTheAirAboveTheWaterStillFindsTheWeed() {
        // The hook can float in the air block on top of the surface water.
        bobber = new Location(world, 0.5, 65.5, 0.5);
        weed(62, Material.KELP_PLANT);
        assertTrue(WaterWeeds.below(bobber));
    }

    @Test
    void aBubbleColumnDoesNotHideTheWeedBelow() {
        weed(63, Material.BUBBLE_COLUMN);
        weed(61, Material.SEAGRASS);
        assertTrue(WaterWeeds.below(bobber));
    }

    @Test
    void aSolidFloorStopsTheSearch() {
        weed(63, Material.STONE);
        weed(62, Material.KELP_PLANT);
        assertFalse(WaterWeeds.below(bobber), "kelp under a floor is not in the bobber's water column");
    }

    @Test
    void aMissingWorldIsNotWeedy() {
        assertFalse(WaterWeeds.below(new Location(null, 0.5, 64.5, 0.5)));
    }
}
