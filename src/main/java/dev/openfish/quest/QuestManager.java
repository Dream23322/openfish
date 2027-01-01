package dev.openfish.quest;

import dev.openfish.OpenFishPlugin;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import dev.openfish.util.UiSound;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Repeatable fishing quests that rotate on a real-day and a real-week clock.
 *
 * <p>Quests are generated from the period number, never stored: every player
 * sees the same contracts, and the period is part of the quest id. Progress is
 * stored per player and quest, so a new period starts at zero and an old row is
 * simply not read again. The stored quest keeps its base target and reward;
 * each player's rod level scales those values when progress, display and
 * payouts are calculated. {@link #tick()} runs from the plugin scheduler and
 * tells online players when the board changes.</p>
 *
 * <p>The clock is a {@link LongSupplier} so tests can move the day without
 * waiting for one.</p>
 */
public final class QuestManager {
    private static final long TICK_TICKS = 20L * 60L;
    private static final double[] WEIGHT_TARGETS = {5, 10, 20};
    private static final double WEEKLY_WEIGHT_TARGET = 50;

    private final OpenFishPlugin plugin;
    private final LongSupplier epochDay;
    private List<Quest> daily = List.of();
    private List<Quest> weekly = List.of();
    private long dailyPeriod = Long.MIN_VALUE;
    private long weeklyPeriod = Long.MIN_VALUE;
    private BukkitTask task;

    public QuestManager(OpenFishPlugin plugin) {
        this(plugin, () -> LocalDate.now(ZoneOffset.UTC).toEpochDay());
    }

    public QuestManager(OpenFishPlugin plugin, LongSupplier epochDay) {
        this.plugin = plugin;
        this.epochDay = epochDay;
    }

    public void load() {
        refresh();
        if (!enabled()) {
            plugin.getLogger().info("Fishing quests are disabled (quests.enabled: false)");
            return;
        }
        plugin.getLogger().info("Fishing quests ready: " + daily.size() + " daily, "
                + weekly.size() + " weekly, rotating on the UTC clock");
    }

    /** Starts or restarts the rotation check; safe after a config reload. */
    public void startTask() {
        if (task != null) {
            task.cancel();
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, TICK_TICKS, TICK_TICKS);
    }

    /** Regenerates the board for the current period after a config reload. */
    public void reload() {
        refresh();
    }

    public boolean enabled() {
        return plugin.config().questsEnabled();
    }

    /**
     * Checks the clock. Returns true when the board changed, which is also
     * when online players get the rotation line and stale rows are dropped.
     */
    public boolean tick() {
        boolean changed = refresh();
        if (changed && enabled()) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                PlayerStats stats = plugin.stats().get(player.getUniqueId());
                if (stats != null) {
                    prune(stats);
                }
                plugin.messages().send(player, "quests-rotated", Map.of());
            }
        }
        return changed;
    }

    private boolean refresh() {
        if (!enabled()) {
            boolean hadQuests = !daily.isEmpty() || !weekly.isEmpty();
            daily = List.of();
            weekly = List.of();
            dailyPeriod = Long.MIN_VALUE;
            weeklyPeriod = Long.MIN_VALUE;
            return hadQuests;
        }
        long day = epochDay.getAsLong();
        long week = Math.floorDiv(day, 7);
        if (day == dailyPeriod && week == weeklyPeriod) {
            return false;
        }
        dailyPeriod = day;
        weeklyPeriod = week;
        daily = generate(day, false);
        weekly = generate(week, true);
        return true;
    }

    /** The daily quests followed by the weekly ones. */
    public List<Quest> active() {
        refresh();
        List<Quest> result = new ArrayList<>(daily.size() + weekly.size());
        result.addAll(daily);
        result.addAll(weekly);
        return List.copyOf(result);
    }

    /**
     * The board this player sees: the shared daily board with any rerolled
     * daily slot replaced by its deterministic alternate, followed by weeklies.
     */
    public List<Quest> active(PlayerStats stats) {
        refresh();
        int slot = rerolledSlot(stats);
        if (slot < 0 || slot >= daily.size()) {
            return active();
        }
        int encoded = stats.questState(rerollKey(dailyPeriod)).progress();
        int variant = encoded % 10;
        Quest alternate = buildAlternative(dailyPeriod, slot, variant);
        List<Quest> result = new ArrayList<>(daily.size() + weekly.size());
        for (int index = 0; index < daily.size(); index++) {
            result.add(index == slot ? alternate : daily.get(index));
        }
        result.addAll(weekly);
        return List.copyOf(result);
    }

    public List<Quest> dailyQuests() {
        refresh();
        return daily;
    }

    public List<Quest> weeklyQuests() {
        refresh();
        return weekly;
    }

    public PlayerStats.QuestState progress(PlayerStats stats, Quest quest) {
        if (stats == null || quest == null) {
            return new PlayerStats.QuestState(0, false);
        }
        PlayerStats.QuestState state = stats.questState(quest.id());
        return state == null ? new PlayerStats.QuestState(0, false) : state;
    }

    /** Display progress, capped at the current target and full once complete. */
    public int progressCount(PlayerStats stats, Quest quest) {
        int target = target(quest, stats);
        if (target <= 0) {
            return 0;
        }
        PlayerStats.QuestState state = progress(stats, quest);
        return state.completed() ? target : Math.min(state.progress(), target);
    }

    /** Rod level used to scale this player's quests; 1 when no stats exist. */
    public int level(PlayerStats stats) {
        if (stats == null) {
            return 1;
        }
        return Math.max(1, plugin.rods().levelForXp(stats.xp(), stats.prestige()));
    }

    /** Target multiplier for one rod level: 1 + (level - 1) * target step. */
    public double targetMultiplier(int level) {
        return 1.0 + Math.max(0, level - 1) * plugin.config().questTargetScalePerLevel();
    }

    /** Reward multiplier for one rod level: 1 + (level - 1) * reward step. */
    public double rewardMultiplier(int level) {
        return 1.0 + Math.max(0, level - 1) * plugin.config().questRewardScalePerLevel();
    }

    public double targetMultiplier(PlayerStats stats) {
        return targetMultiplier(level(stats));
    }

    public double rewardMultiplier(PlayerStats stats) {
        return rewardMultiplier(level(stats));
    }

    /**
     * Progress target for this player's rod level. Weight thresholds and tier
     * requirements stay fixed so every quest stays catchable with any bait.
     */
    public int target(Quest quest, PlayerStats stats) {
        return quest == null ? 0 : scaledTarget(quest.target(), targetMultiplier(stats));
    }

    public int completedCount(PlayerStats stats) {
        int done = 0;
        for (Quest quest : active(stats)) {
            if (progress(stats, quest).completed()) {
                done++;
            }
        }
        return done;
    }

    /** First quest that is not complete yet, or null when the board is clear. */
    public Quest nextUnfinished(PlayerStats stats) {
        for (Quest quest : active(stats)) {
            if (!progress(stats, quest).completed()) {
                return quest;
            }
        }
        return null;
    }

    /**
     * Counts one catch against every open quest. A new completion pays its
     * coins and XP once; the stored completed flag makes a later catch a no-op.
     *
     * @return the number of quests completed by this catch
     */
    public int trackCatch(Player player, Catch caught, int streak) {
        if (!enabled() || player == null || caught == null) {
            return 0;
        }
        refresh();
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        prune(stats);
        // Snapshot the scaling once for the whole catch. A completion pays XP,
        // which can level the player up; every quest from this same catch must
        // use the level the catch began at, in board order.
        double targetScale = targetMultiplier(stats);
        double rewardScale = rewardMultiplier(stats);
        int completed = 0;
        for (Quest quest : active(stats)) {
            PlayerStats.QuestState state = stats.questState(quest.id());
            if (state != null && state.completed()) {
                continue;
            }
            int progress = state == null ? 0 : state.progress();
            if (quest.streakBased()) {
                progress = Math.max(progress, streak);
            } else if (quest.matches(caught)) {
                progress++;
            } else {
                continue;
            }
            int target = scaledTarget(quest.target(), targetScale);
            progress = Math.min(target, progress);
            boolean done = progress >= target;
            stats.setQuestState(quest.id(), progress, done);
            plugin.stats().markDirty();
            if (done) {
                complete(player, stats, quest, target, rewardScale);
                completed++;
            }
        }
        return completed;
    }

    /** Drops stored rows for periods that are no longer on the board. */
    public boolean prune(PlayerStats stats) {
        if (stats == null) {
            return false;
        }
        Set<String> ids = new HashSet<>();
        for (Quest quest : active(stats)) {
            ids.add(quest.id());
        }
        if (dailyPeriod != Long.MIN_VALUE) {
            ids.add(rerollKey(dailyPeriod));
        }
        if (stats.retainQuests(ids)) {
            plugin.stats().markDirty();
            return true;
        }
        return false;
    }

    private void complete(Player player, PlayerStats stats, Quest quest, int target, double rewardScale) {
        long coins = scaledReward(baseRewardCoins(quest), rewardScale);
        long xp = scaledReward(baseRewardXp(quest), rewardScale);
        // Build the completed contract's name before XP can level the player up.
        String description = descriptionFor(quest, target);
        if (coins > 0) {
            stats.addCoins(coins);
        }
        stats.incrementQuestsCompleted();
        plugin.stats().markDirty();
        if (xp > 0) {
            // The quest XP uses the normal XP path, so level-ups, the boss bar
            // and rank rewards all follow a quest payout too.
            plugin.rods().addFishingXp(player, xp);
        }
        Map<String, String> placeholders = Map.of(
                "player", player.getName(),
                "quest", description,
                "coins", Fmt.coins(coins),
                "xp", Fmt.number(xp),
                "completed", Integer.toString(completedCount(stats)),
                "total", Integer.toString(active().size()),
                "kind", quest.weekly() ? "weekly" : "daily"
        );
        plugin.messages().send(player, "quest-complete", placeholders);
        player.showTitle(Title.title(
                plugin.messages().component("title-quest-complete", placeholders),
                plugin.messages().component("subtitle-quest-complete", placeholders),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(400))
        ));
        plugin.sounds().play(player, UiSound.OUTSTANDING);
        if (plugin.config().questBroadcastCompletions()) {
            Bukkit.broadcast(plugin.messages().prefixed(
                    plugin.messages().component("quest-broadcast", placeholders)));
        }
    }

    private long baseRewardCoins(Quest quest) {
        return Math.max(0L, quest.weekly()
                ? plugin.config().questWeeklyRewardCoins()
                : plugin.config().questDailyRewardCoins());
    }

    private long baseRewardXp(Quest quest) {
        return Math.max(0L, quest.weekly()
                ? plugin.config().questWeeklyRewardXp()
                : plugin.config().questDailyRewardXp());
    }

    /** Unscaled level 1 coin reward. */
    public long rewardCoins(Quest quest) {
        return baseRewardCoins(quest);
    }

    /** Coin reward scaled to the player's rod level. */
    public long rewardCoins(Quest quest, PlayerStats stats) {
        return scaledReward(baseRewardCoins(quest), rewardMultiplier(stats));
    }

    /** Unscaled level 1 XP reward. */
    public long rewardXp(Quest quest) {
        return baseRewardXp(quest);
    }

    /** XP reward scaled to the player's rod level. */
    public long rewardXp(Quest quest, PlayerStats stats) {
        return scaledReward(baseRewardXp(quest), rewardMultiplier(stats));
    }

    /** One-line level 1 quest name, built from the configurable message text. */
    public String description(Quest quest) {
        return descriptionFor(quest, quest.target());
    }

    /** One-line quest name with the target scaled to the player's rod level. */
    public String description(Quest quest, PlayerStats stats) {
        return descriptionFor(quest, target(quest, stats));
    }

    private String descriptionFor(Quest quest, int target) {
        return switch (quest.type()) {
            case CATCH_FISH -> plugin.messages().plain("quest-desc-catch",
                    Map.of("target", Integer.toString(target)));
            case CATCH_TIER -> plugin.messages().plain("quest-desc-tier",
                    Map.of("target", Integer.toString(target),
                            "tier", Integer.toString(quest.tier())));
            case CATCH_WEIGHT -> plugin.messages().plain("quest-desc-weight",
                    Map.of("target", Integer.toString(target),
                            "kg", kg(quest.minKg())));
            case CATCH_STREAK -> plugin.messages().plain("quest-desc-streak",
                    Map.of("target", Integer.toString(target)));
            case CATCH_SPECIES -> plugin.messages().plain("quest-desc-species",
                    Map.of("target", Integer.toString(target),
                            "fish", speciesName(quest.species())));
            case CATCH_RATING -> plugin.messages().plain("quest-desc-rating",
                    Map.of("target", Integer.toString(target),
                            "rating", ratingLabel(quest.minRating())));
        };
    }

    private static String speciesName(String speciesKey) {
        FishSpecies species = FishSpecies.byKey(speciesKey);
        return species == null ? speciesKey : species.displayName();
    }

    private static String ratingLabel(int minRating) {
        CatchTier[] tiers = CatchTier.values();
        int index = Math.max(1, minRating) - 1;
        if (index >= tiers.length) {
            index = tiers.length - 1;
        }
        String display = tiers[index].displayName();
        int space = display.indexOf(' ');
        return space > 0 ? display.substring(0, space) : display;
    }

    private static int scaledTarget(int base, double multiplier) {
        double scaled = Math.max(1, base) * Math.max(1.0, multiplier);
        if (scaled >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return Math.max(1, (int) Math.round(scaled));
    }

    private static long scaledReward(long base, double multiplier) {
        if (base <= 0L) {
            return 0L;
        }
        double scaled = base * Math.max(1.0, multiplier);
        if (scaled >= Long.MAX_VALUE) {
            return Long.MAX_VALUE;
        }
        return Math.max(0L, Math.round(scaled));
    }

    /** Seconds until the daily board rotates, for the header line. */
    public long secondsToRotation() {
        long now = System.currentTimeMillis();
        long next = LocalDate.now(ZoneOffset.UTC).plusDays(1)
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        return Math.max(0L, (next - now) / 1000L);
    }

    /** Short hours/minutes text for the reset countdown. */
    public static String formatDuration(long seconds) {
        long safe = Math.max(0L, seconds);
        long hours = safe / 3600L;
        long minutes = (safe % 3600L) / 60L;
        if (hours <= 0) {
            return minutes + "m";
        }
        return minutes <= 0 ? hours + "h" : hours + "h " + minutes + "m";
    }

    private static String kg(double value) {
        if (value == Math.rint(value)) {
            return Long.toString((long) value);
        }
        return String.valueOf(value);
    }

    /** Outcome of asking to reroll one daily contract. */
    public enum RerollOutcome {
        REROLLED,
        DISABLED,
        LIMIT,
        NO_QUEST
    }

    /** Result of a reroll attempt; the quest is non-null only when rerolled. */
    public record RerollResult(RerollOutcome outcome, Quest quest, int remaining) {
        public static RerollResult of(RerollOutcome outcome, Quest quest, int remaining) {
            return new RerollResult(outcome, quest, Math.max(0, remaining));
        }
    }

    private static String rerollKey(long period) {
        return "reroll:d" + period;
    }

    private int rerollUsed(PlayerStats stats) {
        if (stats == null || dailyPeriod == Long.MIN_VALUE) {
            return 0;
        }
        PlayerStats.QuestState marker = stats.questState(rerollKey(dailyPeriod));
        return marker == null ? 0 : Math.max(0, marker.progress() / 100);
    }

    private int rerolledSlot(PlayerStats stats) {
        if (stats == null || dailyPeriod == Long.MIN_VALUE) {
            return -1;
        }
        PlayerStats.QuestState marker = stats.questState(rerollKey(dailyPeriod));
        if (marker == null) {
            return -1;
        }
        int encoded = marker.progress();
        int used = encoded / 100;
        int slot = (encoded % 100) / 10;
        int variant = encoded % 10;
        if (used <= 0 || variant <= 0) {
            return -1;
        }
        return slot >= 0 && slot < daily.size() ? slot : -1;
    }

    /** How many daily rerolls this player still has in the current rotation. */
    public int rerollsRemaining(PlayerStats stats) {
        refresh();
        return Math.max(0, plugin.config().questDailyRerolls() - rerollUsed(stats));
    }

    /**
     * Replaces one unfinished daily quest with a deterministic alternate for
     * this player only. The old quest row is dropped and the new one starts at
     * zero progress; the marker survives restarts until the next daily reset.
     */
    public RerollResult rerollDaily(PlayerStats stats) {
        if (!enabled() || plugin.config().questDailyRerolls() <= 0) {
            return RerollResult.of(RerollOutcome.DISABLED, null, 0);
        }
        refresh();
        int limit = plugin.config().questDailyRerolls();
        if (daily.isEmpty() || stats == null) {
            return RerollResult.of(RerollOutcome.NO_QUEST, null, limit);
        }
        int used = rerollUsed(stats);
        if (used >= limit) {
            return RerollResult.of(RerollOutcome.LIMIT, null, 0);
        }
        List<Quest> current = active(stats);
        int slot = -1;
        for (int index = 0; index < daily.size(); index++) {
            if (!progress(stats, current.get(index)).completed()) {
                slot = index;
                break;
            }
        }
        if (slot < 0) {
            return RerollResult.of(RerollOutcome.NO_QUEST, null, limit - used);
        }
        int variant = used + 1;
        Quest alternate = buildAlternative(dailyPeriod, slot, variant);
        int encoded = variant * 100 + slot * 10 + variant;
        stats.setQuestState(rerollKey(dailyPeriod), encoded, false);
        plugin.stats().markDirty();
        prune(stats);
        return RerollResult.of(RerollOutcome.REROLLED, alternate, limit - variant);
    }

    private List<Quest> generate(long period, boolean weekly) {
        int count = weekly ? plugin.config().questWeeklyCount() : plugin.config().questDailyCount();
        if (count <= 0) {
            return List.of();
        }
        count = Math.min(6, count);
        Random random = new Random(period * 1_000_003L + (weekly ? 41L : 7L));
        String prefix = (weekly ? "w" : "d") + period + "-";
        List<Quest> result = new ArrayList<>(count);
        for (int slot = 0; slot < count; slot++) {
            result.add(build(prefix + slot, slot, weekly, period, random));
        }
        return List.copyOf(result);
    }

    private Quest build(String id, int slot, boolean weekly, long period, Random random) {
        if (weekly) {
            return switch (slot % 4) {
                case 1 -> new Quest(id, QuestType.CATCH_TIER, 15 + random.nextInt(11),
                        4 + random.nextInt(2), 0, true, period);
                case 2 -> switch (random.nextInt(3)) {
                    case 1 -> speciesQuest(id, true, period, random);
                    case 2 -> ratingQuest(id, true, period, random);
                    default -> new Quest(id, QuestType.CATCH_WEIGHT, 5 + random.nextInt(4),
                            0, WEEKLY_WEIGHT_TARGET, true, period);
                };
                case 3 -> speciesQuest(id, true, period, random);
                default -> new Quest(id, QuestType.CATCH_FISH, 80 + random.nextInt(41),
                        0, 0, true, period);
            };
        }
        return switch (slot % 4) {
            case 1 -> random.nextBoolean()
                    ? new Quest(id, QuestType.CATCH_TIER, 4 + random.nextInt(5),
                            2 + random.nextInt(2), 0, false, period)
                    : new Quest(id, QuestType.CATCH_WEIGHT, 3 + random.nextInt(3),
                            0, WEIGHT_TARGETS[random.nextInt(WEIGHT_TARGETS.length)], false, period);
            case 2 -> switch (random.nextInt(4)) {
                case 0 -> new Quest(id, QuestType.CATCH_STREAK, 6 + random.nextInt(5),
                        0, 0, false, period);
                case 1 -> new Quest(id, QuestType.CATCH_TIER, 5 + random.nextInt(5),
                        2 + random.nextInt(2), 0, false, period);
                case 2 -> speciesQuest(id, false, period, random);
                default -> ratingQuest(id, false, period, random);
            };
            case 3 -> speciesQuest(id, false, period, random);
            default -> new Quest(id, QuestType.CATCH_FISH, 10 + random.nextInt(11),
                    0, 0, false, period);
        };
    }

    private Quest speciesQuest(String id, boolean weekly, long period, Random random) {
        List<FishSpecies> pool = new ArrayList<>();
        for (FishSpecies species : FishSpecies.values()) {
            if (species.tier() <= 2) {
                pool.add(species);
            }
        }
        FishSpecies species = pool.get(random.nextInt(pool.size()));
        int target = weekly ? 10 + random.nextInt(11) : 3 + random.nextInt(4);
        return new Quest(id, QuestType.CATCH_SPECIES, target, 0, 0, weekly, period,
                species.name(), 0);
    }

    private Quest ratingQuest(String id, boolean weekly, long period, Random random) {
        int target = weekly ? 8 + random.nextInt(9) : 2 + random.nextInt(4);
        return new Quest(id, QuestType.CATCH_RATING, target, 0, 0, weekly, period,
                "", 2);
    }

    private Quest buildAlternative(long period, int slot, int variant) {
        String id = "d" + period + "-" + slot + "-r" + variant;
        Random random = new Random(period * 1_000_003L + 7L
                + slot * 31L + variant * 7_919L);
        return switch (random.nextInt(6)) {
            case 0 -> new Quest(id, QuestType.CATCH_FISH, 10 + random.nextInt(16),
                    0, 0, false, period);
            case 1 -> new Quest(id, QuestType.CATCH_TIER, 4 + random.nextInt(5),
                    2 + random.nextInt(3), 0, false, period);
            case 2 -> new Quest(id, QuestType.CATCH_WEIGHT, 3 + random.nextInt(3),
                    0, WEIGHT_TARGETS[random.nextInt(WEIGHT_TARGETS.length)], false, period);
            case 3 -> new Quest(id, QuestType.CATCH_STREAK, 6 + random.nextInt(5),
                    0, 0, false, period);
            case 4 -> speciesQuest(id, false, period, random);
            default -> ratingQuest(id, false, period, random);
        };
    }
}
