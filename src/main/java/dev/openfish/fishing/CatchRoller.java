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
 * all catches in the bottom third of the range; quality, Luck of the Sea and
 * rain then nudge the whole curve upwards.</p>
 */
public final class CatchRoller {
    /** Steepness of the size curve. Higher means more small fish. */
    private static final double SIZE_CURVE = 3.0;

    private final OpenFishConfig config;

    public CatchRoller(OpenFishConfig config) {
        this.config = config;
    }

    public Catch roll(ItemStack rod, boolean openWater, boolean raining, Spot spot) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        FishSpecies species = FishSpecies.random(random);

        int luckLevel = rod == null ? 0 : rod.getEnchantmentLevel(Enchantment.LUCK_OF_THE_SEA);
        double bias = qualityMultiplier(spot)
                * (1.0 + luckLevel * config.luckBonus())
                * (raining ? 1.0 + config.rainBonus() : 1.0)
                * (openWater ? 1.05 : 1.0);

        double percentile = Math.min(1.0, Math.max(0.0,
                Math.pow(random.nextDouble(), SIZE_CURVE) * bias));
        double weight = species.minKg() + percentile * (species.maxKg() - species.minKg());
        double length = species.minCm() + percentile * (species.maxCm() - species.minCm());

        return new Catch(
                species,
                weight,
                length,
                SizeTier.fromPercentile(percentile),
                CatchTier.roll(random),
                spot == null ? "" : spot.id(),
                spot == null ? "Open Water" : spot.name(),
                spot == null ? 0 : spot.quality(),
                System.currentTimeMillis()
        );
    }

    /** Rolls one piece of junk, or null when the configured junk chance misses. */
    public Junk rollJunk(Spot spot) {
        double chance = config.junkChance();
        if (chance <= 0) {
            return null;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (random.nextDouble() >= chance) {
            return null;
        }
        JunkType type = JunkType.random(random);
        return new Junk(
                type,
                type.rollValue(random),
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
