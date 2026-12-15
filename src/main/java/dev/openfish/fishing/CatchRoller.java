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
        ThreadLocalRandom random = ThreadLocalRandom.current();
        // Legendary Nemo and Dory are special finds with their own chance; the
        // spot level caps ordinary fish only.
        SpecialFish special = SpecialFish.roll(random, config.legendaryChance());
        int maxTier = Bait.maxFishTier(baitLevel);
        if (spot != null) {
            maxTier = Math.min(maxTier, spot.level());
        }
        FishSpecies species = special == null
                ? FishSpecies.random(random, maxTier)
                : special.species();

        double bias = sizeBias(rod, openWater, raining, spot, weedy);
        double percentile = Math.min(1.0, Math.max(0.0,
                Math.pow(random.nextDouble(), SIZE_CURVE) * bias));
        double weight = species.minKg() + percentile * (species.maxKg() - species.minKg());
        double length = species.minCm() + percentile * (species.maxCm() - species.minCm());

        return new Catch(
                species,
                weight,
                length,
                SizeTier.fromPercentile(percentile),
                special == null ? CatchTier.roll(random) : CatchTier.OUTSTANDING,
                spot == null ? "" : spot.id(),
                spot == null ? "Open Water" : spot.name(),
                spot == null ? 0 : spot.quality(),
                System.currentTimeMillis(),
                special
        );
    }

    /**
     * The combined size multiplier. Package-private so the deterministic size
     * tests can compare the factors without depending on a random roll.
     */
    double sizeBias(ItemStack rod, boolean openWater, boolean raining, Spot spot, boolean weedy) {
        int luckLevel = rod == null ? 0 : rod.getEnchantmentLevel(Enchantment.LUCK_OF_THE_SEA);
        return qualityMultiplier(spot)
                * (1.0 + luckLevel * config.luckBonus())
                * (raining ? 1.0 + config.rainBonus() : 1.0)
                * (openWater ? 1.05 : 1.0)
                * (weedy ? 1.0 + config.kelpBonus() : 1.0);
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
        double chance = Math.min(1.0, Math.max(0.0, config.junkChance() + Math.max(0, extraChance)));
        if (chance <= 0) {
            return null;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (random.nextDouble() >= chance) {
            return null;
        }
        JunkType type = JunkType.random(random);
        int value = (int) Math.round(type.rollValue(random) * Math.max(1.0, valueMultiplier));
        return new Junk(
                type,
                Math.max(1, value),
                spot == null ? "Open Water" : spot.name(),
                System.currentTimeMillis()
        );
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
