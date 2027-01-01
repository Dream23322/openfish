package dev.openfish.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Small Adventure helpers. Every component produced here has italics disabled so
 * menu items and chat lines match the flat Hypixel-style formatting. Gradient
 * and rainbow tags are flattened to the first colour so no text can render a
 * gradient, even from an edited config.
 */
public final class Text {
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    /** Opening gradient or transition tag; the first colour becomes the flat colour. */
    private static final Pattern GRADIENT_OPEN = Pattern.compile(
            "(?<!\\\\)<(?:gradient|transition):([^:>]+)(?::[^>]*)?>", Pattern.CASE_INSENSITIVE);
    /** Rainbow has no single colour, so it flattens to gold. */
    private static final Pattern RAINBOW_OPEN = Pattern.compile(
            "(?<!\\\\)<rainbow(?::[^>]*)?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern GRADIENT_CLOSE = Pattern.compile(
            "(?<!\\\\)</(?:gradient|transition|rainbow)>", Pattern.CASE_INSENSITIVE);

    private Text() {
    }

    public static Component parse(String input) {
        if (input == null) {
            return Component.empty();
        }
        try {
            return MINI.deserialize(flattenGradients(input)).decoration(TextDecoration.ITALIC, false);
        } catch (RuntimeException exception) {
            return Component.text(input).decoration(TextDecoration.ITALIC, false);
        }
    }

    /**
     * Turns a gradient, transition or rainbow tag into one flat colour tag.
     * The first gradient colour is kept; the rest of the gradient is dropped.
     */
    static String flattenGradients(String input) {
        if (input.indexOf('<') < 0) {
            return input;
        }
        String flat = GRADIENT_OPEN.matcher(input).replaceAll("<color:$1>");
        flat = RAINBOW_OPEN.matcher(flat).replaceAll("<color:gold>");
        return GRADIENT_CLOSE.matcher(flat).replaceAll("</color>");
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
