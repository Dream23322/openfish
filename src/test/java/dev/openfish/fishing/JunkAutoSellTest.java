package dev.openfish.fishing;

import dev.openfish.OpenFishPlugin;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Junk pays for itself the moment it leaves the inventory. The sweep is the
 * server-side path that does it: aged junk is removed and its coin value is
 * credited once, and the balance is written to stats.yml so a restart keeps it.
 */
class JunkAutoSellTest {
    private static final int VALUE = 42;

    private ServerMock server;
    private OpenFishPlugin plugin;
    private PlayerMock player;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(OpenFishPlugin.class);
        player = server.addPlayer("Angler");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private long lifetimeMillis() {
        return plugin.config().fishLifetimeSeconds() * 1000L;
    }

    private ItemStack junk(JunkType type, int value, long caughtAt) {
        return plugin.junkItems().create(new Junk(type, value, "Test Spot", caughtAt));
    }

    private ItemStack agedJunk() {
        return junk(JunkType.RUSTY_CAN, VALUE, System.currentTimeMillis() - lifetimeMillis() - 1_000L);
    }

    private long coins() {
        return plugin.stats().coins(player.getUniqueId());
    }

    @Test
    void agedJunkIsRemovedAndPaysCoins() {
        player.getInventory().setItem(0, agedJunk());

        FishExpiry.Sales sales = plugin.fishExpiry().sweepPlayer(player);

        assertEquals(VALUE, sales.coins());
        assertEquals(1, sales.items());
        assertNull(player.getInventory().getItem(0), "sold junk must leave the inventory");
        assertEquals(VALUE, coins());
    }

    @Test
    void freshJunkStaysUntilItAgesOut() {
        ItemStack fresh = junk(JunkType.RUSTY_CAN, VALUE, System.currentTimeMillis());
        player.getInventory().setItem(0, fresh);

        FishExpiry.Sales sales = plugin.fishExpiry().sweepPlayer(player);

        assertEquals(0, sales.coins());
        assertNotNull(player.getInventory().getItem(0));
        assertEquals(0, coins());
    }

    @Test
    void sweepingTwiceDoesNotPayTwice() {
        player.getInventory().setItem(0, agedJunk());
        plugin.fishExpiry().sweepPlayer(player);

        FishExpiry.Sales second = plugin.fishExpiry().sweepPlayer(player);

        assertEquals(0, second.coins());
        assertEquals(VALUE, coins(), "the same junk must not be sold twice");
    }

    @Test
    void sellAllEmptiesEveryJunkStackAndPaysTheTotal() {
        player.getInventory().setItem(0, junk(JunkType.RUSTY_CAN, 10, System.currentTimeMillis()));
        player.getInventory().setItem(1, junk(JunkType.SUNKEN_COIN, 25, System.currentTimeMillis()));
        player.getInventory().setItem(2, new ItemStack(Material.COD));

        int paid = plugin.fishExpiry().sellAll(player);

        assertEquals(35, paid);
        assertNull(player.getInventory().getItem(0));
        assertNull(player.getInventory().getItem(1));
        assertEquals(Material.COD, player.getInventory().getItem(2).getType());
        assertEquals(35, coins());
    }

    @Test
    void onlyJunkHasASellValue() {
        ItemStack junk = junk(JunkType.RUSTY_CAN, VALUE, System.currentTimeMillis());
        assertEquals(VALUE, plugin.fishExpiry().valueOf(junk));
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
        player.getInventory().setItem(0, agedJunk());
        plugin.fishExpiry().sweepPlayer(player);
        plugin.stats().saveNow();

        File statsFile = new File(plugin.getDataFolder(), "stats.yml");
        assertTrue(statsFile.isFile(), "stats.yml must be written");

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(statsFile);
        UUID id = player.getUniqueId();
        assertTrue(yaml.isSet("players." + id + ".coins"));
        assertEquals(VALUE, yaml.getLong("players." + id + ".coins"));

        plugin.stats().load();

        assertEquals(VALUE, coins(), "coins must survive a load from disk");
    }

    @Test
    void aSecondPlayerDoesNotShareTheBalance() {
        PlayerMock other = server.addPlayer("Other");
        player.getInventory().setItem(0, agedJunk());

        plugin.fishExpiry().sweepPlayer(player);

        assertEquals(VALUE, coins());
        assertEquals(0, plugin.stats().coins(other.getUniqueId()));
        assertFalse(plugin.stats().get(other.getUniqueId()) != null
                && plugin.stats().get(other.getUniqueId()).coins() > 0);
    }
}
