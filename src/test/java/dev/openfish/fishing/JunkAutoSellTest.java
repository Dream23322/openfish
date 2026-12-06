package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Junk pays for itself when it leaves the inventory: the sweep is the timer path
 * and the right-click sale is the manual one. The balance is written to
 * stats.yml so a restart keeps it.
 */
class JunkAutoSellTest extends PluginTestBase {
    private static final int VALUE = 42;

    private long lifetimeMillis() {
        return plugin.config().fishLifetimeSeconds() * 1000L;
    }

    private FishExpiry.Sales sweep(PlayerMock player) {
        return plugin.fishExpiry().sweepInventory(player.getInventory(),
                System.currentTimeMillis(), lifetimeMillis());
    }

    private long coins(UUID id) {
        return plugin.stats().coins(id);
    }

    @Test
    void agedJunkIsRemovedAndValuedByTheSweep() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItem(0, agedJunk());

        FishExpiry.Sales sales = sweep(player);

        assertEquals(VALUE, sales.coins());
        assertEquals(1, sales.items());
        assertNull(player.getInventory().getItem(0), "sold junk must leave the inventory");
    }

    @Test
    void freshJunkStaysUntilItAgesOut() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItem(0, junk(JunkType.RUSTY_CAN, VALUE, System.currentTimeMillis()));

        FishExpiry.Sales sales = sweep(player);

        assertEquals(0, sales.coins());
        assertNotNull(player.getInventory().getItem(0));
    }

    @Test
    void sweepingTwiceDoesNotSellTheSameJunkTwice() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItem(0, agedJunk());
        assertEquals(VALUE, sweep(player).coins());

        assertEquals(0, sweep(player).coins());
    }

    @Test
    void aRightClickSalePaysTheJunkValue() {
        PlayerMock player = server.addPlayer("Angler");
        ItemStack stack = junk(JunkType.GOLD_TOOTH, 777, System.currentTimeMillis());

        int paid = plugin.fishExpiry().sell(player, stack);

        assertEquals(777, paid);
        assertEquals(777, coins(player.getUniqueId()));
        assertEquals(0, plugin.fishExpiry().sell(player, new ItemStack(Material.COD)),
                "an ordinary fish is never sold this way");
    }

    @Test
    void aRightClickInAirSellsTheHeldJunk() {
        PlayerMock player = server.addPlayer("Angler");
        ItemStack stack = junk(JunkType.GOLD_TOOTH, 777, System.currentTimeMillis());
        player.getInventory().setItemInMainHand(stack);
        // A right-click in air is how the server reports it: no clicked block
        // and therefore useInteractedBlock() == DENY by default.
        PlayerInteractEvent event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_AIR,
                stack, null, BlockFace.SELF, EquipmentSlot.HAND);

        server.getPluginManager().callEvent(event);

        assertEquals(777, coins(player.getUniqueId()),
                "right-clicking junk in air must pay its value");
        assertTrue(player.getInventory().getItemInMainHand().getType().isAir(),
                "the sold junk must leave the hand");
    }

    @Test
    void sellAllEmptiesEveryJunkStackAndPaysTheTotal() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItem(0, junk(JunkType.RUSTY_CAN, 10, System.currentTimeMillis()));
        player.getInventory().setItem(1, junk(JunkType.SUNKEN_COIN, 25, System.currentTimeMillis()));
        player.getInventory().setItem(2, new ItemStack(Material.COD));

        int paid = plugin.fishExpiry().sellAll(player);

        assertEquals(35, paid);
        assertNull(player.getInventory().getItem(0));
        assertNull(player.getInventory().getItem(1));
        assertEquals(Material.COD, player.getInventory().getItem(2).getType());
        assertEquals(35, coins(player.getUniqueId()));
    }

    @Test
    void onlyJunkHasASellValue() {
        assertEquals(VALUE, plugin.fishExpiry().valueOf(
                junk(JunkType.RUSTY_CAN, VALUE, System.currentTimeMillis())));
        assertEquals(0, plugin.fishExpiry().valueOf(new ItemStack(Material.COD)));
        assertEquals(0, plugin.fishExpiry().valueOf(null));
    }

    @Test
    void junkCarriesItsOwnPrice() {
        ItemStack stack = junk(JunkType.GOLD_TOOTH, 777, System.currentTimeMillis());

        assertTrue(plugin.junkItems().isJunk(stack));
        assertEquals(777, plugin.junkItems().value(stack));
    }

    @Test
    void coinsAreWrittenToDiskAndReloaded() throws IOException, InvalidConfigurationException {
        PlayerMock player = server.addPlayer("Angler");
        plugin.fishExpiry().sell(player, agedJunk());
        plugin.stats().saveNow();

        File statsFile = new File(plugin.getDataFolder(), "stats.yml");
        assertTrue(statsFile.isFile(), "stats.yml must be written");

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(statsFile);
        UUID id = player.getUniqueId();
        assertTrue(yaml.isSet("players." + id + ".coins"));
        assertEquals(VALUE, yaml.getLong("players." + id + ".coins"));

        plugin.stats().load();

        assertEquals(VALUE, coins(id), "coins must survive a load from disk");
    }

    @Test
    void aSecondPlayerDoesNotShareTheBalance() {
        PlayerMock player = server.addPlayer("Angler");
        PlayerMock other = server.addPlayer("Other");

        plugin.fishExpiry().sell(player, agedJunk());

        assertEquals(VALUE, coins(player.getUniqueId()));
        assertEquals(0, coins(other.getUniqueId()));
    }
}
