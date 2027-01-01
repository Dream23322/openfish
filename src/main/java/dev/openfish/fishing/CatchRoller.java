package dev.openfish.fishing;

import dev.openfish.config.OpenFishConfig;
import dev.openfish.spot.Spot;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Rolls a catch.
 *
 * <p>The size is rolled as a percentile instead of a raw weight so a species
 * with a huge range (a whale, a blue marlin) still produces mostly ordinary
 * specimens and only rarely a record. {@code nextDouble()^3} puts two thirds of
 * all catches in the bottom third of the range; quality, Luck of the Sea, rain,
 * open water and kelp/seagrass below the bobber then nudge the whole curve
 * upwards.</p>
 */
public final class CatchRoller {
    /** Steepness of the size curve. Higher means more small fish. */
    private static final double SIZE_CURVE = 3.0;
    /** Full Lure tuning multiplies the legendary find chance by this much. */
    private static final double LEGENDARY_TUNING_BOOST = 1.0;
    /** Full Lure tuning cuts the junk chance by this fraction. */
    private static final double JUNK_TUNING_REDUCTION = 0.25;

    private final OpenFishConfig config;

    public CatchRoller(OpenFishConfig config) {
        this.config = config;
    }

    public Catch roll(ItemStack rod, boolean openWater, boolean raining, Spot spot) {
        return roll(rod, openWater, raining, spot, 1, false);
    }

    public Catch roll(ItemStack rod, boolean openWater, boolean raining, Spot spot, int baitLevel) {
        return roll(rod, openWater, raining, spot, baitLevel, false);
    }

    /**
     * Rolls a catch. {@code weedy} is true when kelp or seagrass is at or below
     * the bobber, which adds {@code sizes.kelp-bonus} to the size bias.
     */
    public Catch roll(ItemStack rod, boolean openWater, boolean raining, Spot spot,
                      int baitLevel, boolean weedy) {
        return roll(rod, openWater, raining, spot, baitLevel, weedy, 0.0);
    }

    /**
     * Rolls a catch with Lure's streak tuning (0-1). The tuning slowly optimises
     * every roll: rare species become more common, catch tiers improve, the
     * legendary find chance rises and junk becomes less likely.
     */
    public Catch roll(ItemStack rod, boolean openWater, boolean raining, Spot spot,
                      int baitLevel, boolean weedy, double lureTuning) {
        return roll(rod, spot, baitLevel, lureTuning,
                new FishingConditions(false, 0, FishingConditions.Climate.TEMPERATE,
                        raining, openWater, weedy));
    }

    /**
     * Rolls a catch using the full environment snapshot: weather, water column,
     * time of day and biome climate.
     */
    public Catch roll(ItemStack rod, Spot spot, int baitLevel, double lureTuning,
                      FishingConditions conditions) {
        FishingConditions env = conditions == null ? FishingConditions.NONE : conditions;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double tuning = Math.max(0.0, Math.min(1.0, lureTuning));
        // Legendary Nemo and Dory are special finds with their own chance; the
        // spot level caps ordinary fish only.
        SpecialFish special = SpecialFish.roll(random, legendaryChance(tuning));
        int maxTier = Bait.maxFishTier(baitLevel);
        if (spot != null) {
            maxTier = Math.min(maxTier, spot.level());
        }
        FishSpecies species = special == null
                ? FishSpecies.random(random, maxTier, tuning, rareBias(env))
                : special.species();

        double bias = sizeBias(rod, env, spot);
        double percentile = Math.min(1.0, Math.max(0.0,
                Math.pow(random.nextDouble(), SIZE_CURVE) * bias));
        double weight = species.minKg() + percentile * (species.maxKg() - species.minKg());
        double length = species.minCm() + percentile * (species.maxCm() - species.minCm());

        return new Catch(
                species,
                weight,
                length,
                SizeTier.fromPercentile(percentile),
                special == null ? CatchTier.roll(random, tuning) : CatchTier.OUTSTANDING,
                spot == null ? "" : spot.id(),
                spot == null ? "Open Water" : spot.name(),
                spot == null ? 0 : spot.quality(),
                System.currentTimeMillis(),
                special
        );
    }

