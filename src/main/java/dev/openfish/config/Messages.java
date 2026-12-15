package dev.openfish.config;

import dev.openfish.OpenFishPlugin;
import dev.openfish.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Map;

public final class Messages {
    private final OpenFishPlugin plugin;

    public Messages(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    public Component prefix() {
        return component("prefix", Map.of());
    }

    public Component component(String key, Map<String, String> placeholders) {
        String raw = plugin.getConfig().getString("messages." + key);
        if (raw == null) {
            raw = "<red>Missing message: " + key;
        }
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            raw = raw.replace("<" + entry.getKey() + ">", entry.getValue() == null ? "" : entry.getValue());
        }
        return Text.parse(raw);
    }

    /** Adds the one leading prefix to a chat line. */
    public Component prefixed(Component body) {
        return prefix().append(Component.text(" ")).append(body);
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        sender.sendMessage(prefixed(component(key, placeholders)));
    }

    public void sendRaw(CommandSender sender, String miniMessage) {
        sender.sendMessage(Text.parse(miniMessage));
    }

    public void actionBar(Player player, String key, Map<String, String> placeholders) {
        player.sendActionBar(component(key, placeholders));
    }

    public Component parse(String miniMessage) {
        return Text.parse(miniMessage);
    }

    public String raw(String key) {
        return plugin.getConfig().getString("messages." + key, "");
    }

    /**
     * A message with its placeholders filled in and no MiniMessage parse, for
     * plain-text surfaces such as a quest name inside another message.
     */
    public String plain(String key, Map<String, String> placeholders) {
        String raw = raw(key);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            raw = raw.replace("<" + entry.getKey() + ">",
                    entry.getValue() == null ? "" : entry.getValue());
        }
        return raw;
    }

    public String plain(String key) {
        return plain(key, Map.of());
    }
}
