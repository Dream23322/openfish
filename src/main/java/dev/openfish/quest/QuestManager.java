package dev.openfish.quest;

import dev.openfish.OpenFishPlugin;
import dev.openfish.fishing.Catch;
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
 * simply not read again. {@link #tick()} runs from the plugin scheduler and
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

    public int completedCount(PlayerStats stats) {
        int done = 0;
        for (Quest quest : active()) {
            if (progress(stats, quest).completed()) {
                done++;
            }
        }
        return done;
    }

    /** First quest that is not complete yet, or null when the board is clear. */
    public Quest nextUnfinished(PlayerStats stats) {
        for (Quest quest : active()) {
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
        int completed = 0;
        for (Quest quest : active()) {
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
            progress = Math.min(quest.target(), progress);
            boolean done = progress >= quest.target();
            stats.setQuestState(quest.id(), progress, done);
            plugin.stats().markDirty();
            if (done) {
                complete(player, stats, quest);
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
        for (Quest quest : active()) {
            ids.add(quest.id());
        }
        if (stats.retainQuests(ids)) {
            plugin.stats().markDirty();
            return true;
        }
        return false;
    }

    private void complete(Player player, PlayerStats stats, Quest quest) {
        long coins = rewardCoins(quest);
        long xp = rewardXp(quest);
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
                "quest", description(quest),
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

    public long rewardCoins(Quest quest) {
        return Math.max(0L, quest.weekly()
                ? plugin.config().questWeeklyRewardCoins()
                : plugin.config().questDailyRewardCoins());
    }

    public long rewardXp(Quest quest) {
        return Math.max(0L, quest.weekly()
                ? plugin.config().questWeeklyRewardXp()
                : plugin.config().questDailyRewardXp());
    }

    /** One-line quest name, built from the configurable message text. */
    public String description(Quest quest) {
        return switch (quest.type()) {
            case CATCH_FISH -> plugin.messages().plain("quest-desc-catch",
                    Map.of("target", Integer.toString(quest.target())));
            case CATCH_TIER -> plugin.messages().plain("quest-desc-tier",
                    Map.of("target", Integer.toString(quest.target()),
                            "tier", Integer.toString(quest.tier())));
            case CATCH_WEIGHT -> plugin.messages().plain("quest-desc-weight",
                    Map.of("target", Integer.toString(quest.target()),
                            "kg", kg(quest.minKg())));
            case CATCH_STREAK -> plugin.messages().plain("quest-desc-streak",
                    Map.of("target", Integer.toString(quest.target())));
        };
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
            return switch (slot % 3) {
                case 1 -> new Quest(id, QuestType.CATCH_TIER, 15 + random.nextInt(11),
                        4 + random.nextInt(2), 0, true, period);
                case 2 -> new Quest(id, QuestType.CATCH_WEIGHT, 5 + random.nextInt(4),
                        0, WEEKLY_WEIGHT_TARGET, true, period);
                default -> new Quest(id, QuestType.CATCH_FISH, 80 + random.nextInt(41),
                        0, 0, true, period);
            };
        }
        return switch (slot % 3) {
            case 1 -> random.nextBoolean()
                    ? new Quest(id, QuestType.CATCH_TIER, 4 + random.nextInt(5),
                            2 + random.nextInt(2), 0, false, period)
                    : new Quest(id, QuestType.CATCH_WEIGHT, 3 + random.nextInt(3),
                            0, WEIGHT_TARGETS[random.nextInt(WEIGHT_TARGETS.length)], false, period);
            case 2 -> random.nextBoolean()
                    ? new Quest(id, QuestType.CATCH_STREAK, 6 + random.nextInt(5),
                            0, 0, false, period)
                    : new Quest(id, QuestType.CATCH_TIER, 5 + random.nextInt(5),
                            2 + random.nextInt(2), 0, false, period);
            default -> new Quest(id, QuestType.CATCH_FISH, 10 + random.nextInt(11),
                    0, 0, false, period);
        };
    }
}
