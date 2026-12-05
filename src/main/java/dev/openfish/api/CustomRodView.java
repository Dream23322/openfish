package dev.openfish.api;

import java.util.UUID;

/**
 * Read-only snapshot of one player's custom fishing rod.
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
        int enchantPoints,
        int enchantPointsUsed
) {
    public int enchantPointsAvailable() {
        return Math.max(0, enchantPoints - enchantPointsUsed);
    }
}
