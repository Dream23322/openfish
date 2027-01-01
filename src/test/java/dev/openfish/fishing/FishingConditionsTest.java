package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Environment conditions nudge rarity and size without replacing the base odds. */
class FishingConditionsTest extends PluginTestBase {
    @Test
    void biomeKeysMapToClimateGroups() {
        assertEquals(FishingConditions.Climate.COLD,
                FishingConditions.Climate.fromBiomeKey("minecraft:snowy_plains"));
        assertEquals(FishingConditions.Climate.COLD,
                FishingConditions.Climate.fromBiomeKey("frozen_ocean"));
        assertEquals(FishingConditions.Climate.COLD,
                FishingConditions.Climate.fromBiomeKey("old_growth_pine_taiga"));
        assertEquals(FishingConditions.Climate.WARM,
                FishingConditions.Climate.fromBiomeKey("desert"));
        assertEquals(FishingConditions.Climate.WARM,
                FishingConditions.Climate.fromBiomeKey("jungle"));
        assertEquals(FishingConditions.Climate.WARM,
                FishingConditions.Climate.fromBiomeKey("warm_ocean"));
        assertEquals(FishingConditions.Climate.TEMPERATE,
                FishingConditions.Climate.fromBiomeKey("plains"));
        assertEquals(FishingConditions.Climate.TEMPERATE,
                FishingConditions.Climate.fromBiomeKey(null));
    }

    @Test
    void surveyReadsNightDepthWeatherAndWeeds() {
        PlayerMock player = server.addPlayer("Angler");
        World world = player.getWorld();
        int top = 101;
        for (int y = top - 2; y <= top; y++) {
            world.getBlockAt(4, y, 4).setType(Material.WATER);
        }
        world.getBlockAt(4, top - 3, 4).setType(Material.STONE);
        world.setTime(15_000L);

        FishingConditions conditions = FishingConditions.survey(
                new Location(world, 4.5, top + 0.5, 4.5), false);

        assertTrue(conditions.night(), "15000 ticks is night");
        assertEquals(3, conditions.depth(), "three water blocks sit below the bobber");
        assertFalse(conditions.weedy(), "plain water has no weeds");

        world.getBlockAt(4, top - 2, 4).setType(Material.KELP_PLANT);
        FishingConditions weedy = FishingConditions.survey(
                new Location(world, 4.5, top + 0.5, 4.5), false);
        assertTrue(weedy.weedy(), "kelp in the column counts once");
        assertEquals(3, weedy.depth(), "kelp still belongs to the water column");
    }

    @Test
    void depthClampsAtTheMaximumBonus() {
        FishingConditions deep = new FishingConditions(
                false, 999, FishingConditions.Climate.TEMPERATE, false, false, false);
        assertEquals(FishingConditions.MAX_DEPTH, deep.depth());
        assertEquals(0, new FishingConditions(
                false, -4, FishingConditions.Climate.TEMPERATE, false, false, false).depth());
    }

    @Test
    void environmentRareBiasAddsNightDepthAndWarmBiomes() {
        CatchRoller roller = new CatchRoller(plugin.config());
        FishingConditions nightDeepWarm = new FishingConditions(
                true, 10, FishingConditions.Climate.WARM, false, false, false);

        double expected = plugin.config().nightRareBonus()
                + 10 * plugin.config().depthRareBonus()
                + plugin.config().warmRareBonus();
        assertEquals(expected, roller.rareBias(nightDeepWarm), 1e-9);
        assertEquals(0.0, roller.rareBias(FishingConditions.NONE), 1e-9);
        assertEquals(0.0, roller.rareBias(null), 1e-9);
    }

    @Test
    void coldBiomesRaiseTheSizeBiasAndSlowBiomesDoNot() {
        CatchRoller roller = new CatchRoller(plugin.config());
        FishingConditions cold = new FishingConditions(
                false, 0, FishingConditions.Climate.COLD, false, false, false);

        assertEquals(1.0 + plugin.config().coldSizeBonus(),
                roller.sizeBias(null, cold, null), 1e-9);
        assertEquals(1.0, roller.sizeBias(null, FishingConditions.NONE, null), 1e-9);
        assertEquals(1.0, roller.sizeBias(null, false, false, null, false), 1e-9,
                "the legacy overload keeps its neutral environment");
    }

    @Test
    void environmentBiasMakesHigherTiersMoreCommonWithoutChangingTierOne() {
        double plain = FishSpecies.COD.rarityWeight(0.0, 0.0);
        double biased = FishSpecies.COD.rarityWeight(0.0, 0.2);
        assertEquals(plain, biased, 1e-9, "tier 1 never changes");

        FishSpecies rare = FishSpecies.BLUE_WHALE;
        assertEquals(rare.weight() * (1.0 + 0.2 * (rare.tier() - 1)),
                rare.rarityWeight(0.0, 0.2), 1e-9);
        assertEquals(rare.weight(), rare.rarityWeight(0.0), 1e-9);
    }
}
