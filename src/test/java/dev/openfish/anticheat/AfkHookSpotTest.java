package dev.openfish.anticheat;

import dev.openfish.PluginTestBase;
import dev.openfish.spot.CreateRequest;
import dev.openfish.spot.Spot;
import dev.openfish.spot.SpotShape;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.FishHook;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The AFK session and /openfish debug ask the same question the catch does: is
 * this bobber in a spot? A bobber floating one cell above the spot's recorded
 * top has to count, or an idle fisher's session is dropped after the recast
 * grace and their hook spot is reported as none.
 */
class AfkHookSpotTest extends PluginTestBase {
    private static final int TOP = 101;

    @Test
    void aSurfaceBobberIsInTheSpotWhoseTopIsOneCellBelow() throws Exception {
        PlayerMock player = server.addPlayer("Angler");
        World world = player.getWorld();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                world.getBlockAt(x, TOP - 3, z).setType(Material.STONE);
                for (int y = TOP - 2; y <= TOP; y++) {
                    world.getBlockAt(x, y, z).setType(Material.WATER);
                }
            }
        }
        player.teleport(new Location(world, 1.5, TOP - 2, 1.5));
        player.getInventory().setItemInMainHand(new ItemStack(Material.FISHING_ROD));
        Spot spot = plugin.spots().create(player,
                new CreateRequest(1, SpotShape.SQUARE, "lower")).spot();
        assertEquals(TOP - 1, spot.maxY(), "the spot top has to stop below the surface");
        player.teleport(new Location(world, 1.5, TOP + 2, 1.5));

        FishHook hook = world.spawn(new Location(world, 1.5, TOP + 0.9, 1.5), FishHook.class);
        server.getPluginManager().callEvent(new PlayerFishEvent(player, null, hook,
                EquipmentSlot.HAND, PlayerFishEvent.State.FISHING));

        AfkDetector.Status status = plugin.afk().status(player);

        assertTrue(status.session(), "the cast starts an AFK session");
        assertEquals("lower", status.hookSpot(),
                "the bobber floats on the spot even with its cell above the recorded top");
    }
}
