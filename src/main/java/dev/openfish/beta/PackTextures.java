package dev.openfish.beta;

import dev.openfish.beta.scene.UiTheme;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Generates the pack's UI textures with Java2D (headless-safe). The visual
 * language follows the OpenFish website: near-black deep-teal solids, sharp
 * 1px borders, thin teal-to-gold accent rules with a soft glow, and no
 * see-through surfaces behind text.
 */
final class PackTextures {
    private static final int BG = 0xFF041218;
    private static final int SURFACE = 0xFF06161D;
    private static final int SURFACE_RAISED = 0xFF07191F;
    private static final int BORDER = 0xFF214047;
    private static final int BORDER_SOFT = 0xFF1A343B;
    private static final int ACCENT = 0xFF5EEAD4;
    private static final int ACCENT_BRIGHT = 0xFF99F6E4;
    private static final int ACCENT_SOFT = 0xFFCCFBF1;
    private static final int GOLD = 0xFFF2B544;
    private static final int GOLD_SOFT = 0xFFFFD98A;
    private static final int MUTED = 0xFF8AA6AA;

    private PackTextures() {
    }

    static byte[] panel(UiTheme theme) {
        int w = 1280;
        int h = 760;
        BufferedImage img = image(w, h);
        Graphics2D g = graphics(img);
        RoundRectangle2D shape = new RoundRectangle2D.Double(1, 1, w - 2, h - 2, 6, 6);

        g.setColor(argb(BG));
        g.fill(shape);

        // Subtle teal top-left and gold bottom-right ambient washes (site backdrop).
        g.setClip(shape);
        g.setPaint(new RadialGradientPaint(new Point2D.Float(w * 0.18f, 0f), 900f,
                new float[]{0f, 1f}, new Color[]{rgba(ACCENT, 16), rgba(ACCENT, 0)}));
        g.fill(shape);
        g.setPaint(new RadialGradientPaint(new Point2D.Float(w, h), 700f,
                new float[]{0f, 1f}, new Color[]{rgba(GOLD, 10), rgba(GOLD, 0)}));
        g.fill(shape);
        g.setClip(null);

        // 1px glass border.
        g.setColor(argb(BORDER));
        g.setStroke(new BasicStroke(2f));
        g.draw(shape);

        // Signature top accent rule: teal -> gold with a faint glow (docs-shell::before).
        glowLine(g, 18, w, 8, ACCENT, 12);
        glowLine(g, 8, w, 8, ACCENT, 22);
        g.setPaint(scrollRule(w));
        g.setStroke(new BasicStroke(2.2f));
        g.drawLine(0, 8, w, 8);

        // Header hairline.
        g.setPaint(new GradientPaint(32, 0, rgba(ACCENT, 0), 360, 0, rgba(ACCENT, 42)));
        g.setStroke(new BasicStroke(1.6f));
        g.drawLine(32, 72, w / 2, 72);
        g.setPaint(new GradientPaint(w / 2f, 0, rgba(ACCENT, 42), w - 32, 0, rgba(ACCENT, 0)));
        g.drawLine(w / 2, 72, w - 32, 72);

        // Brand underline: short teal -> gold rule with glow.
        glowLine(g, 9, 176, 59, ACCENT, 12, 72);
        glowLine(g, 5, 176, 59, ACCENT, 22, 72);
        g.setPaint(new GradientPaint(72, 0, argb(ACCENT), 176, 0, argb(GOLD)));
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        g.drawLine(72, 59, 176, 59);

        g.dispose();
        return png(img);
    }

    static byte[] profile(UiTheme theme) {
        int w = 1024;
        int h = 96;
        BufferedImage img = image(w, h);
        Graphics2D g = graphics(img);
        RoundRectangle2D shape = new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 3, 6, 6);

        g.setColor(argb(SURFACE));
        g.fill(shape);
        g.setClip(shape);
        g.setPaint(new GradientPaint(0, 0, rgba(ACCENT, 16), w * 0.6f, h, rgba(ACCENT, 0)));
        g.fill(shape);
        // Left accent bar, like the active docs sidebar entry.
        g.setPaint(new GradientPaint(0, 0, argb(ACCENT), 0, h, argb(GOLD)));
        g.fill(new java.awt.Rectangle(0, 0, 5, h));
        g.setClip(null);

