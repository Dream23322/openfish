package dev.openfish.fishing;

import java.util.concurrent.ThreadLocalRandom;

/**
 * The two legendary named catches. They are not normal species: a roll
 * upgrades an ordinary fish catch into one of these, keeping a base species
 * for its material, size range and XP value.
 */
public enum SpecialFish {
    NEMO("Nemo", FishSpecies.CLOWNFISH, "#F97316"),
    DORY("Dory", FishSpecies.BLUE_TANG, "#3B82F6");

    private final String displayName;
    private final FishSpecies species;
    private final String color;

    SpecialFish(String displayName, FishSpecies species, String color) {
        this.displayName = displayName;
        this.species = species;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public FishSpecies species() {
        return species;
    }

    public String color() {
        return color;
    }

    /**
     * Rolls the legendary catch. {@code chance} is a fraction: 0.00001 is
     * 0.001%. A hit is equally likely to be Nemo or Dory.
     */
    public static SpecialFish roll(ThreadLocalRandom random, double chance) {
        double effective = Math.max(0, Math.min(1, chance));
        if (random.nextDouble() >= effective) {
            return null;
        }
        return random.nextBoolean() ? NEMO : DORY;
    }
}
