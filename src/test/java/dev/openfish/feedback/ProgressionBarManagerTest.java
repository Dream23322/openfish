package dev.openfish.feedback;

import dev.openfish.PluginTestBase;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The client-facing half of the HUD, exercised on MockBukkit's boss bars. */
class ProgressionBarManagerTest extends PluginTestBase {
    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        plugin.rods().giveCustomRod(player);
        return player;
    }

    private String name(PlayerMock player) {
        BossBar bar = player.getBossBars().iterator().next();
        return PlainTextComponentSerializer.plainText().serialize(bar.name());
    }

    @Test
    void oneBarPerPlayerAndHideAllRemovesIt() {
        PlayerMock player = angler();

        plugin.progressionBars().update(player);
        plugin.progressionBars().update(player);

        assertEquals(1, player.getBossBars().size(), "the HUD must never stack bars");
        assertTrue(name(player).contains("FISHING"));
        plugin.progressionBars().hideAll();
        assertTrue(player.getBossBars().isEmpty(), "disable/reload has to remove the client bar");
    }

    @Test
    void aRankUpFlashesTheNewRank() {
        PlayerMock player = angler();

        plugin.progressionBars().levelUp(player, 5, 6);

        assertEquals(1, player.getBossBars().size());
        assertTrue(name(player).contains("Angler"), name(player));
        assertTrue(name(player).contains("LEVEL 6"), name(player));
    }

    @Test
    void theConfiguredTimeoutHidesAnIdleBar() {
        PlayerMock player = angler();
        plugin.getConfig().set("feedback.boss-bar-seconds", 1);

        plugin.progressionBars().update(player);
        assertFalse(player.getBossBars().isEmpty());
        server.getScheduler().performTicks(21);

        assertTrue(player.getBossBars().isEmpty(), "the default HUD must auto-hide");
    }

    @Test
    void aLevelUpFlashDoesNotExtendTheConfiguredHideDeadline() {
        PlayerMock player = angler();
        plugin.progressionBars().update(player);
        plugin.progressionBars().levelUp(player, 5, 6);

        server.getScheduler().performTicks(61);
        assertFalse(player.getBossBars().isEmpty(), "the flash is still visible at three seconds");
        server.getScheduler().performTicks(100);

        assertTrue(player.getBossBars().isEmpty(),
                "the bar has to hide at eight seconds, not eleven");
    }

    @Test
    void hideRemovesOnlyThatPlayersBar() {
        PlayerMock player = angler();
        PlayerMock other = angler();
        plugin.progressionBars().update(player);
        plugin.progressionBars().update(other);

        plugin.progressionBars().hide(player);

        assertTrue(player.getBossBars().isEmpty());
        assertFalse(other.getBossBars().isEmpty());
    }
}
