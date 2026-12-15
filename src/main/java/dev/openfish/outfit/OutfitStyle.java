package dev.openfish.outfit;

import java.util.Locale;

/**
 * Outfit styles sold in the outfit store. The style changes the name and lore
 * of every piece; the color and trim are chosen separately in the editor.
 */
public enum OutfitStyle {
    CLASSIC("Classic", 0),
    RAIN("Rain", 1_500),
    CAPTAIN("Captain", 2_500),
    ABYSSAL("Abyssal", 5_000);

    private final String displayName;
    private final long price;

    OutfitStyle(String displayName, long price) {
        this.displayName = displayName;
        this.price = price;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String displayName() {
        return displayName;
    }

    public long price() {
        return price;
    }

    public static OutfitStyle byId(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            return valueOf(id.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
