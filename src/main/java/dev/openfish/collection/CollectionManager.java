package dev.openfish.collection;

import dev.openfish.OpenFishPlugin;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import dev.openfish.util.UiSound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The long track: every species discovered, its personal best and the rewards
 * for filling a tier or setting a size record.
 *
 * <p>Progress lives on {@link PlayerStats} rather than in a second file, so a
 * catch updates one record and the existing stats save covers both systems.
 * Size milestones use ids in the player's unlocked-achievement set so they
 * persist through the existing tables without another schema bump.</p>
 */
public final class CollectionManager {
    private final OpenFishPlugin plugin;

    public CollectionManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    public record Result(boolean firstCatch, boolean tierCompleted, int unique, long coins,
                         List<SizeMilestone> sizeMilestones) {
        public Result(boolean firstCatch, boolean tierCompleted, int unique, long coins) {
            this(firstCatch, tierCompleted, unique, coins, List.of());
        }

        public static Result none() {
            return new Result(false, false, 0, 0L, List.of());
        }
    }

    /**
     * Records a caught species, pays any first-catch, tier-completion and size
     * milestone coins and sends the collection feedback. Returns
     * {@link Result#none()} while the log is disabled, so callers can use one
     * path either way.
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

        List<SizeMilestone> milestones = new ArrayList<>();
        for (SizeMilestone milestone : SizeMilestone.values()) {
            if (caught.sizeTier().ordinal() < milestone.sizeTier().ordinal()) {
                continue;
            }
            if (stats.unlockAchievement(milestone.achievementId(caught.species().name()))) {
                milestones.add(milestone);
            }
        }
        long milestoneCoins = 0L;
        if (!milestones.isEmpty()) {
            long base = Math.max(0L, plugin.config().collectionSizeMilestoneCoins());
            for (SizeMilestone milestone : milestones) {
                milestoneCoins += base * milestone.rewardMultiplier();
            }
            if (milestoneCoins > 0L) {
                stats.addCoins(milestoneCoins);
            }
            plugin.stats().markDirty();
        }

        boolean first = update.first();
        boolean tierCompleted = false;
        long firstCoins = 0L;
        long tierCoins = 0L;
        if (first) {
            int tier = caught.species().tier();
            firstCoins = Math.max(0L,
                    (long) plugin.config().collectionFirstCatchCoinsPerTier() * tier);
            if (firstCoins > 0) {
                stats.addCoins(firstCoins);
            }
            tierCompleted = tierComplete(stats, tier);
            tierCoins = tierCompleted ? Math.max(0L, plugin.config().collectionTierRewardCoins()) : 0L;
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
        }

        if (!milestones.isEmpty()) {
            String sizes = milestones.stream()
                    .map(milestone -> "<color:" + milestone.color() + ">" + milestone.displayName() + "</color>")
                    .collect(Collectors.joining(" <dark_gray>+ "));
            plugin.messages().send(player, "collection-size", Map.of(
                    "fish", caught.displayName(),
                    "sizes", sizes,
                    "coins", Fmt.coins(milestoneCoins),
                    "count", Integer.toString(sizeMilestonesUnlocked(stats)),
                    "total", Integer.toString(sizeMilestoneTotal())
            ));
        }

        if (first || !milestones.isEmpty()) {
            UiSound cue = tierCompleted || milestones.contains(SizeMilestone.TROPHY)
                    ? UiSound.OUTSTANDING
                    : (milestones.isEmpty() ? UiSound.RECORD : UiSound.SUCCESS);
            plugin.sounds().play(player, cue);
        }
        return new Result(first, tierCompleted, stats.speciesCount(),
                firstCoins + tierCoins + milestoneCoins, List.copyOf(milestones));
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

    /** True when the player has reached this size milestone for the species. */
    public boolean hasSizeMilestone(PlayerStats stats, String speciesKey,
                                    SizeMilestone milestone) {
        return stats != null && speciesKey != null && milestone != null
                && stats.hasAchievement(milestone.achievementId(speciesKey));
    }

    /** How many per-species size milestones this player has recorded. */
    public int sizeMilestonesUnlocked(PlayerStats stats) {
        if (stats == null) {
            return 0;
        }
        int count = 0;
        for (FishSpecies species : FishSpecies.values()) {
            for (SizeMilestone milestone : SizeMilestone.values()) {
                if (hasSizeMilestone(stats, species.name(), milestone)) {
                    count++;
                }
            }
        }
        return count;
    }

    public int sizeMilestoneTotal() {
        return FishSpecies.values().length * SizeMilestone.values().length;
    }
}