    /**
     * Extra rarity bias from the environment, in the same units as Lure's
     * per-tier rarity factor. Night, depth and warm biomes add a little weight
     * to species above tier 1.
     */
    double rareBias(FishingConditions conditions) {
        FishingConditions env = conditions == null ? FishingConditions.NONE : conditions;
        double bias = 0.0;
        if (env.night()) {
            bias += config.nightRareBonus();
        }
        bias += env.depth() * config.depthRareBonus();
        if (env.climate() == FishingConditions.Climate.WARM) {
            bias += config.warmRareBonus();
        }
        return Math.max(0.0, bias);
    }

    /** Legendary find chance after Lure's streak tuning. */
    double legendaryChance(double lureTuning) {
        double tuning = Math.max(0.0, Math.min(1.0, lureTuning));
        return Math.max(0.0, Math.min(1.0,
                config.legendaryChance() * (1.0 + LEGENDARY_TUNING_BOOST * tuning)));
    }

    /**
     * The combined size multiplier. Package-private so the deterministic size
     * tests can compare the factors without depending on a random roll.
     */
    double sizeBias(ItemStack rod, boolean openWater, boolean raining, Spot spot, boolean weedy) {
        return sizeBias(rod, new FishingConditions(false, 0, FishingConditions.Climate.TEMPERATE,
                raining, openWater, weedy), spot);
    }

    /** Combined size multiplier including the cold-biome size nudge. */
    double sizeBias(ItemStack rod, FishingConditions conditions, Spot spot) {
        FishingConditions env = conditions == null ? FishingConditions.NONE : conditions;
        int luckLevel = rod == null ? 0 : rod.getEnchantmentLevel(Enchantment.LUCK_OF_THE_SEA);
        double climate = env.climate() == FishingConditions.Climate.COLD
                ? 1.0 + config.coldSizeBonus() : 1.0;
        return qualityMultiplier(spot)
                * climate
                * (1.0 + luckLevel * config.luckBonus())
                * (env.raining() ? 1.0 + config.rainBonus() : 1.0)
                * (env.openWater() ? 1.05 : 1.0)
                * (env.weedy() ? 1.0 + config.kelpBonus() : 1.0);
    }

    public Junk rollJunk(Spot spot, double valueMultiplier) {
        return rollJunk(spot, valueMultiplier, 0);
    }

    /**
     * Rolls one piece of junk, or null when the junk chance misses.
     * {@code valueMultiplier} carries the rod's Weight enchant coin bonus and
     * {@code extraChance} its sneaking junk-chance bonus, in the same 0-1
     * units as {@code fishing.junk-chance}.
     */
    public Junk rollJunk(Spot spot, double valueMultiplier, double extraChance) {
        return rollJunk(spot, valueMultiplier, extraChance, 0.0);
    }

    /**
     * Rolls one piece of junk with Lure's streak tuning (0-1), which lowers the
     * effective junk chance by up to {@code JUNK_TUNING_REDUCTION}.
     */
    public Junk rollJunk(Spot spot, double valueMultiplier, double extraChance, double lureTuning) {
        double chance = junkChance(extraChance, lureTuning);
        if (chance <= 0) {
            return null;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (random.nextDouble() >= chance) {
            return null;
        }
        JunkType type = JunkType.random(random);
        int value = scaledJunkValue(type.rollValue(random), valueMultiplier);
        return new Junk(
                type,
                Math.max(1, value),
                spot == null ? "Open Water" : spot.name(),
                System.currentTimeMillis()
        );
    }

    /** Effective junk chance after Weight's extra chance and Lure's tuning. */
    double junkChance(double extraChance, double lureTuning) {
        double tuning = Math.max(0.0, Math.min(1.0, lureTuning));
        double base = Math.min(1.0, Math.max(0.0, config.junkChance() + Math.max(0, extraChance)));
        return base * (1.0 - JUNK_TUNING_REDUCTION * tuning);
    }

    /** Applies Weight's coin multiplier to one junk item's base value. */
    static int scaledJunkValue(int baseValue, double valueMultiplier) {
        return Math.max(1, (int) Math.round(baseValue * Math.max(1.0, valueMultiplier)));
    }

    private double qualityMultiplier(Spot spot) {
        if (spot == null) {
            return 1.0;
        }
        double low = Math.min(config.qualityMin(), config.qualityMax());
        double high = Math.max(config.qualityMin(), config.qualityMax());
        return low + (high - low) * (spot.quality() / 100.0);
    }
}
