package dev.openfish.fishing;

import dev.openfish.config.OpenFishConfig;
import dev.openfish.spot.Spot;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.ThreadLocalRandom;

public final class CatchRoller {
    private final OpenFishConfig config;

    public CatchRoller(OpenFishConfig config) {
        this.config = config;
    }

    public Catch roll(ItemStack rod, boolean openWater, boolean raining, Spot spot) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        FishSpecies species = FishSpecies.random(random);

        double qualityMultiplier = 1.0;
        if (spot != null) {
            double low = Math.min(config.qualityMin(), config.qualityMax());
            double high = Math.max(config.qualityMin(), config.qualityMax());
            qualityMultiplier = low + (high - low) * (spot.quality() / 100.0);
        }

        int luckLevel = rod == null ? 0 : rod.getEnchantmentLevel(Enchantment.LUCK_OF_THE_SEA);
        double mean = species.meanKg()
                * qualityMultiplier
                * (1.0 + luckLevel * config.luckBonus())
                * (raining ? 1.0 + config.rainBonus() : 1.0)
                * (openWater ? 1.05 : 1.0);

        double weight = mean + random.nextGaussian() * mean * 0.30;
        weight = Math.max(species.minKg(), Math.min(species.maxKg(), weight));
        double percentile = (weight - species.minKg()) / (species.maxKg() - species.minKg());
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
}
