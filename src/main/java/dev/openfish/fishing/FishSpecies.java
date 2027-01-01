package dev.openfish.fishing;

import org.bukkit.Material;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Every catchable fish.
 *
 * <p>Minecraft only has four items that read as "fish", so each species picks
 * the closest one: dull, dark or silver fish use cod, large or reddish fish use
 * salmon, vivid reef fish use a tropical fish, and round, spiky or odd fish use
 * a pufferfish.</p>
 *
 * <p>{@code weight} is a relative spawn weight, not a percentage: the roll is
 * made against the sum of every species, so rare monsters stay rare when more
 * fish are added. Weights and size ranges are loosely based on the real animal,
 * scaled so a whale is worth roughly ten thousand cod. The spawn weight also
 * decides the species' {@link #tier()}: tier 1 is everyday pond fish and tier
 * 10 is the monsters of the deep, with better bait unlocking higher tiers.</p>
 */
public enum FishSpecies {
    // --- everyday pond, lake and coastal fish -------------------------------
    COD("Cod", Material.COD, 0.3, 12, 25, 90, 900, 8),
    SALMON("Salmon", Material.SALMON, 0.6, 18, 35, 110, 800, 10),
    HERRING("Herring", Material.TROPICAL_FISH, 0.05, 0.8, 10, 40, 700, 6),
    SARDINE("Sardine", Material.TROPICAL_FISH, 0.02, 0.4, 8, 30, 700, 5),
    MACKEREL("Mackerel", Material.COD, 0.2, 3.5, 20, 60, 650, 7),
    PERCH("Perch", Material.COD, 0.1, 2.5, 10, 45, 600, 6),
    CARP("Carp", Material.COD, 0.5, 25, 25, 110, 600, 9),
    ROACH("Roach", Material.TROPICAL_FISH, 0.05, 1.2, 8, 35, 550, 5),
    BREAM("Bream", Material.COD, 0.3, 6, 20, 70, 500, 7),
    TROUT("Trout", Material.SALMON, 0.2, 9, 20, 80, 550, 8),
    BASS("Bass", Material.COD, 0.3, 10, 25, 85, 500, 8),
    HADDOCK("Haddock", Material.COD, 0.4, 8, 25, 75, 450, 7),
    POLLOCK("Pollock", Material.COD, 0.5, 14, 30, 100, 450, 7),
    WHITING("Whiting", Material.COD, 0.2, 3, 15, 55, 400, 6),
    PIKE("Pike", Material.COD, 0.5, 20, 30, 130, 400, 10),
    CATFISH("Catfish", Material.COD, 1, 40, 40, 160, 400, 11),
    EEL("Eel", Material.SALMON, 0.2, 5, 30, 120, 350, 7),
    BLUEGILL("Bluegill", Material.TROPICAL_FISH, 0.05, 1, 8, 30, 350, 5),
    SMELT("Smelt", Material.TROPICAL_FISH, 0.02, 0.3, 6, 25, 350, 4),
    FLOUNDER("Flounder", Material.COD, 0.3, 5, 20, 75, 350, 6),
    SNAPPER("Snapper", Material.SALMON, 1, 16, 30, 100, 300, 9),
    GROUPER("Grouper", Material.COD, 2, 60, 40, 180, 300, 12),
    MAHI_MAHI("Mahi-Mahi", Material.TROPICAL_FISH, 2, 30, 50, 150, 300, 12),
    BARRACUDA("Barracuda", Material.SALMON, 2, 45, 60, 200, 300, 13),
    BONITO("Bonito", Material.SALMON, 1, 12, 40, 100, 300, 9),
    SILVER_KOI("Silver Koi", Material.TROPICAL_FISH, 0.3, 9, 20, 80, 180, 8),

