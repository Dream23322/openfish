package dev.openfish.rod;

import net.kyori.adventure.bossbar.BossBar;

/**
 * Named bands across the configured level track.
 *
 * <p>Ranks are derived from the level, never stored: changing
 * {@code rods.max-level} re-bands every player without a migration. The
 * default 30-level track gives five levels per rank, so the first rank-up lands
 * at level 6 and every fifth level after that. A track that goes past level
 * 100 keeps the six original bands for levels 1-100 and spreads the four
 * abyssal ranks (Admiral, Corsair, Leviathan, Titan) across levels 101 to the
 * cap.</p>
 */
public enum RodRank {
    DECKHAND("Deckhand", "#60A5FA", BossBar.Color.BLUE),
    ANGLER("Angler", "#4ADE80", BossBar.Color.GREEN),
    VETERAN("Veteran", "#FBBF24", BossBar.Color.YELLOW),
    MARINER("Mariner", "#A78BFA", BossBar.Color.PURPLE),
    CAPTAIN("Captain", "#F87171", BossBar.Color.RED),
    LEGEND("Legend", "#F472B6", BossBar.Color.PINK),
    ADMIRAL("Admiral", "#38BDF8", BossBar.Color.BLUE),
    CORSAIR("Corsair", "#FBBF24", BossBar.Color.YELLOW),
    LEVIATHAN("Leviathan", "#34D399", BossBar.Color.GREEN),
    TITAN("Titan", "#E879F9", BossBar.Color.PURPLE);

    /** Ranks on the regular track, levels 1-100. */
    private static final int RANK_COUNT = 6;
    /** Ranks added past level 100. */
    private static final int ABYSSAL_RANK_COUNT = 4;
    /** First level of the abyssal band. */
    public static final int ABYSSAL_FROM_LEVEL = 101;

    private final String displayName;
    private final String color;
    private final BossBar.Color bossBarColor;

    RodRank(String displayName, String color, BossBar.Color bossBarColor) {
        this.displayName = displayName;
        this.color = color;
        this.bossBarColor = bossBarColor;
    }

    public String displayName() {
        return displayName;
    }

    /** Hex colour for MiniMessage text such as the rod tooltip. */
    public String color() {
        return color;
    }

    public BossBar.Color bossBarColor() {
        return bossBarColor;
    }

    /**
     * The rank a level falls in. A configured track shorter than six levels
     * still uses the first ranks; a track up to 100 spreads the six regular
     * ranks across it. A track past 100 keeps those bands on levels 1-100 and
     * spreads the four abyssal ranks over the rest of the track.
     */
    public static RodRank forLevel(int level, int maxLevel) {
        if (maxLevel >= ABYSSAL_FROM_LEVEL && level >= ABYSSAL_FROM_LEVEL) {
            int span = maxLevel - ABYSSAL_FROM_LEVEL + 1;
            long offset = (long) (level - ABYSSAL_FROM_LEVEL) * ABYSSAL_RANK_COUNT / span;
            int index = RANK_COUNT + (int) Math.min(ABYSSAL_RANK_COUNT - 1, Math.max(0L, offset));
            return values()[index];
        }
        int max = Math.min(100, Math.max(RANK_COUNT, maxLevel));
        int capped = Math.min(level, max);
        int index = (int) Math.min(RANK_COUNT - 1,
                Math.max(0L, (long) (capped - 1) * RANK_COUNT / max));
        return values()[index];
    }

    /**
     * First level of the next rank, or {@code -1} when this is already the top
     * rank. Used by the rod tooltip's next-unlock line.
     */
    public static int nextLevel(int level, int maxLevel) {
        int max = Math.max(RANK_COUNT, maxLevel);
        RodRank current = forLevel(level, max);
        for (int next = Math.max(1, level) + 1; next <= max; next++) {
            if (forLevel(next, max) != current) {
                return next;
            }
        }
        return -1;
    }
}
