package dev.openfish.leaderboard;

import java.util.Locale;

/** Which ranking a placeable leaderboard shows. */
public enum LeaderboardType {
    BEST_STREAK("BEST STREAK", "Best streak of good catches"),
    FISHING_LEVEL("LEVEL", "Fishing rod level"),
    BIGGEST("BIGGEST FISH", "Heaviest single catch"),
    TOTAL_FISH("TOTAL FISH", "Most fish caught");

    private final String title;
    private final String description;

    LeaderboardType(String title, String description) {
        this.title = title;
        this.description = description;
    }

    /** Full header line, for example {@code BEST STREAK LEADERBOARD}. */
    public String title() {
        return title + " LEADERBOARD";
    }

    public String description() {
        return description;
    }

    /** Lower-case command name, for example {@code best_streak}. */
    public String commandName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static LeaderboardType parse(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        for (LeaderboardType type : values()) {
            if (type.name().equals(normalized)) {
                return type;
            }
        }
        return null;
    }
}
