package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import dev.openfish.spot.CreateRequest;
import dev.openfish.spot.Spot;
import dev.openfish.spot.SpotShape;
import dev.openfish.stats.PlayerStats;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.FishHookMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OpenFish only handles a catch when the bobber's block is a spot cell. The
 * bobber floats in the surface water cell; a shape spot created from in or
 * under the water can record its top one cell lower, so the bobber's block was
 * outside the spot and the catch was silently left as a vanilla fish.
 */
class CatchSpotTest extends PluginTestBase {
    private static final int TOP = 101;

    private PlayerMock player;
    private World world;

    /** A 3x3 pool whose top water cell is {@code top}, filled {@code depth} deep. */
    private void pool(int top, int depth) {
        player = server.addPlayer("Angler");
        world = player.getWorld();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                for (int y = top - depth + 1; y <= top; y++) {
                    world.getBlockAt(x, y, z).setType(Material.WATER);
                }
            }
        }
        player.getInventory().setItemInMainHand(new ItemStack(Material.FISHING_ROD));
        plugin.getConfig().set("fishing.junk-chance", 0.0);
    }

    /** A registered flood spot, whose top is the surface water cell. */
    private Spot floodSpot() throws Exception {
        pool(TOP, 2);
        player.teleport(new Location(world, 1.5, TOP + 1, 1.5));
        return plugin.spots().create(player, new CreateRequest(null, SpotShape.FLOOD, "pond")).spot();
    }

    /**
     * A spot registered over the lower two water cells only, so its top sits
     * one cell below the surface cell the bobber floats in. A radius spot
     * created while standing under the water is what produces this.
     */
    private Spot lowerTopSpot() throws Exception {
        pool(TOP, 3);
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                world.getBlockAt(x, TOP - 3, z).setType(Material.STONE);
            }
        }
        player.teleport(new Location(world, 1.5, TOP - 2, 1.5));
        Spot spot = plugin.spots().create(player,
                new CreateRequest(1, SpotShape.SQUARE, "lower")).spot();
        assertEquals(TOP - 1, spot.maxY(), "the spot top has to stop below the surface");
        player.teleport(new Location(world, 1.5, TOP + 2, 1.5));
        return spot;
    }

    /** MockBukkit throws for the open-water flag; OpenFish only uses it to bias a roll. */
    private static final class Hook extends FishHookMock {
        private Hook(ServerMock server) {
            super(server, UUID.randomUUID());
        }

        @Override
        public boolean isInOpenWater() {
            return false;
        }
    }

    private PlayerFishEvent biteAt(double x, double y, double z) {
        FishHookMock hook = new Hook(server);
        hook.setLocation(new Location(world, x, y, z));
        Item caught = world.dropItem(new Location(world, x, y, z), new ItemStack(Material.COD));
        return new PlayerFishEvent(player, caught, hook, EquipmentSlot.HAND,
                PlayerFishEvent.State.CAUGHT_FISH);
    }

    private void bite(PlayerFishEvent event) {
        server.getPluginManager().callEvent(event);
    }

    private boolean handled(PlayerFishEvent event) {
        return plugin.fishItems().isCustomFish(((Item) event.getCaught()).getItemStack());
    }

    private int catches() {
        PlayerStats stats = plugin.stats().get(player.getUniqueId());
        return stats == null ? 0 : stats.totalFish();
    }

    @Test
    void aBiteInTheTopWaterBlockIsAHandledCatch() throws Exception {
        floodSpot();
        PlayerFishEvent event = biteAt(1.5, TOP + 0.5, 1.5);

        bite(event);

        assertTrue(handled(event), "a bobber inside spot water must be an OpenFish catch");
        assertEquals(1, catches());
    }

    @Test
    void aSurfaceBobberAboveASpotWhoseTopIsOneCellBelowIsStillHandled() throws Exception {
        lowerTopSpot();
        // The bobber floats on the surface, one water cell above the spot's top.
        PlayerFishEvent event = biteAt(1.5, TOP + 0.9, 1.5);

        bite(event);

        assertTrue(handled(event),
                "a surface bobber one cell above the recorded top must not lose the catch");
        assertEquals(1, catches());
    }

    @Test
    void kelpBelowTheBobberIsStillAHandledCatch() throws Exception {
        floodSpot();
        world.getBlockAt(1, TOP - 1, 1).setType(Material.KELP_PLANT);
        PlayerFishEvent event = biteAt(1.5, TOP + 0.5, 1.5);

        bite(event);

        assertTrue(handled(event), "kelp below the bobber must still be an OpenFish catch");
        assertEquals(1, catches());
    }

    @Test
    void aLegendaryCatchUnlocksItsAchievementThroughTheRealEventPath() throws Exception {
        floodSpot();
        plugin.getConfig().set("fishing.legendary-chance", 1.0);
        PlayerFishEvent event = biteAt(1.5, TOP + 0.5, 1.5);

        bite(event);

        assertTrue(handled(event));
        ItemStack fish = ((Item) event.getCaught()).getItemStack();
        SpecialFish special = plugin.fishItems().special(fish);
        assertNotNull(special, "a forced legendary roll has to reach the item data");
        PlayerStats stats = plugin.stats().get(player.getUniqueId());
        assertNotNull(stats);
        assertTrue(stats.hasAchievement(special == SpecialFish.NEMO
                ? "finding-nemo" : "finding-dory"));
    }

    @Test
    void theCompactCatchKeyUsesTheLegendaryName() {
        Catch legendary = new Catch(FishSpecies.CLOWNFISH, 1, 10, SizeTier.AVERAGE,
                CatchTier.OUTSTANDING, "test", "Test Spot", 50, 0L, SpecialFish.NEMO);
        Catch ordinary = new Catch(FishSpecies.COD, 1, 10, SizeTier.AVERAGE,
                CatchTier.GOOD, "test", "Test Spot", 50, 0L);

        assertEquals("NEMO", FishingListener.fishKey(legendary));
        assertEquals("COD", FishingListener.fishKey(ordinary));
    }

    @Test
    void aBiteTwoCellsAboveTheSpotStaysVanilla() throws Exception {
        floodSpot();
        PlayerFishEvent event = biteAt(1.5, TOP + 2.1, 1.5);

        bite(event);

        assertFalse(handled(event), "a bobber that far above the water is not in the spot");
        assertEquals(Material.COD, ((Item) event.getCaught()).getItemStack().getType());
        assertEquals(0, catches());
    }

    @Test
    void aBiteOutsideTheSpotStaysVanilla() throws Exception {
        floodSpot();
        world.getBlockAt(8, TOP, 8).setType(Material.WATER);
        PlayerFishEvent event = biteAt(8.5, TOP + 0.5, 8.5);

        bite(event);

        assertFalse(handled(event), "OpenFish leaves vanilla fishing alone outside a spot");
        assertEquals(0, catches());
    }
}
