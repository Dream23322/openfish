package dev.openfish.outfit;

import org.bukkit.Material;
import org.bukkit.inventory.meta.trim.TrimMaterial;

import java.util.Locale;

/**
 * Armor trim materials sold in the outfit store. A material is chosen
 * separately from the trim pattern, and each one costs 600 coins.
 */
public enum OutfitMaterial {
    COPPER("Copper", TrimMaterial.COPPER, Material.COPPER_INGOT),
    IRON("Iron", TrimMaterial.IRON, Material.IRON_INGOT),
    GOLD("Gold", TrimMaterial.GOLD, Material.GOLD_INGOT),
    LAPIS("Lapis", TrimMaterial.LAPIS, Material.LAPIS_LAZULI),
    REDSTONE("Redstone", TrimMaterial.REDSTONE, Material.REDSTONE),
    EMERALD("Emerald", TrimMaterial.EMERALD, Material.EMERALD),
    DIAMOND("Diamond", TrimMaterial.DIAMOND, Material.DIAMOND),
    NETHERITE("Netherite", TrimMaterial.NETHERITE, Material.NETHERITE_INGOT),
    QUARTZ("Quartz", TrimMaterial.QUARTZ, Material.QUARTZ),
    AMETHYST("Amethyst", TrimMaterial.AMETHYST, Material.AMETHYST_SHARD),
    RESIN("Resin", TrimMaterial.RESIN, Material.RESIN_BRICK);

    private static final long PRICE = 600L;

    private final String displayName;
    private final TrimMaterial trimMaterial;
    private final Material icon;

    OutfitMaterial(String displayName, TrimMaterial trimMaterial, Material icon) {
        this.displayName = displayName;
        this.trimMaterial = trimMaterial;
        this.icon = icon;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String displayName() {
        return displayName;
    }

    public TrimMaterial trimMaterial() {
        return trimMaterial;
    }

    public Material icon() {
        return icon;
    }

    public long price() {
        return PRICE;
    }

    public static OutfitMaterial byId(String id) {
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
