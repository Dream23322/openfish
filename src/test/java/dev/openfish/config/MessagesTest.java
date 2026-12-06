package dev.openfish.config;

import dev.openfish.PluginTestBase;
import org.bukkit.ChatColor;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Messages#send} adds the prefix exactly once, so a configured line can
 * never show OPENFISH twice.
 */
class MessagesTest extends PluginTestBase {
    private String send(String template) {
        PlayerMock player = server.addPlayer();
        plugin.getConfig().set("messages.test-line", template);

        plugin.messages().send(player, "test-line", Map.of("player", "Alex"));

        String message = player.nextMessage();
        assertNotNull(message, "the send helper must deliver the message");
        return ChatColor.stripColor(message);
    }

    @Test
    void aMessageIsSentWithOneLeadingPrefix() {
        String text = send("hello <player>");

        assertEquals(1, occurrences(text, "OPENFISH"), text);
        assertTrue(text.contains("OPENFISH » hello Alex"), text);
    }

    private static int occurrences(String text, String needle) {
        int count = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + needle.length())) {
            count++;
        }
        return count;
    }
}
