package dev.openfish.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;

import java.util.ArrayList;
import java.util.List;

/**
 * Small Adventure helpers. Every component produced here has italics disabled so
 * menu items and chat lines match the flat Hypixel-style formatting.
 */
public final class Text {
    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private Text() {
    }

    public static Component parse(String input) {
        if (input == null) {
            return Component.empty();
        }
        try {
            return MINI.deserialize(input).decoration(TextDecoration.ITALIC, false);
        } catch (RuntimeException exception) {
            return Component.text(input).decoration(TextDecoration.ITALIC, false);
        }
    }

    public static List<Component> lore(String... lines) {
        List<Component> result = new ArrayList<>(lines.length);
        for (String line : lines) {
            result.add(parse(line));
        }
        return result;
    }

    public static List<Component> lore(List<String> lines) {
        List<Component> result = new ArrayList<>(lines.size());
        for (String line : lines) {
            result.add(parse(line));
        }
        return result;
    }

    public static Component empty() {
        return Component.empty();
    }
}
