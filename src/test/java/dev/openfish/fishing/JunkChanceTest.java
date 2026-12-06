package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The sneak bonus is added to fishing.junk-chance before the roll, so a zero
 * base chance plus a full bonus always rolls junk and no bonus stays dry.
 */
class JunkChanceTest extends PluginTestBase {
    @Test
    void aSneakBonusCanTurnAZeroJunkChanceIntoAJunkCatch() {
        plugin.getConfig().set("fishing.junk-chance", 0.0);
        CatchRoller roller = new CatchRoller(plugin.config());

        assertNull(roller.rollJunk(null, 1.0), "zero base chance without a bonus stays a fish");
        assertNotNull(roller.rollJunk(null, 1.0, 1.0), "a full bonus has to force junk");
    }
}
