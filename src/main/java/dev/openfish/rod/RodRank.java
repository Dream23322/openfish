package dev.openfish.rod;

import net.kyori.adventure.bossbar.BossBar;

/**
 * Six named bands across the configured level track.
 *
 * <p>Ranks are derived from the level, never stored: changing
 * {@code rods.max-level} re-bands every player without a migration. The
 * default 30-level track gives five levels per rank, so the first rank-up lands
 * at level 6 and every fifth level after that.</p>
 */
public enum RodRank {
    DECKHAND("Deckhand", "#60A5FA", BossBar.Color.BLUE),
    ANGLER("Angler", "#4ADE80", BossBar.Color.GREEN),
    VETERAN("Veteran", "#FBBF24", BossBar.Color.YELLOW),
    MARINER("Mariner", "#A78BFA", BossBar.Color.PURPLE),
    CAPTAIN("Captain", "#F87171", BossBar.Color.RED),
    LEGEND("Legend", "#F472B6", BossBar.Color.PINK);

    private static final int RANK_COUNT = 6;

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
     * still uses the first ranks; a longer one spreads all six across it.
     */
    public static RodRank forLevel(int level, int maxLevel) {
        int max = Math.max(RANK_COUNT, maxLevel);
        int index = (int) Math.min(RANK_COUNT - 1,
                Math.max(0L, (long) (level - 1) * RANK_COUNT / max));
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
