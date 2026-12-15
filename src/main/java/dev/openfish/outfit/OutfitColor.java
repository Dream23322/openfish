package dev.openfish.outfit;

import org.bukkit.Color;

import java.util.ArrayList;
import java.util.List;

/**
 * The ten outfit colors. One more color unlocks at every prestige, starting
 * with brown at prestige 1. The last three are white, black and purple, so the
 * rarest colors sit at the end of the track.
 */
public enum OutfitColor {
    BROWN("Brown", 0x8B5A2B),
    GREEN("Green", 0x4F7A3A),
    BLUE("Blue", 0x3B6EA5),
    CYAN("Cyan", 0x2AA6A6),
    YELLOW("Yellow", 0xD9B44A),
    ORANGE("Orange", 0xD97A2B),
    RED("Red", 0xB33A3A),
    WHITE("White", 0xF2F2F2),
    BLACK("Black", 0x1E1E1E),
    PURPLE("Purple", 0x7A3FB3);

    private final String displayName;
    private final int rgb;

    OutfitColor(String displayName, int rgb) {
        this.displayName = displayName;
        this.rgb = rgb;
    }

    public String displayName() {
        return displayName;
    }

    public int rgb() {
        return rgb;
    }

    public String hex() {
        return String.format("#%06X", rgb);
    }

    public Color bukkitColor() {
        return Color.fromRGB(rgb);
    }

    /** Prestige that unlocks this color. Brown is prestige 1. */
    public int unlockPrestige() {
        return ordinal() + 1;
    }

    public static int unlockedCount(int prestige) {
        return Math.max(0, Math.min(values().length, prestige));
    }

    public static List<OutfitColor> unlocked(int prestige) {
        int count = unlockedCount(prestige);
        List<OutfitColor> result = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            result.add(values()[index]);
        }
        return result;
    }

    public static OutfitColor byIndex(int index) {
        int safe = Math.max(0, Math.min(values().length - 1, index));
        return values()[safe];
    }
}
