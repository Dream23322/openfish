package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import dev.openfish.api.CustomRodView;
import dev.openfish.spot.CreateRequest;
import dev.openfish.stats.PlayerStats;
import dev.openfish.spot.SpotShape;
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

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The listener has to read the Weight level from the player's stats and the
 * sneaking state from the player, not just pass a number to the roller. A
 * Weight 10 rod adds 50 junk-chance points while sneaking, so a 50% base chance
 * is certain.
 */
class WeightSneakCatchTest extends PluginTestBase {
    private static final int TOP = 101;

    @Test
    void sneakingWithAWeightRodTurnsAHalfJunkChanceIntoAJunkCatch() throws Exception {
        plugin.getConfig().set("fishing.junk-chance", 0.5);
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

        // Stats are the source of truth for a rod's Weight; level 20 pays for
        // the ten points a Weight 10 rod costs with the default settings.
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        stats.setXp(plugin.rods().xpForLevel(20));
        stats.setWeightLevel(10);
        int level = plugin.rods().getRodLevel(player);
        CustomRodView rod = new CustomRodView(player.getUniqueId(), stats.xp(), level,
                plugin.rods().maxLevel(),
                plugin.rods().xpForLevel(Math.min(plugin.rods().maxLevel(), level + 1)),
                "", "", 0, 0, 10, plugin.rods().enchantPointsFor(level), 10);
        player.getInventory().setItemInMainHand(plugin.rods().items().create(rod));
        player.setSneaking(true);

        FishHookMock hook = new Hook(server);
        hook.setLocation(new Location(world, 1.5, TOP + 0.5, 1.5));
        Item caught = world.dropItem(new Location(world, 1.5, TOP + 0.5, 1.5),
                new ItemStack(Material.COD));
        PlayerFishEvent event = new PlayerFishEvent(player, caught, hook,
                EquipmentSlot.HAND, PlayerFishEvent.State.CAUGHT_FISH);
        server.getPluginManager().callEvent(event);

        Item result = (Item) event.getCaught();
        assertTrue(plugin.junkItems().isJunk(result.getItemStack()),
                "a sneaking Weight 10 rod must turn a 50% junk chance into certain junk");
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
