package dev.openfish.fishing;

import org.bukkit.Location;
import org.bukkit.World;

import java.util.Locale;

/**
 * Small environment snapshot used by the catch roll. It makes fishing in
 * different places and at different times feel slightly distinct without
 * changing the core odds: night, deep water and warm biomes lean toward rarer
 * species, while cold biomes lean toward larger sizes.
 */
public record FishingConditions(
        boolean night,
        int depth,
        Climate climate,
        boolean raining,
        boolean openWater,
        boolean weedy
) {
    /** Water depth counted by the bobber column before it stops adding bonus. */
    public static final int MAX_DEPTH = 20;

    /** Broad climate groups derived from the Bukkit biome key. */
    public enum Climate {
        COLD,
        TEMPERATE,
        WARM;

        /** Classifies a biome key such as {@code snowy_plains} or {@code warm_ocean}. */
        public static Climate fromBiomeKey(String biomeKey) {
            String key = biomeKey == null ? "" : biomeKey.toLowerCase(Locale.ROOT);
            if (key.contains("frozen") || key.contains("snow") || key.contains("ice")
                    || key.contains("taiga") || key.contains("grove") || key.contains("peak")
                    || key.contains("cold") || key.contains("tundra")) {
                return COLD;
            }
            if (key.contains("desert") || key.contains("savanna") || key.contains("jungle")
                    || key.contains("badlands") || key.contains("warm") || key.contains("beach")
                    || key.contains("swamp") || key.contains("mangrove")) {
                return WARM;
            }
            return TEMPERATE;
        }
    }

    /** Neutral conditions for the legacy roll overloads and unit tests. */
    public static final FishingConditions NONE = new FishingConditions(
            false, 0, Climate.TEMPERATE, false, false, false);

    public FishingConditions {
        depth = Math.max(0, Math.min(MAX_DEPTH, depth));
        climate = climate == null ? Climate.TEMPERATE : climate;
    }

    /** Builds the live snapshot around a bobber. */
    public static FishingConditions at(Location bobber, boolean openWater, boolean raining,
                                       WaterWeeds.Measure water) {
        WaterWeeds.Measure safe = water == null ? new WaterWeeds.Measure(0, false) : water;
        return new FishingConditions(isNight(bobber), safe.depth(), climateAt(bobber),
                raining, openWater, safe.weedy());
    }

    /** Surveys the full environment around a location, including its water column. */
    public static FishingConditions survey(Location location, boolean openWater) {
        return at(location, openWater, isRainingAt(location), WaterWeeds.measure(location));
    }

    /** True when it is storming and the location has an unobstructed view of the sky. */
    public static boolean isRainingAt(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        World world = location.getWorld();
        if (!world.hasStorm()) {
            return false;
        }
        int highest = world.getHighestBlockYAt(location.getBlockX(), location.getBlockZ());
        return highest <= location.getBlockY();
    }

    /** True during the Minecraft night window (13000-23000 ticks). */
    public static boolean isNight(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        long time = Math.floorMod(location.getWorld().getTime(), 24000L);
        return time >= 13000L && time < 23000L;
    }

    /** Climate at the location, falling back to temperate if the world cannot answer. */
    public static Climate climateAt(Location location) {
        if (location == null || location.getWorld() == null) {
            return Climate.TEMPERATE;
        }
        try {
            World world = location.getWorld();
            return Climate.fromBiomeKey(world.getBiome(location).getKey().getKey());
        } catch (RuntimeException exception) {
            return Climate.TEMPERATE;
        }
    }
}
