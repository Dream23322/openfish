package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A dropped OpenFish fish must disappear: it is one player's recorded catch, and
 * leaving it on the ground would let another player pick it up.
 */
class DroppedFishTest extends PluginTestBase {
    private ItemStack fish() {
        Catch caught = new CatchRoller(plugin.config()).roll(null, false, false, null);
        return plugin.fishItems().create(caught);
    }

    @Test
    void aDroppedFishDisappears() {
        PlayerMock player = server.addPlayer("Angler");
        Item drop = player.getWorld().dropItem(player.getLocation(), fish());
        PlayerDropItemEvent event = new PlayerDropItemEvent(player, drop);

        server.getPluginManager().callEvent(event);

        assertTrue(event.isCancelled(), "dropping a fish must be cancelled");
        assertFalse(drop.isValid(), "the dropped fish must be removed");
    }

    @Test
    void droppingAnotherItemIsLeftAlone() {
        PlayerMock player = server.addPlayer("Angler");
        Item drop = player.getWorld().dropItem(player.getLocation(), new ItemStack(Material.DIRT));
        PlayerDropItemEvent event = new PlayerDropItemEvent(player, drop);

        server.getPluginManager().callEvent(event);

        assertFalse(event.isCancelled());
        assertTrue(drop.isValid());
    }
}