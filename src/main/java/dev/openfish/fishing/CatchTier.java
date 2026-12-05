package dev.openfish.fishing;

import java.util.concurrent.ThreadLocalRandom;

public enum CatchTier {
    GOOD("GOOD CATCH", "#4ADE80"),
    GREAT("GREAT CATCH", "#60A5FA"),
    OUTSTANDING("OUTSTANDING CATCH", "#F59E0B");

    private final String displayName;
    private final String color;

    CatchTier(String displayName, String color) {
        this.displayName = displayName;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public String color() {
        return color;
    }

    public static CatchTier roll(ThreadLocalRandom random) {
        double roll = random.nextDouble();
        if (roll < 0.01) {
            return OUTSTANDING;
        }
        if (roll < 0.11) {
            return GREAT;
        }
        return GOOD;
    }
}
