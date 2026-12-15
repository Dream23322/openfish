package dev.openfish.achievements;

import dev.openfish.OpenFishPlugin;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import dev.openfish.fishing.SpecialFish;
import dev.openfish.stats.CatchRecord;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.UiSound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Evaluates the achievement catalog against a player's current stats and
 * catch. Checks are idempotent: an achievement already in the player's record
 * is never announced or written twice.
 */
public final class AchievementManager {
    private final OpenFishPlugin plugin;

    public AchievementManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    public int unlockedCount(PlayerStats stats) {
        if (stats == null) {
            return 0;
        }
        int count = 0;
        for (Achievement achievement : Achievement.values()) {
            if (stats.hasAchievement(achievement.id())) {
                count++;
            }
        }
        return count;
    }

    /**
     * Current progress for the menu. Binary achievements report 1 once their
     * condition is met, so a locked Nemo entry still reads 0/1.
     */
    public int progress(Achievement achievement, Player player, PlayerStats stats) {
        return progress(achievement, player, stats, null);
    }

    private int progress(Achievement achievement, Player player, PlayerStats stats, Catch caught) {
        if (stats == null) {
            return 0;
        }
        return switch (achievement) {
            case FIRST_CATCH, TEN_FISH, HUNDRED_FISH, THOUSAND_FISH -> stats.totalFish();
            case TROPHY_CATCH -> stats.hasAchievement(achievement.id())
                    ? 1 : trophyProgress(caught, stats);
            case STREAK_10 -> stats.bestStreak();
            case ROD_LEVEL_10, ROD_LEVEL_100 -> plugin.rods().getRodLevel(player);
            case BAIT_MASTER -> stats.baitLevel();
            case ABYSSAL_CATCH -> abyssalCaught(caught, stats) > 0 ? 1 : 0;
            case ABYSSAL_MASTER -> abyssalCaught(caught, stats);
            case COLLECTION_25, COLLECTION_ALL -> plugin.collection().uniqueCount(stats);
            case FINDING_NEMO -> stats.hasAchievement(achievement.id())
                    || (caught != null && caught.special() == SpecialFish.NEMO) ? 1 : 0;
            case FINDING_DORY -> stats.hasAchievement(achievement.id())
                    || (caught != null && caught.special() == SpecialFish.DORY) ? 1 : 0;
        };
    }

    /** Checks the achievements that do not need a new catch. */
    public void check(Player player) {
        check(player, null);
    }

    /** Checks every achievement after a catch has been recorded and rewarded. */
    public void checkCatch(Player player, Catch caught) {
        check(player, caught);
    }

    private void check(Player player, Catch caught) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        List<Achievement> unlocked = new ArrayList<>();
        for (Achievement achievement : Achievement.values()) {
            if (stats.hasAchievement(achievement.id())) {
                continue;
            }
            if (!met(achievement, player, stats, caught)) {
                continue;
            }
            if (stats.unlockAchievement(achievement.id())) {
                unlocked.add(achievement);
            }
        }
        if (unlocked.isEmpty()) {
            return;
        }
        plugin.stats().markDirty();
        for (Achievement achievement : unlocked) {
            plugin.messages().send(player, "achievement-unlocked", Map.of(
                    "achievement", achievement.displayName(),
                    "description", achievement.description()
            ));
        }
        plugin.sounds().play(player, UiSound.RECORD);
    }

    /** One progress calculation drives both the menu and the unlock check. */
    private boolean met(Achievement achievement, Player player, PlayerStats stats, Catch caught) {
        return progress(achievement, player, stats, caught) >= achievement.target();
    }

    /**
     * How many abyssal species this player has seen. A catch that is being
     * checked before it is recorded still counts once.
     */
    private int abyssalCaught(Catch caught, PlayerStats stats) {
        int count = 0;
        for (FishSpecies species : FishSpecies.values()) {
            if (!species.abyssal()) {
                continue;
            }
            if (stats.speciesRecord(species.name()) != null
                    || (caught != null && caught.species() == species)) {
                count++;
            }
        }
        return count;
    }

    private int trophyProgress(Catch caught, PlayerStats stats) {
        if (caught != null && caught.sizeTier() == SizeTier.TROPHY) {
            return 1;
        }
        return hasTrophy(stats) ? 1 : 0;
    }

    /** A trophy from before this feature still counts when the menu opens. */
    private boolean hasTrophy(PlayerStats stats) {
        if (isTrophy(stats.biggest())) {
            return true;
        }
        for (CatchRecord record : stats.history()) {
            if (isTrophy(record)) {
                return true;
            }
        }
        return false;
    }

    private boolean isTrophy(CatchRecord record) {
        if (record == null) {
            return false;
        }
        FishSpecies species = FishSpecies.byKey(record.speciesKey());
        if (species == null) {
            return false;
        }
        double span = species.maxKg() - species.minKg();
        return span <= 0 || (record.weightKg() - species.minKg()) / span >= 0.95;
    }
}
