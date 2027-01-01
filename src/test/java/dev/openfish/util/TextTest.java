package dev.openfish.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Rendered text is flat: gradient, transition and rainbow tags keep one colour. */
class TextTest {
    @Test
    void gradientTextKeepsOnlyItsFirstColour() {
        String flat = Text.flattenGradients(
                "<gradient:#ff0000:#00ff00><bold>Hello</bold></gradient>");

        assertEquals("<color:#ff0000><bold>Hello</bold></color>", flat);
        Component parsed = Text.parse("<gradient:#ff0000:#00ff00><bold>Hello</bold></gradient>");
        Component text = firstText(parsed);
        assertEquals(TextColor.color(0xFF0000), text.color());
        assertEquals(TextDecoration.State.TRUE, text.decoration(TextDecoration.BOLD));
        assertEquals(TextDecoration.State.FALSE, parsed.decoration(TextDecoration.ITALIC));
    }

    @Test
    void transitionAndRainbowFlattenToSingleNamedColours() {
        assertEquals("<color:red>Warm</color>",
                Text.flattenGradients("<transition:red:blue>Warm</transition>"));
        assertEquals("<color:blue>Cool</color>",
                Text.flattenGradients("<GRADIENT:blue:red>Cool</GRADIENT>"));
        assertEquals("<color:gold>Shine</color>",
                Text.flattenGradients("<rainbow>Shine</rainbow>"));

        Component rainbow = Text.parse("<rainbow>Shine</rainbow>");
        assertEquals(NamedTextColor.GOLD, firstText(rainbow).color());
    }

    /** MiniMessage may return the styled text directly or wrap it in children. */
    private static Component firstText(Component component) {
        PlainTextComponentSerializer plain = PlainTextComponentSerializer.plainText();
        if (!plain.serialize(component).isEmpty()) {
            return component;
        }
        for (Component child : component.children()) {
            Component found = firstText(child);
            if (!plain.serialize(found).isEmpty()) {
                return found;
            }
        }
        return Component.empty();
    }
}
