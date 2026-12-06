package dev.openfish.leaderboard;

import java.util.Locale;

/** Which ranking a placeable leaderboard shows. */
public enum LeaderboardType {
    BEST_STREAK("best_streak", "BEST STREAK", "Best streak of good catches"),
    FISHING_LEVEL("level", "LEVEL", "Fishing rod level"),
    BIGGEST("biggest", "BIGGEST FISH", "Heaviest single catch"),
    TOTAL_FISH("total", "TOTAL FISH", "Most fish caught"),
    SPECIES("species", "SPECIES", "Most species discovered");

    private final String commandName;
    private final String title;
    private final String description;

    LeaderboardType(String commandName, String title, String description) {
        this.commandName = commandName;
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

    /** Short command name advertised by suggestions and the help text. */
    public String commandName() {
        return commandName;
    }

    /** The ranking a swing moves to next; wraps back to the first one. */
    public LeaderboardType next() {
        LeaderboardType[] types = values();
        return types[(ordinal() + 1) % types.length];
    }

    /**
     * Accepts the short command name, the enum name and a couple of natural
     * aliases, so {@code level}, {@code fishing_level} and {@code LEVEL} all
     * resolve to the same board.
     */
    public static LeaderboardType parse(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
        for (LeaderboardType type : values()) {
            if (type.name().equals(normalized) || type.commandName.equalsIgnoreCase(normalized)) {
                return type;
            }
        }
        return switch (normalized) {
            case "STREAK" -> BEST_STREAK;
            case "LEVELS", "ROD_LEVEL" -> FISHING_LEVEL;
            case "FISH", "TOTAL_FISH_CAUGHT" -> TOTAL_FISH;
            case "COLLECTION", "LOG", "SPECIES_CAUGHT" -> SPECIES;
            default -> null;
        };
    }
}