    // --- reefs, warm water and aquarium fish --------------------------------
    CLOWNFISH("Clownfish", Material.TROPICAL_FISH, 0.01, 0.2, 5, 11, 400, 6),
    ANGELFISH("Angelfish", Material.TROPICAL_FISH, 0.05, 1.2, 8, 30, 350, 7),
    BUTTERFLYFISH("Butterflyfish", Material.TROPICAL_FISH, 0.02, 0.4, 8, 20, 300, 6),
    BLUE_TANG("Blue Tang", Material.TROPICAL_FISH, 0.1, 1, 10, 30, 300, 7),
    PARROTFISH("Parrotfish", Material.TROPICAL_FISH, 0.5, 20, 30, 120, 280, 10),
    WRASSE("Wrasse", Material.TROPICAL_FISH, 0.05, 2, 10, 45, 250, 6),
    LIONFISH("Lionfish", Material.TROPICAL_FISH, 0.05, 1.2, 10, 35, 240, 11),
    TRIGGERFISH("Triggerfish", Material.TROPICAL_FISH, 0.4, 6, 20, 75, 220, 9),
    MOORISH_IDOL("Moorish Idol", Material.TROPICAL_FISH, 0.05, 0.5, 8, 25, 180, 8),
    MANDARINFISH("Mandarinfish", Material.TROPICAL_FISH, 0.02, 0.2, 5, 12, 150, 10),
    SEAHORSE("Seahorse", Material.TROPICAL_FISH, 0.005, 0.1, 2, 35, 140, 9),
    BETTA("Betta", Material.TROPICAL_FISH, 0.005, 0.05, 3, 7, 150, 8),
    GUPPY("Guppy", Material.TROPICAL_FISH, 0.005, 0.03, 2, 5, 150, 5),
    NEON_TETRA("Neon Tetra", Material.TROPICAL_FISH, 0.002, 0.01, 2, 4, 150, 5),
    GOLDFISH("Goldfish", Material.TROPICAL_FISH, 0.01, 0.4, 3, 15, 180, 6),
    AROWANA("Arowana", Material.SALMON, 0.5, 15, 40, 120, 160, 12),
    PIRANHA("Piranha", Material.TROPICAL_FISH, 0.2, 3, 15, 40, 160, 10),
    FLYING_FISH("Flying Fish", Material.TROPICAL_FISH, 0.1, 1.5, 15, 45, 150, 9),
    PUFFERFISH("Pufferfish", Material.PUFFERFISH, 0.05, 3.5, 8, 60, 300, 10),
    PORCUPINEFISH("Porcupinefish", Material.PUFFERFISH, 0.5, 6, 20, 75, 180, 10),
    BOXFISH("Boxfish", Material.PUFFERFISH, 0.1, 2, 8, 40, 150, 8),

    // --- offshore and big game ---------------------------------------------
    TUNA("Yellowfin Tuna", Material.SALMON, 10, 200, 70, 240, 120, 16),
    BLUEFIN_TUNA("Bluefin Tuna", Material.SALMON, 60, 680, 150, 330, 50, 20),
    SWORDFISH("Swordfish", Material.SALMON, 60, 650, 150, 450, 70, 20),
    MARLIN("Blue Marlin", Material.SALMON, 90, 820, 200, 500, 60, 22),
    SAILFISH("Sailfish", Material.SALMON, 30, 100, 150, 340, 70, 18),
    WAHOO("Wahoo", Material.SALMON, 10, 80, 100, 250, 90, 15),
    AMBERJACK("Amberjack", Material.SALMON, 10, 70, 80, 190, 100, 14),
    STURGEON("Sturgeon", Material.SALMON, 10, 400, 90, 380, 80, 18),
    HALIBUT("Halibut", Material.COD, 10, 250, 70, 300, 90, 16),
    COELACANTH("Coelacanth", Material.SALMON, 20, 85, 100, 200, 20, 30),
    ARAPAIMA("Arapaima", Material.SALMON, 30, 200, 120, 300, 40, 22),
    CONGER_EEL("Conger Eel", Material.SALMON, 5, 70, 100, 300, 90, 14),
    MORAY_EEL("Moray Eel", Material.COD, 2, 30, 60, 200, 120, 12),
    ELECTRIC_EEL("Electric Eel", Material.SALMON, 5, 22, 100, 250, 60, 16),
    GIANT_GROUPER("Giant Grouper", Material.COD, 50, 400, 150, 270, 20, 24),
    OARFISH("Oarfish", Material.SALMON, 100, 270, 300, 800, 25, 28),

