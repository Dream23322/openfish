package dev.openfish.beta;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.text.BreakIterator;

/**
 * Measures text with the bundled Inter face so centred/left/right TextDisplay
 * lines line up on the canvas. TextDisplay centres every single line around
 * the entity origin, so callers need the string width to place the origin.
 */
public final class TextMetrics {
    private static final Font FONT = loadFont();
    private static final BufferedImage IMAGE = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
    private static final Graphics2D GRAPHICS = IMAGE.createGraphics();
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    /** Height of the uppercase H outline at the reference font size. */
    private static final double CAP_HEIGHT_AT_1000 = measureCapHeight();
    /** Inter's own space advance at the reference size (Minecraft widens it to 14.5/40em). */
    private static final double SPACE_AT_1000 = 260.0;
    private static final double MINECRAFT_SPACE_AT_1000 =
            (14.5 / 40.0) * (1000.0 / 0.727);

    private TextMetrics() {
    }

    private static Font loadFont() {
        try (InputStream in = TextMetrics.class.getResourceAsStream(
                "/beta-ui-pack/assets/openfish/font/inter.ttf")) {
            if (in == null) {
                return null;
            }
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception exception) {
            return null;
        }
    }

    private static double measureCapHeight() {
        if (FONT == null) {
            return 727.0;
        }
        Font reference = FONT.deriveFont(1000f);
        return reference.createGlyphVector(FRC, "H").getOutline().getBounds2D().getHeight();
    }

    /** Approximate rendered width in canvas pixels for a line at {@code heightPx} cap height. */
    public static double width(String text, double heightPx, boolean bold) {
        String plain = plain(text);
        if (plain == null || plain.isEmpty()) {
            return 0;
        }
        if (FONT == null) {
            return plain.length() * heightPx * 0.62 + (bold ? plain.length() * heightPx * 0.035 : 0);
        }
        Font reference = FONT.deriveFont(1000f);
        double width1000 = reference.createGlyphVector(FRC, plain).getLogicalBounds().getWidth();
        int spaces = 0;
        for (int i = 0; i < plain.length(); i++) {
            if (plain.charAt(i) == ' ') {
                spaces++;
            }
        }
        width1000 += spaces * (MINECRAFT_SPACE_AT_1000 - SPACE_AT_1000);
        double width = width1000 * heightPx / CAP_HEIGHT_AT_1000;
        if (bold) {
            // Minecraft renders bold by double-stamping each glyph one pixel apart.
            width += plain.length() * heightPx * 0.034;
        }
        return width;
    }

    /** Width of plain text (no MiniMessage parsing) at the given cap height. */
    public static double plainWidth(String plain, double heightPx, boolean bold) {
        if (plain == null || plain.isEmpty()) {
            return 0;
        }
        if (FONT == null) {
            return plain.length() * heightPx * 0.62;
        }
        Font reference = FONT.deriveFont(1000f);
        double width1000 = reference.createGlyphVector(FRC, plain).getLogicalBounds().getWidth();
        width1000 += plain.chars().filter(c -> c == ' ').count()
                * (MINECRAFT_SPACE_AT_1000 - SPACE_AT_1000);
        double width = width1000 * heightPx / CAP_HEIGHT_AT_1000;
        if (bold) {
            width += plain.length() * heightPx * 0.034;
        }
        return width;
    }

    /** Strips MiniMessage formatting to the visible text used for measuring. */
    public static String plain(String miniText) {
        if (miniText == null) {
            return "";
        }
        try {
            return plainComponent(dev.openfish.util.Text.parse(miniText));
        } catch (RuntimeException exception) {
            return miniText.replaceAll("<[^>]+>", "");
        }
    }

    private static String plainComponent(net.kyori.adventure.text.Component component) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(component);
    }

    /** Scales a font size down so the line fits within maxWidth. */
    public static double fittedHeight(String text, double heightPx, double maxWidth, boolean bold) {
        if (maxWidth <= 0) {
            return heightPx;
        }
        double width = width(text, heightPx, bold);
        if (width <= maxWidth) {
            return heightPx;
        }
        return Math.max(7.0, heightPx * maxWidth / width);
    }

    static String wrapPreview(String text, int maxChars) {
        if (text == null || text.length() <= maxChars) {
            return text;
        }
        BreakIterator iterator = BreakIterator.getWordInstance();
        iterator.setText(text);
        int end = iterator.preceding(maxChars);
        return end <= 0 ? text.substring(0, maxChars) : text.substring(0, end);
    }
}
