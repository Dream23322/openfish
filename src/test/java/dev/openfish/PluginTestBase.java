package dev.openfish;

import dev.openfish.fishing.Junk;
import dev.openfish.fishing.JunkType;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

/**
 * Boots the real plugin on a MockBukkit server for every test.
 *
 * <p>MockBukkit needs to subclass a plugin to give it a data folder and a
 * logger, which is why {@link OpenFishPlugin} is not final. Every subclass gets
 * a running plugin, a server to add players and worlds to, and a guaranteed
 * shutdown so one failing test cannot leave the static mock behind.</p>
 */
public abstract class PluginTestBase {
    protected ServerMock server;
    protected OpenFishPlugin plugin;

    @BeforeEach
    void bootOpenFish() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(OpenFishPlugin.class);
    }

    @AfterEach
    void stopOpenFish() {
        MockBukkit.unmock();
    }

    /** One piece of junk with an explicit price and catch time. */
    protected ItemStack junk(JunkType type, int value, long caughtAt) {
        return plugin.junkItems().create(new Junk(type, value, "Test Spot", caughtAt));
    }

    /** Junk that has been in the inventory for longer than a catch lives. */
    protected ItemStack agedJunk() {
        long lifetime = plugin.config().fishLifetimeSeconds() * 1000L;
        return junk(JunkType.RUSTY_CAN, 42, System.currentTimeMillis() - lifetime - 1_000L);
    }
}
