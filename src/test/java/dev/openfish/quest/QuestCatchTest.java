package dev.openfish.quest;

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

/** The fishing listener has to feed quests, not only the unit-level tracker. */
class QuestCatchTest extends PluginTestBase {
    private static final int TOP = 101;

    @Test
    void aCaughtFishAdvancesAnOpenQuest() throws Exception {
        plugin.getConfig().set("fishing.junk-chance", 0.0);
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

        // The size roll reads the held rod; a bare hand has no item meta.
        player.getInventory().setItemInMainHand(new ItemStack(Material.FISHING_ROD));
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        Quest quest = plugin.quests().active().get(0);
        assertEquals(QuestType.CATCH_FISH, quest.type());
        int before = plugin.quests().progress(stats, quest).progress();

        FishHookMock hook = new Hook(server);
        hook.setLocation(new Location(world, 1.5, TOP + 0.5, 1.5));
        Item caught = world.dropItem(new Location(world, 1.5, TOP + 0.5, 1.5),
                new ItemStack(Material.COD));
        PlayerFishEvent event = new PlayerFishEvent(player, caught, hook,
                EquipmentSlot.HAND, PlayerFishEvent.State.CAUGHT_FISH);
        server.getPluginManager().callEvent(event);

        assertEquals(before + 1, plugin.quests().progress(stats, quest).progress(),
                "a fish caught through the listener has to count toward the quest");
        assertEquals(1, stats.totalFish());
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
