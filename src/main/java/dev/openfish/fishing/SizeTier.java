package dev.openfish.fishing;

public enum SizeTier {
    SMALL("Small", "#9CA3AF"),
    AVERAGE("Average", "#E5E7EB"),
    LARGE("Large", "#4ADE80"),
    HUGE("Huge", "#60A5FA"),
    TROPHY("Trophy", "#F59E0B");

    private final String displayName;
    private final String color;

    SizeTier(String displayName, String color) {
        this.displayName = displayName;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public String color() {
        return color;
    }

    public static SizeTier fromPercentile(double percentile) {
        double clamped = Math.max(0, Math.min(1, percentile));
        if (clamped < 0.25) {
            return SMALL;
        }
        if (clamped < 0.50) {
            return AVERAGE;
        }
        if (clamped < 0.75) {
            return LARGE;
        }
        if (clamped < 0.95) {
            return HUGE;
        }
        return TROPHY;
    }
}
