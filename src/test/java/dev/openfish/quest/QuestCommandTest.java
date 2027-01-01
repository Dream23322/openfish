package dev.openfish.quest;

import dev.openfish.PluginTestBase;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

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

    @Test
    void theQuestsCommandShowsLevelScaledTargetsAndRewards() {
        plugin.getConfig().set("quests.daily-count", 1);
        plugin.getConfig().set("quests.weekly-count", 0);
        PlayerMock player = server.addPlayer("ScaledQuester");
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        stats.setXp(plugin.rods().xpForLevel(10));

        assertTrue(Bukkit.dispatchCommand(player, "openfish quests"));
        List<String> lines = new ArrayList<>();
        var message = player.nextComponentMessage();
        while (message != null) {
            lines.add(PlainTextComponentSerializer.plainText().serialize(message));
            message = player.nextComponentMessage();
        }
        String answer = String.join("\n", lines);
        Quest quest = plugin.quests().active().get(0);
        int target = plugin.quests().target(quest, stats);
        assertTrue(target > quest.target());
        assertTrue(answer.contains(plugin.quests().description(quest, stats)), answer);
        assertTrue(answer.contains("0/" + target), answer);
        assertTrue(answer.contains(Fmt.coins(plugin.quests().rewardCoins(quest, stats))), answer);
        assertTrue(answer.contains(Fmt.number(plugin.quests().rewardXp(quest, stats))), answer);
    }
}