    // --- deep, dark and strange --------------------------------------------
    LANTERNFISH("Lanternfish", Material.TROPICAL_FISH, 0.005, 0.05, 5, 15, 200, 6),
    FANGTOOTH("Fangtooth", Material.TROPICAL_FISH, 0.02, 0.2, 5, 18, 70, 10),
    GULPER_EEL("Gulper Eel", Material.SALMON, 0.5, 10, 60, 180, 60, 16),
    ANGLERFISH("Anglerfish", Material.PUFFERFISH, 1, 40, 20, 120, 90, 15),
    OCEAN_SUNFISH("Ocean Sunfish", Material.PUFFERFISH, 200, 2300, 100, 330, 60, 18),
    VIPERFISH("Viperfish", Material.TROPICAL_FISH, 0.02, 0.3, 10, 30, 70, 11),

    // --- rays --------------------------------------------------------------
    STINGRAY("Stingray", Material.COD, 5, 90, 40, 200, 80, 13),
    EAGLE_RAY("Eagle Ray", Material.COD, 20, 230, 100, 300, 30, 16),
    MANTA_RAY("Manta Ray", Material.COD, 100, 1600, 200, 700, 20, 26),

    // --- sharks ------------------------------------------------------------
    REEF_SHARK("Reef Shark", Material.COD, 2, 40, 60, 180, 40, 14),
    NURSE_SHARK("Nurse Shark", Material.COD, 30, 110, 150, 300, 30, 16),
    BLUE_SHARK("Blue Shark", Material.SALMON, 40, 200, 180, 380, 30, 18),
    MAKO_SHARK("Mako Shark", Material.SALMON, 60, 570, 150, 400, 20, 22),
    BULL_SHARK("Bull Shark", Material.COD, 90, 300, 200, 350, 20, 20),
    GOBLIN_SHARK("Goblin Shark", Material.SALMON, 100, 210, 200, 380, 12, 22),
    TIGER_SHARK("Tiger Shark", Material.SALMON, 200, 900, 250, 550, 15, 24),
    HAMMERHEAD("Hammerhead Shark", Material.SALMON, 200, 580, 300, 600, 15, 24),
    GREAT_WHITE("Great White Shark", Material.SALMON, 600, 2000, 400, 700, 8, 30),
    BASKING_SHARK("Basking Shark", Material.SALMON, 2000, 6000, 600, 1000, 4, 35),
    WHALE_SHARK("Whale Shark", Material.SALMON, 5000, 20000, 800, 1800, 4, 40),

    // --- whales, the rare monsters of the deep -----------------------------
    DOLPHIN("Dolphin", Material.SALMON, 100, 300, 200, 400, 8, 30),
    BELUGA("Beluga Whale", Material.SALMON, 700, 1600, 350, 550, 5, 38),
    NARWHAL("Narwhal", Material.SALMON, 800, 1600, 400, 500, 5, 38),
    PILOT_WHALE("Pilot Whale", Material.SALMON, 1000, 3000, 400, 650, 6, 40),
    ORCA("Orca", Material.SALMON, 3000, 6000, 600, 800, 3, 50),
    MINKE_WHALE("Minke Whale", Material.SALMON, 4000, 10000, 700, 1000, 4, 45),
    SPERM_WHALE("Sperm Whale", Material.SALMON, 20000, 57000, 1100, 2000, 2, 60),
    HUMPBACK_WHALE("Humpback Whale", Material.SALMON, 25000, 40000, 1200, 1700, 2, 60),
    BLUE_WHALE("Blue Whale", Material.SALMON, 50000, 190000, 2000, 3000, 1, 80),

