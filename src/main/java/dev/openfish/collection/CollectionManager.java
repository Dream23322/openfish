package dev.openfish.collection;

import dev.openfish.OpenFishPlugin;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import dev.openfish.util.UiSound;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 * The long track: every species discovered, its personal best and the rewards
 * for filling a tier.
 *
 * <p>Progress lives on {@link PlayerStats} rather than in a second file, so a
 * catch updates one record and the existing stats save covers both systems.</p>
 */
public final class CollectionManager {
    private final OpenFishPlugin plugin;

    public CollectionManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    public record Result(boolean firstCatch, boolean tierCompleted, int unique, long coins) {
        public static Result none() {
            return new Result(false, false, 0, 0L);
        }
    }

    /**
     * Records a caught species, pays any first-catch and tier-completion coins
     * and sends the collection feedback. Returns {@link Result#none()} while
     * the log is disabled, so callers can use one path either way.
     */
    public Result record(Player player, Catch caught) {
        if (!plugin.config().collectionEnabled()) {
            return Result.none();
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        PlayerStats.SpeciesUpdate update = stats.recordSpecies(
                caught.species().name(),
                caught.weightKg(),
                caught.lengthCm(),
                caught.caughtAt()
        );
        plugin.stats().markDirty();
        if (!update.first()) {
            return new Result(false, false, stats.speciesCount(), 0L);
        }

        int tier = caught.species().tier();
        long firstCoins = Math.max(0L,
                (long) plugin.config().collectionFirstCatchCoinsPerTier() * tier);
        if (firstCoins > 0) {
            stats.addCoins(firstCoins);
        }
        boolean tierCompleted = tierComplete(stats, tier);
        long tierCoins = tierCompleted ? Math.max(0L, plugin.config().collectionTierRewardCoins()) : 0L;
        if (tierCoins > 0) {
            stats.addCoins(tierCoins);
        }
        plugin.stats().markDirty();

        plugin.messages().send(player, "collection-first", Map.of(
                "fish", caught.displayName(),
                "tier", Integer.toString(tier),
                "coins", Fmt.coins(firstCoins),
                "count", Integer.toString(update.record().count()),
                "unique", Integer.toString(stats.speciesCount()),
                "total", Integer.toString(totalSpecies())
        ));
        if (tierCompleted) {
            plugin.messages().send(player, "collection-tier", Map.of(
                    "tier", Integer.toString(tier),
                    "coins", Fmt.coins(tierCoins),
                    "total", Integer.toString(tierTotal(tier))
            ));
        }
        plugin.sounds().play(player, tierCompleted ? UiSound.OUTSTANDING : UiSound.RECORD);
        return new Result(true, tierCompleted, stats.speciesCount(), firstCoins + tierCoins);
    }

    public int uniqueCount(PlayerStats stats) {
        return stats == null ? 0 : stats.speciesCount();
    }

    public int totalSpecies() {
        return FishSpecies.values().length;
    }

    public int tierTotal(int tier) {
        int total = 0;
        for (FishSpecies species : FishSpecies.values()) {
            if (species.tier() == tier) {
                total++;
            }
        }
        return total;
    }

    public int tierCaught(PlayerStats stats, int tier) {
        if (stats == null) {
            return 0;
        }
        int caught = 0;
        for (FishSpecies species : FishSpecies.values()) {
            if (species.tier() == tier && stats.speciesRecord(species.name()) != null) {
                caught++;
            }
        }
        return caught;
    }

    /** True when every species of the tier is in the log. */
    public boolean tierComplete(PlayerStats stats, int tier) {
        int total = tierTotal(tier);
        return total > 0 && tierCaught(stats, tier) >= total;
    }
}
