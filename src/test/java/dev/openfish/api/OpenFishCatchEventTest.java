package dev.openfish.api;

import dev.openfish.PluginTestBase;
import dev.openfish.api.event.OpenFishCatchEvent;
import dev.openfish.spot.CreateRequest;
import dev.openfish.spot.SpotShape;
import dev.openfish.stats.PlayerStats;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.FishHookMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The public catch event exposes the roll and can veto a catch. */
class OpenFishCatchEventTest extends PluginTestBase {
    private static final int TOP = 101;
    private PlayerMock player;
    private World world;

    private void buildSpot() throws Exception {
        player = server.addPlayer("Angler");
        world = player.getWorld();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                for (int y = TOP - 1; y <= TOP; y++) {
                    world.getBlockAt(x, y, z).setType(Material.WATER);
                }
            }
        }
        player.getInventory().setItemInMainHand(new ItemStack(Material.FISHING_ROD));
        player.teleport(new Location(world, 1.5, TOP + 1, 1.5));
        plugin.getConfig().set("fishing.junk-chance", 0.0);
        plugin.spots().create(player, new CreateRequest(null, SpotShape.FLOOD, "pond"));
    }

    private static final class Hook extends FishHookMock {
        private Hook(ServerMock server) {
            super(server, UUID.randomUUID());
        }

        @Override
        public boolean isInOpenWater() {
            return false;
        }
    }

    private PlayerFishEvent bite() {
        FishHookMock hook = new Hook(server);
        hook.setLocation(new Location(world, 1.5, TOP + 0.5, 1.5));
        Item caught = world.dropItem(new Location(world, 1.5, TOP + 0.5, 1.5),
                new ItemStack(Material.COD));
        return new PlayerFishEvent(player, caught, hook, EquipmentSlot.HAND,
                PlayerFishEvent.State.CAUGHT_FISH);
    }

    @Test
    void aCatchEventCarriesTheRolledDetails() throws Exception {
        buildSpot();
        AtomicReference<OpenFishCatchEvent> seen = new AtomicReference<>();
        server.getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onCatch(OpenFishCatchEvent event) {
                seen.set(event);
            }
        }, plugin);

        server.getPluginManager().callEvent(bite());

        OpenFishCatchEvent event = seen.get();
        assertNotNull(event, "the catch event has to fire");
        assertEquals(player, event.getPlayer());
        assertFalse(event.getSpeciesKey().isBlank());
        assertFalse(event.getSpeciesName().isBlank());
        assertTrue(event.getWeightKg() > 0);
        assertTrue(event.getLengthCm() > 0);
        assertEquals("pond", event.getSpotName());
        assertTrue(event.getFishTier() >= 1 && event.getFishTier() <= 15);
        assertFalse(event.getSizeTier().isBlank());
        assertFalse(event.getCatchTier().isBlank());
        assertFalse(event.isMultiHook());
    }

    @Test
    void cancellingTheCatchEventDiscardsTheCatch() throws Exception {
        buildSpot();
        server.getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onCatch(OpenFishCatchEvent event) {
                event.setCancelled(true);
            }
        }, plugin);

        PlayerFishEvent event = bite();
        Item item = (Item) event.getCaught();
        server.getPluginManager().callEvent(event);

        assertTrue(event.isCancelled(), "the vanilla catch must be cancelled too");
        assertFalse(item.isValid(), "the caught item has to be removed");
        PlayerStats stats = plugin.stats().get(player.getUniqueId());
        assertEquals(0, stats == null ? 0 : stats.totalFish(),
                "a cancelled catch must not be recorded");
    }

    @Test
    void theEventMarksMultiHookCatches() {
        PlayerMock angler = server.addPlayer("Multi");
        OpenFishCatchEvent event = new OpenFishCatchEvent(
                angler, "COD", "Cod", 2.0, 30.0, "spot-1", "pond", 1,
                "AVERAGE", "GOOD", false, true);

        assertTrue(event.isMultiHook());
    }
}
