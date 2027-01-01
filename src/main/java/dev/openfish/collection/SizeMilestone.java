package dev.openfish.collection;

import dev.openfish.fishing.SizeTier;

/**
 * Per-species size records worth a one-time coin reward. Catching a larger
 * record also unlocks every smaller milestone the player had not reached yet.
 */
public enum SizeMilestone {
    LARGE("Large", SizeTier.LARGE, 1, "#4ADE80"),
    HUGE("Huge", SizeTier.HUGE, 2, "#60A5FA"),
    TROPHY("Trophy", SizeTier.TROPHY, 4, "#F59E0B");

    /**
     * Stored in the player's unlocked achievement IDs; the prefix keeps these
     * dynamic records apart from the fixed achievement catalog.
     */
    private static final String ID_PREFIX = "size:";

    private final String displayName;
    private final SizeTier sizeTier;
    private final int rewardMultiplier;
    private final String color;

    SizeMilestone(String displayName, SizeTier sizeTier, int rewardMultiplier, String color) {
        this.displayName = displayName;
        this.sizeTier = sizeTier;
        this.rewardMultiplier = rewardMultiplier;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public SizeTier sizeTier() {
        return sizeTier;
    }

    public int rewardMultiplier() {
        return rewardMultiplier;
    }

    public String color() {
        return color;
    }

    public String achievementId(String speciesKey) {
        return ID_PREFIX + speciesKey + ":" + name();
    }
}
