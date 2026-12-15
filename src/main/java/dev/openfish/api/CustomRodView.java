package dev.openfish.api;

import java.util.UUID;

/**
 * Immutable snapshot of one player's custom fishing rod.
 *
 * <p>Values are copied from the player's stored record at the moment
 * {@link OpenFishApi#getCustomRod(java.util.UUID)} is called. The snapshot does
 * not follow later changes and does not include the item in the player's
 * inventory; use {@link OpenFishApi#hasCustomRod(org.bukkit.entity.Player)} or
 * {@link OpenFishApi#canUseRod(org.bukkit.entity.Player, org.bukkit.inventory.ItemStack)}
 * for inventory checks.</p>
 *
 * <p>Two levels appear in rod gameplay. {@link #level()} is the level being
 * displayed (usually the stored-XP level), while the enchant-point pool is
 * always calculated from the stored XP that {@code addRodEnchant} uses. They
 * differ only when an external plugin owns item progression with
 * {@code rods.auto-upgrade: false}.</p>
 *
 * <p>Prestige bonuses are already included in {@link #enchantPoints()}: each
 * completed prestige adds bonus points to the pool and raises the effective
 * enchant level cap.</p>
 *
 * @param owner              the UUID of the player who owns the rod
 * @param xp                 stored fishing XP
 * @param level              displayed rod level, at least {@code 1}
 * @param maxLevel           configured maximum rod level
 * @param xpForNextLevel     total stored XP required to reach the next level
 *                           (not the remaining amount); equals the max-level
 *                           threshold when the rod is already maxed
 * @param customName         saved rod name, or an empty string when none is set
 * @param customLore         saved rod lore, or an empty string when none is set
 * @param lureLevel          stored Lure level, at least {@code 0}
 * @param luckLevel          stored Luck of the Sea level, at least {@code 0}
 * @param weightLevel        stored OpenFish Weight level, at least {@code 0}
 * @param enchantPoints      enchant points granted by the stored-XP level and prestige bonuses
 * @param enchantPointsUsed  points currently spent on Lure, Luck, Weight and Multi-Hook
 * @param prestige           completed prestiges at the level cap, at least {@code 0}
 * @since 1.0.0
 */
public record CustomRodView(
        UUID owner,
        long xp,
        int level,
        int maxLevel,
        long xpForNextLevel,
        String customName,
        String customLore,
        int lureLevel,
        int luckLevel,
        int weightLevel,
        int enchantPoints,
        int enchantPointsUsed,
        int prestige
) {
    /**
     * Snapshot of a rod that has never prestiged.
     *
     * @param owner              the UUID of the player who owns the rod
     * @param xp                 stored fishing XP
     * @param level              displayed rod level, at least {@code 1}
     * @param maxLevel           configured maximum rod level
     * @param xpForNextLevel     total stored XP required to reach the next level
     * @param customName         saved rod name, or an empty string when none is set
     * @param customLore         saved rod lore, or an empty string when none is set
     * @param lureLevel          stored Lure level, at least {@code 0}
     * @param luckLevel          stored Luck of the Sea level, at least {@code 0}
     * @param weightLevel        stored OpenFish Weight level, at least {@code 0}
     * @param enchantPoints      enchant points granted by the stored-XP level (no prestige bonus)
     * @param enchantPointsUsed  points currently spent on Lure, Luck, Weight and Multi-Hook
     */
    public CustomRodView(UUID owner, long xp, int level, int maxLevel, long xpForNextLevel,
                         String customName, String customLore, int lureLevel, int luckLevel,
                         int weightLevel, int enchantPoints, int enchantPointsUsed) {
        this(owner, xp, level, maxLevel, xpForNextLevel, customName, customLore, lureLevel,
                luckLevel, weightLevel, enchantPoints, enchantPointsUsed, 0);
    }

    /**
     * Prestige stars for the tooltip and chat lines, empty at prestige 0.
     *
     * @return between 0 and 10 star characters
     */
    public String prestigeStars() {
        return "★".repeat(Math.max(0, Math.min(10, prestige)));
    }
    /**
     * Returns the enchant points that have not been spent yet.
     *
     * @return {@code enchantPoints - enchantPointsUsed}, never negative
     */
    public int enchantPointsAvailable() {
        return Math.max(0, enchantPoints - enchantPointsUsed);
    }

    /**
     * Returns the XP still needed to reach the next level.
     *
     * <p>Unlike {@link #xpForNextLevel()}, which is the absolute threshold, this
     * subtracts the stored XP. The result is {@code 0} at the maximum level.</p>
     *
     * @return remaining XP, never negative
     */
    public long xpRemaining() {
        return Math.max(0, xpForNextLevel - xp);
    }

    /**
     * Returns whether the displayed level is the configured maximum.
     *
     * @return {@code true} when {@link #level()} is at least {@link #maxLevel()}
     */
    public boolean atMaxLevel() {
        return level >= maxLevel;
    }
}
