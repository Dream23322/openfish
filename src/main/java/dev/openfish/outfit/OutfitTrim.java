package dev.openfish.outfit;

import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimPattern;

import java.util.Locale;

/**
 * Trim patterns sold in the outfit store. A pattern is worn with a separate
 * trim material, and each pattern costs 600 coins.
 */
public enum OutfitTrim {
    COAST("Coast", TrimPattern.COAST, OutfitMaterial.COPPER),
    TIDE("Tide", TrimPattern.TIDE, OutfitMaterial.LAPIS),
    WARD("Ward", TrimPattern.WARD, OutfitMaterial.IRON),
    RIB("Rib", TrimPattern.RIB, OutfitMaterial.REDSTONE),
    SNOUT("Snout", TrimPattern.SNOUT, OutfitMaterial.GOLD),
    EYE("Eye", TrimPattern.EYE, OutfitMaterial.EMERALD),
    SPIRE("Spire", TrimPattern.SPIRE, OutfitMaterial.AMETHYST),
    WAYFINDER("Wayfinder", TrimPattern.WAYFINDER, OutfitMaterial.QUARTZ),
    SHAPER("Shaper", TrimPattern.SHAPER, OutfitMaterial.DIAMOND),
    FLOW("Flow", TrimPattern.FLOW, OutfitMaterial.RESIN),
    SILENCE("Silence", TrimPattern.SILENCE, OutfitMaterial.NETHERITE),
    BOLT("Bolt", TrimPattern.BOLT, OutfitMaterial.COPPER);

    private static final long PRICE = 600L;

    private final String displayName;
    private final TrimPattern pattern;
    private final OutfitMaterial legacyMaterial;

    OutfitTrim(String displayName, TrimPattern pattern, OutfitMaterial legacyMaterial) {
        this.displayName = displayName;
        this.pattern = pattern;
        this.legacyMaterial = legacyMaterial;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String displayName() {
        return displayName;
    }

    public TrimPattern pattern() {
        return pattern;
    }

    public long price() {
        return PRICE;
    }

    public ArmorTrim armorTrim(OutfitMaterial material) {
        return new ArmorTrim(material.trimMaterial(), pattern);
    }

    /**
     * Material this pattern used to include before patterns and materials
     * became separate purchases. Used only to keep the value of old saves.
     */
    public OutfitMaterial legacyMaterial() {
        return legacyMaterial;
    }

    public static OutfitTrim byId(String id) {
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
