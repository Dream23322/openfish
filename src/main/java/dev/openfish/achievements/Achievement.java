package dev.openfish.achievements;

import dev.openfish.fishing.Bait;
import dev.openfish.fishing.FishSpecies;
import org.bukkit.Material;

/** Every persistent achievement, its menu icon and its progress target. */
public enum Achievement {
    FIRST_CATCH("first-catch", "First Catch",
            "Catch your first fish.", Material.COD, 1),
    TEN_FISH("ten-fish", "Getting Started",
            "Catch 10 fish.", Material.TROPICAL_FISH, 10),
    HUNDRED_FISH("hundred-fish", "Century",
            "Catch 100 fish.", Material.SALMON, 100),
    THOUSAND_FISH("thousand-fish", "Legend of the Lake",
            "Catch 1,000 fish.", Material.PUFFERFISH, 1000),
    TROPHY_CATCH("trophy-catch", "Trophy Hunter",
            "Catch a Trophy-sized fish.", Material.GOLDEN_HELMET, 1),
    STREAK_10("streak-10", "On a Roll",
            "Reach a 10-catch streak.", Material.BLAZE_POWDER, 10),
    ROD_LEVEL_10("rod-level-10", "Rod Master",
            "Reach custom rod level 10.", Material.FISHING_ROD, 10),
    ROD_LEVEL_100("rod-level-100", "Century Angler",
            "Reach custom rod level 100 and open the abyssal depths.", Material.FISHING_ROD, 100),
    BAIT_MASTER("bait-master", "Bait Master",
            "Fully upgrade your bait.", Material.SLIME_BALL, Bait.MAX_LEVEL),
    ABYSSAL_CATCH("abyssal-catch", "Into the Abyss",
            "Catch a fish from the abyssal tiers (tier 11 or higher).",
            Material.PRISMARINE_SHARD, 1),
    ABYSSAL_MASTER("abyssal-master", "Lord of the Abyss",
            "Discover every abyssal species.", Material.HEART_OF_THE_SEA,
            FishSpecies.abyssalCount()),
    COLLECTION_25("collection-25", "Naturalist",
            "Discover 25 different species.", Material.BOOK, 25),
    COLLECTION_ALL("collection-all", "Complete the Log",
            "Discover all " + FishSpecies.values().length + " species.",
            Material.ENCHANTED_BOOK, FishSpecies.values().length),
    FINDING_NEMO("finding-nemo", "Finding Nemo",
            "Find the legendary Nemo.", Material.TROPICAL_FISH, 1),
    FINDING_DORY("finding-dory", "Finding Dory",
            "Find the legendary Dory.", Material.LAPIS_LAZULI, 1);

    private final String id;
    private final String displayName;
    private final String description;
    private final Material icon;
    private final int target;

    Achievement(String id, String displayName, String description, Material icon, int target) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.icon = icon;
        this.target = Math.max(1, target);
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    public Material icon() {
        return icon;
    }

    public int target() {
        return target;
    }
}
