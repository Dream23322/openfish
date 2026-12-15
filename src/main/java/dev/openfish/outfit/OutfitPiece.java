package dev.openfish.outfit;

import org.bukkit.Material;

/** The four leather armor pieces that make up one fishing outfit. */
public enum OutfitPiece {
    HAT("Fishing Hat", Material.LEATHER_HELMET),
    JACKET("Fishing Jacket", Material.LEATHER_CHESTPLATE),
    WADERS("Fishing Waders", Material.LEATHER_LEGGINGS),
    BOOTS("Fishing Boots", Material.LEATHER_BOOTS);

    private final String displayName;
    private final Material material;

    OutfitPiece(String displayName, Material material) {
        this.displayName = displayName;
        this.material = material;
    }

    public String displayName() {
        return displayName;
    }

    public Material material() {
        return material;
    }
}
