package dev.openfish.anticheat;

import dev.openfish.PluginTestBase;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Two AFK kicks in a row earn the configured AFK punishment. */
class AfkPunishTest extends PluginTestBase {
    @Test
    void theSecondKickRunsTheAfkPunishCommand() {
        PlayerMock player = server.addPlayer();
        List<String> runs = new ArrayList<>();
        server.getCommandMap().register("openfish", new RecordingCommand("openfish-test-afk", runs));
        plugin.getConfig().set("anticheat.punishments", true);
        plugin.getConfig().set("anticheat.afk-punish-command",
                "openfish-test-afk %player% 10m Automated Fishing");
        AfkDetector detector = new AfkDetector(plugin);

        detector.recordKick(player);
        assertTrue(runs.isEmpty(), "one AFK kick is not enough");
        assertEquals(1, detector.kicks(player.getUniqueId()));

        detector.recordKick(player);
        assertEquals(List.of(player.getName() + " 10m Automated Fishing"), runs);
        assertEquals(0, detector.kicks(player.getUniqueId()),
                "the kick counter resets after the punishment");
    }
}