        g.setColor(argb(BORDER));
        g.setStroke(new BasicStroke(2.2f));
        g.draw(shape);
        g.dispose();
        return png(img);
    }

    static byte[] card(UiTheme theme, boolean hover) {
        int w = 512;
        int h = 384;
        BufferedImage img = image(w, h);
        Graphics2D g = graphics(img);
        RoundRectangle2D shape = new RoundRectangle2D.Double(5, 5, w - 10, h - 10, 10, 10);
        if (hover) {
            // Restrained teal glow then a crisp 1px accent border (landing-notice:hover).
            for (int i = 4; i >= 1; i--) {
                g.setColor(rgba(ACCENT, 10 + (4 - i) * 6));
                g.setStroke(new BasicStroke(i * 3.5f));
                g.draw(new RoundRectangle2D.Double(5, 5, w - 10, h - 10, 10, 10));
            }
            g.setColor(argb(0xFF0A2028));
            g.fill(shape);
            g.setPaint(new GradientPaint(0, 0, rgba(ACCENT, 26), w * 0.7f, h, rgba(ACCENT, 0)));
            g.fill(shape);
            g.setColor(argb(ACCENT));
            g.setStroke(new BasicStroke(2.8f));
            g.draw(shape);
        } else {
            g.setColor(argb(SURFACE));
            g.fill(shape);
            g.setPaint(new GradientPaint(0, 0, rgba(ACCENT, 14), w * 0.62f, h * 0.62f, rgba(ACCENT, 0)));
            g.fill(shape);
            g.setColor(argb(BORDER));
            g.setStroke(new BasicStroke(3f));
            g.draw(shape);
        }
        g.dispose();
        return png(img);
    }

    static byte[] row(UiTheme theme, boolean hover) {
        int w = 1024;
        int h = 56;
        BufferedImage img = image(w, h);
        Graphics2D g = graphics(img);
        RoundRectangle2D shape = new RoundRectangle2D.Double(3, 3, w - 6, h - 6, 8, 8);
        if (hover) {
            g.setColor(rgba(ACCENT, 28));
            g.setStroke(new BasicStroke(7f));
            g.draw(new RoundRectangle2D.Double(3, 3, w - 6, h - 6, 8, 8));
            g.setColor(argb(0xFF0A2028));
            g.fill(shape);
            g.setPaint(new GradientPaint(0, 0, rgba(ACCENT, 24), w * 0.7f, h, rgba(ACCENT, 0)));
            g.fill(shape);
            g.setColor(argb(ACCENT));
            g.setStroke(new BasicStroke(2.8f));
            g.draw(shape);
        } else {
            g.setColor(argb(SURFACE));
            g.fill(shape);
            g.setPaint(new GradientPaint(0, 0, rgba(ACCENT, 12), w * 0.55f, h, rgba(ACCENT, 0)));
            g.fill(shape);
            g.setColor(argb(BORDER));
            g.setStroke(new BasicStroke(2.4f));
            g.draw(shape);
        }
        g.dispose();
        return png(img);
    }

    static byte[] button(UiTheme theme, boolean hover) {
        int w = 256;
        int h = 64;
        BufferedImage img = image(w, h);
        Graphics2D g = graphics(img);
        RoundRectangle2D shape = new RoundRectangle2D.Double(4, 4, w - 8, h - 8, 8, 8);
        if (hover) {
            for (int i = 3; i >= 1; i--) {
                g.setColor(rgba(ACCENT, 12 + (3 - i) * 8));
                g.setStroke(new BasicStroke(i * 3.5f));
                g.draw(new RoundRectangle2D.Double(4, 4, w - 8, h - 8, 8, 8));
            }
            g.setColor(argb(0xFF0C2A30));
            g.fill(shape);
            g.setPaint(new GradientPaint(0, 0, rgba(ACCENT, 40), w, h, rgba(GOLD, 16)));
            g.fill(shape);
            g.setColor(argb(ACCENT));
            g.setStroke(new BasicStroke(3f));
            g.draw(shape);
        } else {
            // Site .nav-cta: teal outline over a subtle teal/gold diagonal wash.
            g.setColor(argb(0xFF071B22));
            g.fill(shape);
            g.setPaint(new GradientPaint(0, 0, rgba(ACCENT, 36), w, h, rgba(GOLD, 16)));
            g.fill(shape);
            g.setColor(argb(0xFF2B6E6B));
            g.setStroke(new BasicStroke(2.4f));
            g.draw(shape);
        }
        g.dispose();
        return png(img);
    }

    static byte[] pill(UiTheme theme) {
        int w = 512;
        int h = 64;
        BufferedImage img = image(w, h);
        Graphics2D g = graphics(img);
        RoundRectangle2D shape = new RoundRectangle2D.Double(3, 3, w - 6, h - 6, 8, 8);
        g.setColor(argb(0xFF071C22));
        g.fill(shape);
        g.setPaint(new GradientPaint(0, 0, rgba(ACCENT, 18), 0, h, rgba(ACCENT, 6)));
        g.fill(shape);
        g.setColor(rgba(ACCENT, 58));
        g.setStroke(new BasicStroke(2f));
        g.draw(shape);
        // Active underline gradient with glow, like the site nav.
        for (int i = 0; i < 3; i++) {
            g.setColor(rgba(ACCENT, 12 + i * 6));
            g.setStroke(new BasicStroke(12f - i * 3f));
            g.drawLine(74, h - 9, w - 74, h - 9);
        }
        g.setPaint(new GradientPaint(72, 0, argb(ACCENT), w - 72, 0, argb(GOLD)));
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        g.drawLine(72, h - 9, w - 72, h - 9);
        g.dispose();
        return png(img);
    }

    static byte[] slot(UiTheme theme) {
        int size = 128;
        BufferedImage img = image(size, size);
        Graphics2D g = graphics(img);
        RoundRectangle2D shape = new RoundRectangle2D.Double(4, 4, size - 8, size - 8, 8, 8);
        g.setColor(argb(0xFF04161C));
        g.fill(shape);
        g.setPaint(new GradientPaint(0, 0, rgba(ACCENT, 14), 0, size, rgba(ACCENT, 0)));
        g.fill(shape);
        g.setColor(argb(BORDER));
        g.setStroke(new BasicStroke(2.6f));
        g.draw(shape);
        g.dispose();
        return png(img);
    }

    static byte[] barTrack(UiTheme theme) {
        int w = 1024;
        int h = 32;
        BufferedImage img = image(w, h);
        Graphics2D g = graphics(img);
        RoundRectangle2D shape = new RoundRectangle2D.Double(3, 3, w - 6, h - 6, 6, 6);
        g.setColor(argb(0xFF020C10));
        g.fill(shape);
        g.setColor(argb(BORDER));
        g.setStroke(new BasicStroke(4.2f));
        g.draw(shape);
        g.setPaint(new GradientPaint(0, 6, rgba(ACCENT_SOFT, 18), 0, 14, rgba(ACCENT_SOFT, 0)));
        g.setStroke(new BasicStroke(1.4f));
        g.drawLine(12, 6, w - 12, 6);
        g.dispose();
        return png(img);
    }

    static byte[] barFill(UiTheme theme) {
        int w = 1024;
        int h = 32;
        BufferedImage img = image(w, h);
        Graphics2D g = graphics(img);
        RoundRectangle2D shape = new RoundRectangle2D.Double(1, 1, w - 2, h - 2, 6, 6);
        g.setPaint(new GradientPaint(0, 0, argb(0xFF1FB3A2), w * 0.6f, 0, argb(ACCENT)));
        g.fill(shape);
        g.setPaint(new GradientPaint(w * 0.62f, 0, rgba(GOLD, 0), w, 0, rgba(GOLD, 230)));
        g.fill(shape);
        g.setPaint(new GradientPaint(0, 2, rgba(0xFFFFFF, 80), 0, h / 2f, rgba(0xFFFFFF, 0)));
        g.fill(new RoundRectangle2D.Double(4, 3, w - 8, h / 2.4, 4, 4));
        g.dispose();
        return png(img);
    }

    static byte[] pedestal(UiTheme theme) {
        // Solid deck pad fallback (opaque, sharp).
        int size = 256;
        BufferedImage img = image(size, size);
        Graphics2D g = graphics(img);
        RoundRectangle2D shape = new RoundRectangle2D.Double(4, 4, size - 8, size - 8, 8, 8);
        g.setColor(argb(0xFF0B1E26));
        g.fill(shape);
        g.setColor(argb(ACCENT));
        g.setStroke(new BasicStroke(7f));
        g.draw(new RoundRectangle2D.Double(18, 18, size - 36, size - 36, 6, 6));
        g.dispose();
        return png(img);
    }

    static byte[] ripple(UiTheme theme) {
        int size = 256;
        BufferedImage img = image(size, size);
        Graphics2D g = graphics(img);
        for (int i = 0; i < 3; i++) {
            float inset = 14 + i * 30;
            g.setColor(rgba(ACCENT, 150 - i * 45));
            g.setStroke(new BasicStroke(8f - i * 1.5f));
            g.draw(new Ellipse2D.Double(inset, inset, size - inset * 2, size - inset * 2));
        }
        g.dispose();
        return png(img);
    }

    static byte[] bobber(UiTheme theme) {
        int size = 64;
        BufferedImage img = image(size, size);
        Graphics2D g = graphics(img);
        g.setPaint(new RadialGradientPaint(new Point2D.Float(32, 32), 30f,
                new float[]{0f, 0.55f, 1f},
                new Color[]{rgba(ACCENT, 95), rgba(ACCENT, 32), rgba(ACCENT, 0)}));
        g.fill(new Ellipse2D.Double(0, 0, size, size));
        g.setPaint(new RadialGradientPaint(new Point2D.Float(26, 24), 26f,
                new float[]{0f, 0.6f, 1f},
                new Color[]{argb(GOLD_SOFT), argb(GOLD), argb(0xFFB67B18)}));
        g.fill(new Ellipse2D.Double(13, 13, 38, 38));
        g.setColor(argb(ACCENT));
        g.setStroke(new BasicStroke(4f));
        g.draw(new Ellipse2D.Double(21, 21, 22, 22));
        g.setColor(rgba(0xFFFFFF, 210));
        g.fill(new Ellipse2D.Double(21, 17, 8, 8));
        g.dispose();
        return png(img);
    }

    static byte[] logo(UiTheme theme) {
        int size = 96;
        BufferedImage img = image(size, size);
        Graphics2D g = graphics(img);
        Path2D fish = new Path2D.Double();
        fish.moveTo(8, 48);
        fish.curveTo(24, 24, 56, 22, 76, 42);
        fish.curveTo(62, 44, 62, 52, 76, 54);
        fish.curveTo(56, 74, 24, 72, 8, 48);
        fish.closePath();
        g.setPaint(new GradientPaint(8, 20, argb(ACCENT_BRIGHT), 76, 76, argb(ACCENT)));
        g.fill(fish);
        Path2D tail = new Path2D.Double();
        tail.moveTo(10, 48);
        tail.lineTo(28, 34);
        tail.lineTo(28, 62);
        tail.closePath();
        g.setColor(argb(0xFF2DD4BF));
        g.fill(tail);
        g.setColor(argb(GOLD));
        g.fill(new Ellipse2D.Double(56, 38, 9, 9));
        g.setColor(argb(BG));
        g.fill(new Ellipse2D.Double(58, 40, 4, 4));
        g.setColor(argb(GOLD));
        g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new java.awt.geom.Arc2D.Double(6, 62, 84, 26, 200, 140, java.awt.geom.Arc2D.OPEN));
        g.dispose();
        return png(img);
    }

    static byte[] closeIcon(UiTheme theme) {
        int size = 64;
        BufferedImage img = image(size, size);
        Graphics2D g = graphics(img);
        g.setColor(argb(MUTED));
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(21, 21, 43, 43);
        g.drawLine(43, 21, 21, 43);
        g.dispose();
        return png(img);
    }

    private static void glowLine(Graphics2D g, float thickness, int endX, int y, int color, int alpha) {
        glowLine(g, thickness, endX, y, color, alpha, 0);
    }

    private static void glowLine(Graphics2D g, float thickness, int endX, int y, int color, int alpha,
                                 int startX) {
        g.setStroke(new BasicStroke(thickness, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setPaint(new LinearGradientPaint(startX, y, endX, y,
                new float[]{0f, 0.38f, 0.64f, 1f},
                new Color[]{rgba(color, Math.max(0, alpha / 2)), rgba(color, alpha),
                        rgba(GOLD, alpha), rgba(GOLD, Math.max(0, alpha / 2))},
                MultipleGradientPaint.CycleMethod.NO_CYCLE));
        g.drawLine(startX, y, endX, y);
    }

    private static java.awt.Paint scrollRule(int width) {
        return new LinearGradientPaint(0, 8, width, 8,
                new float[]{0f, 0.38f, 0.64f, 1f},
                new Color[]{rgba(ACCENT, 10), rgba(ACCENT, 190), rgba(GOLD, 150), rgba(GOLD, 8)},
                MultipleGradientPaint.CycleMethod.NO_CYCLE);
    }

    private static String modelJson(String textureId) {
        return """
                {
                  "textures": {
                    "particle": "openfish:item/ui/%1$s",
                    "tex": "openfish:item/ui/%1$s"
                  },
                  "elements": [
                    {
                      "from": [0, 0, 7.995],
                      "to": [16, 16, 8.005],
                      "faces": {
                        "north": { "texture": "#tex", "uv": [0, 0, 16, 16] },
                        "south": { "texture": "#tex", "uv": [0, 0, 16, 16] }
                      }
                    }
                  ]
                }
                """.formatted(textureId);
    }

    private static String itemJson(String modelId) {
        return """
                {
                  "model": {
                    "type": "minecraft:model",
                    "model": "openfish:ui/%s"
                  }
                }
                """.formatted(modelId);
    }

    static String modelFile(String id) {
        return "assets/openfish/models/ui/" + id + ".json";
    }

    static String itemFile(String id) {
        return "assets/openfish/items/" + id + ".json";
    }

    static String modelJsonContent(String id) {
        return modelJson(id);
    }

    static String itemJsonContent(String id) {
        return itemJson(id);
    }

    private static BufferedImage image(int w, int h) {
        return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    }

    private static Graphics2D graphics(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    private static byte[] png(BufferedImage img) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not encode beta UI texture", exception);
        }
    }

    private static Color argb(int value) {
        return new Color(value, true);
    }

    private static Color rgba(int rgb, int alpha) {
        return new Color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, alpha);
    }
}