    // --- abyssal depths, past level 100 with abyssal bait -------------------
    // These carry an explicit tier instead of deriving it from spawn weight:
    // tiers 11-15 sit past the ten regular tiers, and their weights keep them
    // a rare, rewarding catch rather than replacing the everyday fish.
    VAMPIRE_SQUID("Vampire Squid", Material.TROPICAL_FISH, 0.1, 0.5, 10, 30, 340, 135, 11),
    BARRELEYE("Barreleye", Material.TROPICAL_FISH, 0.05, 0.4, 8, 25, 340, 128, 11),
    GIANT_ISOPOD("Giant Isopod", Material.PUFFERFISH, 0.5, 2.5, 20, 50, 260, 165, 12),
    FRILLED_SHARK("Frilled Shark", Material.SALMON, 2, 8, 100, 200, 260, 180, 12),
    GIANT_SQUID("Giant Squid", Material.SALMON, 100, 450, 500, 1300, 165, 240, 13),
    DUMBO_OCTOPUS("Dumbo Octopus", Material.TROPICAL_FISH, 0.2, 6, 20, 30, 210, 225, 13),
    COLOSSAL_SQUID("Colossal Squid", Material.SALMON, 300, 700, 800, 1400, 105, 330, 14),
    SIXGILL_SHARK("Sixgill Shark", Material.SALMON, 300, 1000, 300, 550, 120, 315, 14),
    MEGALODON("Megalodon", Material.SALMON, 15000, 65000, 1500, 2500, 60, 540, 15),
    KRAKEN("Kraken", Material.PUFFERFISH, 2000, 9000, 1000, 2000, 52, 600, 15);

    private final String displayName;
    private final Material material;
    private final double minKg;
    private final double maxKg;
    private final double minCm;
    private final double maxCm;
    private final int weight;
    private final int baseXp;
    /** Explicit tier for the abyssal species, or 0 to derive it from weight. */
    private final int declaredTier;

    FishSpecies(String displayName, Material material, double minKg, double maxKg,
                double minCm, double maxCm, int weight, int baseXp) {
        this(displayName, material, minKg, maxKg, minCm, maxCm, weight, baseXp, 0);
    }

    FishSpecies(String displayName, Material material, double minKg, double maxKg,
                double minCm, double maxCm, int weight, int baseXp, int declaredTier) {
        this.displayName = displayName;
        this.material = material;
        this.minKg = minKg;
        this.maxKg = maxKg;
        this.minCm = minCm;
        this.maxCm = maxCm;
        this.weight = weight;
        this.baseXp = baseXp;
        this.declaredTier = declaredTier;
    }

    public String displayName() {
        return displayName;
    }

    public Material material() {
        return material;
    }

    public double minKg() {
        return minKg;
    }

    public double maxKg() {
        return maxKg;
    }

    public double minCm() {
        return minCm;
    }

    public double maxCm() {
        return maxCm;
    }

    public int weight() {
        return weight;
    }

    public int baseXp() {
        return baseXp;
    }

    /** Lowest spawn weight for tiers 1-9; tier 10 is anything below the last. */
    private static final int[] TIER_MIN_WEIGHT = {500, 350, 250, 180, 120, 80, 50, 25, 10};

    /** Highest fish tier, shared with {@link Bait}. */
    public static final int MAX_TIER = 15;

    /** First tier of the abyssal depths; these fish need abyssal bait. */
    public static final int ABYSSAL_MIN_TIER = 11;

    /**
     * Rarity tier from 1 (everyday catches) to 15 (the abyssal monsters).
     * Regular fish derive it from the spawn weight, so it stays in step when a
     * weight is retuned; the abyssal species declare theirs explicitly.
     */
    public int tier() {
        if (declaredTier > 0) {
            return declaredTier;
        }
        for (int index = 0; index < TIER_MIN_WEIGHT.length; index++) {
            if (weight >= TIER_MIN_WEIGHT[index]) {
                return index + 1;
            }
        }
        return 10;
    }

    /** True when this species lives in the abyssal tiers (11-15). */
    public boolean abyssal() {
        return tier() >= ABYSSAL_MIN_TIER;
    }

