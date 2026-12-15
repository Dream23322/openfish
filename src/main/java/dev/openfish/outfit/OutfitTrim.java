package dev.openfish.outfit;

import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;

import java.util.Locale;

/**
 * Trims sold in the outfit store. Each trim pairs a vanilla armor trim pattern
 * with a material, so the same pattern can look different from another trim.
 */
public enum OutfitTrim {
    COAST("Coast", TrimPattern.COAST, TrimMaterial.COPPER, 500),
    TIDE("Tide", TrimPattern.TIDE, TrimMaterial.LAPIS, 750),
    WARD("Ward", TrimPattern.WARD, TrimMaterial.IRON, 1_000),
    RIB("Rib", TrimPattern.RIB, TrimMaterial.REDSTONE, 1_250),
    SNOUT("Snout", TrimPattern.SNOUT, TrimMaterial.GOLD, 1_500),
    EYE("Eye", TrimPattern.EYE, TrimMaterial.EMERALD, 1_750),
    SPIRE("Spire", TrimPattern.SPIRE, TrimMaterial.AMETHYST, 2_000),
    WAYFINDER("Wayfinder", TrimPattern.WAYFINDER, TrimMaterial.QUARTZ, 2_250),
    SHAPER("Shaper", TrimPattern.SHAPER, TrimMaterial.DIAMOND, 2_500),
    FLOW("Flow", TrimPattern.FLOW, TrimMaterial.RESIN, 2_750),
    SILENCE("Silence", TrimPattern.SILENCE, TrimMaterial.NETHERITE, 3_000),
    BOLT("Bolt", TrimPattern.BOLT, TrimMaterial.COPPER, 1_500);

    private final String displayName;
    private final TrimPattern pattern;
    private final TrimMaterial material;
    private final long price;

    OutfitTrim(String displayName, TrimPattern pattern, TrimMaterial material, long price) {
        this.displayName = displayName;
        this.pattern = pattern;
        this.material = material;
        this.price = price;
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

    public TrimMaterial material() {
        return material;
    }

    public long price() {
        return price;
    }

    public ArmorTrim armorTrim() {
        return new ArmorTrim(material, pattern);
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
