package dev.openfish.beta.scene;

/**
 * Colours lifted from the OpenFish website (docs/assets/style.css): deep-sea
 * teal glass, lantern-gold highlights and soft off-white text.
 */
public record UiTheme(
        String accent,
        String accentBright,
        String text,
        String muted,
        String good,
        String bad,
        String gold,
        int panelArgb,
        int borderArgb,
        int cardArgb,
        int cardBorderArgb,
        int cardHoverArgb
) {
    public static final UiTheme OPENFISH = new UiTheme(
            "#5EEAD4",
            "#99F6E4",
            "#E6F4F3",
            "#8AA6AA",
            "#6EE7B7",
            "#F87171",
            "#F2B544",
            0xF7041218,
            0xFF2A4A52,
            0xEB071A22,
            0xFF1A343B,
            0xFF5EEAD4);

    /** Heading / primary text colour from the OpenFish site. */
    public String heading() {
        return "#F2FBFA";
    }

    /** Secondary body/description text from the docs lede. */
    public String lede() {
        return "#9BB3B6";
    }

    /** Call-to-action text (site .nav-cta). */
    public String ctaText() {
        return "#D7F7F1";
    }

    public int accentArgb() {
        return hexArgb(accent, 0xFF5EEAD4);
    }

    public int goldArgb() {
        return hexArgb(gold, 0xFFF2B544);
    }

    public static int hexArgb(String value, int fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String hex = value.startsWith("#") ? value.substring(1) : value;
        try {
            return 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }
}