    /** True for the ten regular tiers that ordinary bait reaches. */
    public boolean regular() {
        return !abyssal();
    }

    /** How many abyssal species exist, used by the collection achievements. */
    public static int abyssalCount() {
        int count = 0;
        for (FishSpecies species : values()) {
            if (species.abyssal()) {
                count++;
            }
        }
        return count;
    }

    /** Mid point of the weight range, used for the item tooltip. */
    public double meanKg() {
        return (minKg + maxKg) / 2.0;
    }

    /** Material for a stored species key, for menu icons. */
    public static Material materialFor(String key) {
        FishSpecies species = byKey(key);
        return species == null ? Material.COD : species.material;
    }

    public static FishSpecies byKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        try {
            return valueOf(key.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    /** Rarity bias per tier above tier 1 at full Lure tuning. */
    private static final double RARITY_BIAS_PER_TIER = 0.15;

    public static FishSpecies random(ThreadLocalRandom random) {
        return random(random, MAX_TIER);
    }

    /**
     * Rolls one species whose tier is at most {@code maxTier}. The roll is
     * weighted only across the eligible species, so raising bait adds the new
     * tiers without making the lower ones disappear.
     */
    public static FishSpecies random(ThreadLocalRandom random, int maxTier) {
        return random(random, maxTier, 0.0);
    }

    /**
     * Rolls one species with Lure's streak tuning (0-1). Tuning raises the
     * weight of higher tiers, so rare fish slowly become more common on a long
     * streak. With no tuning the roll is the plain integer weight roll.
     */
    public static FishSpecies random(ThreadLocalRandom random, int maxTier, double lureTuning) {
        return random(random, maxTier, lureTuning, 0.0);
    }

    /**
     * Rolls one species with Lure tuning plus an environment rarity bias. The
     * bias uses the same per-tier factor as Lure tuning (0.05 adds 5% weight
     * per tier above 1) so night, depth and warm biomes can favour rarer fish.
     */
    public static FishSpecies random(ThreadLocalRandom random, int maxTier, double lureTuning,
                                     double extraRareBias) {
        int limit = Math.max(1, Math.min(MAX_TIER, maxTier));
        double tuning = Math.max(0.0, Math.min(1.0, lureTuning));
        double extra = Math.max(0.0, extraRareBias);
        if (tuning <= 0 && extra <= 0) {
            int total = 0;
            for (FishSpecies species : values()) {
                if (species.tier() <= limit) {
                    total += species.weight;
                }
            }
            int roll = random.nextInt(Math.max(1, total));
            for (FishSpecies species : values()) {
                if (species.tier() > limit) {
                    continue;
                }
                roll -= species.weight;
                if (roll < 0) {
                    return species;
                }
            }
            return COD;
        }
        double total = 0;
        for (FishSpecies species : values()) {
            if (species.tier() <= limit) {
                total += species.rarityWeight(tuning, extra);
            }
        }
        if (total <= 0) {
            return COD;
        }
        double roll = random.nextDouble() * total;
        for (FishSpecies species : values()) {
            if (species.tier() > limit) {
                continue;
            }
            roll -= species.rarityWeight(tuning, extra);
            if (roll < 0) {
                return species;
            }
        }
        return COD;
    }

    /**
     * Spawn weight after Lure's streak tuning. At full tuning a species weight
     * rises by 15% for every tier above tier 1, so rare fish slowly become more
     * common without removing the everyday catches.
     */
    double rarityWeight(double lureTuning) {
        return rarityWeight(lureTuning, 0.0);
    }

    /** Spawn weight after Lure tuning and an extra environment rarity bias. */
    double rarityWeight(double lureTuning, double extraRareBias) {
        double tuning = Math.max(0.0, Math.min(1.0, lureTuning));
        double extra = Math.max(0.0, extraRareBias);
        double bias = tuning * RARITY_BIAS_PER_TIER + extra;
        if (bias <= 0 || tier() <= 1) {
            return weight;
        }
        return weight * (1.0 + bias * (tier() - 1));
    }
}
