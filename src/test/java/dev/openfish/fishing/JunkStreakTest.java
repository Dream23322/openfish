package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import dev.openfish.spot.CreateRequest;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The listener, not just PlayerStats, is responsible for ending a run on junk. */
class JunkStreakTest extends PluginTestBase {
    private static final int TOP = 101;

    @Test
    void aForcedJunkCatchEndsTheStreakButKeepsTheBest() throws Exception {
        plugin.getConfig().set("fishing.junk-chance", 1.0);
        PlayerMock player = server.addPlayer("Angler");
        World world = player.getWorld();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                for (int y = TOP - 1; y <= TOP; y++) {
                    world.getBlockAt(x, y, z).setType(Material.WATER);
                }
            }
        }
        player.teleport(new Location(world, 1.5, TOP + 1, 1.5));
        plugin.spots().create(player, new CreateRequest(null, SpotShape.FLOOD, "pond"));

        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        for (int index = 0; index < 5; index++) {
            plugin.stats().record(player, new Catch(FishSpecies.COD, 1, 10,
                    SizeTier.AVERAGE, CatchTier.GOOD, "test", "Test Spot", 50,
                    System.currentTimeMillis()));
        }
        assertEquals(5, stats.currentStreak());

        FishHookMock hook = new Hook(server);
        hook.setLocation(new Location(world, 1.5, TOP + 0.5, 1.5));
        Item caught = world.dropItem(new Location(world, 1.5, TOP + 0.5, 1.5),
                new ItemStack(Material.COD));
        PlayerFishEvent event = new PlayerFishEvent(player, caught, hook,
                EquipmentSlot.HAND, PlayerFishEvent.State.CAUGHT_FISH);
        server.getPluginManager().callEvent(event);

        assertTrue(plugin.junkItems().isJunk(((Item) event.getCaught()).getItemStack()));
        assertEquals(0, stats.currentStreak(), "junk has to break the run");
        assertEquals(5, stats.bestStreak(), "the best streak survives the junk catch");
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
}
