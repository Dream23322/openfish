package dev.openfish.quest;

import dev.openfish.PluginTestBase;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The player-facing command has to answer through the registered tree. */
class QuestCommandTest extends PluginTestBase {
    @Test
    void theQuestsCommandAnswersAPlayer() {
        PlayerMock player = server.addPlayer("Quester");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());

        assertTrue(Bukkit.dispatchCommand(player, "openfish quests"),
                "the quests command has to be registered");
        var answer = player.nextComponentMessage();
        assertNotNull(answer, "the command has to answer the player");
        assertTrue(PlainTextComponentSerializer.plainText().serialize(answer)
                        .contains("Fishing Quests"),
                "the answer has to be the quest header, saw "
                        + PlainTextComponentSerializer.plainText().serialize(answer));
    }
}
