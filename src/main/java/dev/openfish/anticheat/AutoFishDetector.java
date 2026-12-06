package dev.openfish.anticheat;

import dev.openfish.OpenFishPlugin;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Two consistency checks over a rolling window of completed cast/reel cycles.
 *
 * <p><b>AutoFish/Cast</b> compares the delay between a reel and the next cast.
 * <b>AutoFish/Reel</b> compares the cast-to-reel time. A check flags when at
 * least {@code anticheat.min-catches} samples exist (default 8) and every
 * sampled interval sits inside a {@code anticheat.tolerance-ticks} window
 * (default 3 ticks, 150 ms). That is what a macro replaying one timing looks
 * like; a human's intervals drift. {@code anticheat.sample-size} (default 15)
 * caps the rolling window, so one human pause clears the check.</p>
 *
 * <p>The result is a suspicion, not proof, so the alert says the player was
 * flagged rather than accusing them. Alerts reach every player with
 * {@code openfish.alerts} who turned them on with {@code /openfish alerts}, and
 * always the console.</p>
 *
 * <p>A manual reel that ends a cast in under
 * {@link #MIN_MANUAL_REEL_MILLIS} is an early cancel: the player is mashing
 * the rod, not fishing. Those cycles are dropped before they reach the window.
 * A catch is always sampled, however fast the bite was, because it arrives as
 * a catch rather than a manual reel; only spam is exempt.</p>
 */
public final class AutoFishDetector implements Listener {
    /** Samples older than this are dropped when the next cycle is recorded. */
    public static final long SAMPLE_WINDOW_MILLIS = 60_000L;
    /**
     * A manual reel sooner than this after the cast is an early cancel: the
     * player is mashing the rod, not fishing. Catches bypass this cutoff, so a
     * fast Lure bite is still sampled; only empty spam cycles are dropped.
     */
    public static final long MIN_MANUAL_REEL_MILLIS = 1_500L;
    public static final long MILLIS_PER_TICK = 50L;
    public static final String CAST_CHECK = "AutoFish (Cast)";
    public static final String REEL_CHECK = "AutoFish (Reel)";
    /**
     * The alert body is fixed in code: the wording, the check names with their
     * hover and the strike bar are the detection result itself, so they cannot
     * be edited out of a config file. Only the shared messages.prefix still
     * leads the line.
     */
    private static final String ALERT_BODY = "<white><player> <gray>failed <checks> <bar>";

    private final OpenFishPlugin plugin;
    private final LongSupplier clock;
    private final Map<UUID, Tracker> trackers = new ConcurrentHashMap<>();
    private final Map<UUID, AlertRecord> lastAlerts = new ConcurrentHashMap<>();
    /** Failed checks accumulated toward the punish bar, per player. */
    private final Map<UUID, Integer> strikes = new ConcurrentHashMap<>();

    public AutoFishDetector(OpenFishPlugin plugin) {
        this(plugin, System::currentTimeMillis);
    }

    /** The clock seam lets a test drive cycles without sleeping. */
    AutoFishDetector(OpenFishPlugin plugin, LongSupplier clock) {
        this.plugin = plugin;
        this.clock = clock;
    }

    /**
     * Called when a cast starts. If the previous cast ended in a catch, or in a
     * manual reel that was not an early cancel, this closes that cycle and
     * records its reel and recast times.
     */
    public void recordCast(Player player) {
        UUID uuid = player.getUniqueId();
        long now = clock.getAsLong();
        Tracker tracker = trackers.computeIfAbsent(uuid, ignored -> new Tracker());
        boolean recorded = false;
        synchronized (tracker) {
            if (tracker.pendingReelMs >= 0) {
                // A catch is a real cycle however fast the bite was. A manual
                // reel under the cutoff is an early cancel: rod spam, not a
                // fishing cycle, so it must not become a sample the replay
                // checks can alert on.
                if (tracker.pendingCatch || tracker.pendingReelMs >= MIN_MANUAL_REEL_MILLIS) {
                    long recast = Math.max(0L, now - tracker.pendingReelAt);
                    tracker.cycles.addLast(new Cycle(now, recast, tracker.pendingReelMs));
                    trim(tracker, now);
                    recorded = true;
                }
                tracker.pendingReelMs = -1;
                tracker.pendingCatch = false;
            }
            tracker.castAt = now;
            tracker.lastActivityAt = now;
        }
        if (recorded) {
            inspect(player);
        }
    }

    /**
     * Called when a cast ends in a catch. A catch is a real fishing cycle
     * however fast the bite was, so it is never treated as rod spam.
     */
    public void recordCatch(Player player) {
        recordEnd(player, true);
    }

    /**
     * Called when a cast ends without a catch: a manual reel, a ground hook or
     * a failed attempt. The first end event for a cast sets the reel time; a
     * second end event for the same cast is ignored because the active cast is
     * already cleared.
     */
    public void recordReel(Player player) {
        recordEnd(player, false);
    }

    private void recordEnd(Player player, boolean caught) {
        Tracker tracker = trackers.get(player.getUniqueId());
        if (tracker == null) {
            return;
        }
        long now = clock.getAsLong();
        synchronized (tracker) {
            if (tracker.castAt <= 0) {
                return;
            }
            tracker.pendingReelMs = Math.max(0L, now - tracker.castAt);
            tracker.pendingReelAt = now;
            tracker.pendingCatch = caught;
            tracker.castAt = 0;
            tracker.lastActivityAt = now;
        }
    }

    private void trim(Tracker tracker, long now) {
        int keep = sampleLimit();
        while (tracker.cycles.size() > keep) {
            tracker.cycles.removeFirst();
        }
        while (!tracker.cycles.isEmpty()
                && now - tracker.cycles.peekFirst().at() > SAMPLE_WINDOW_MILLIS) {
            tracker.cycles.removeFirst();
        }
    }

    private void inspect(Player player) {
        Evaluation evaluation = evaluate(player.getUniqueId());
        if (evaluation.verdict() == Verdict.STALE_WINDOW
                || evaluation.verdict() == Verdict.NOT_ENOUGH_SAMPLES) {
            return;
        }
        if (plugin.config().autoFishDebug()) {
            logMeasurements(player, evaluation);
        }
        if (evaluation.verdict() != Verdict.ALERT) {
            return;
        }
        lastAlerts.put(player.getUniqueId(), AlertRecord.of(clock.getAsLong(), evaluation));
        Tracker tracker = trackers.get(player.getUniqueId());
        if (tracker != null) {
            synchronized (tracker) {
                tracker.cycles.clear();
            }
        }
        int max = maxStrikes();
        int filled = Math.min(max, strikes.merge(player.getUniqueId(), 1, Integer::sum));
        alert(player, evaluation, filled, max);
        if (filled >= max) {
            // The bar is spent once it fills: the next failed check starts
            // from empty, and the configured command runs (when enabled).
            strikes.remove(player.getUniqueId());
            Punishments.run(plugin, plugin.config().anticheatPunishCommand(), player.getName());
        }
    }

    /** Failed checks accumulated toward the punish bar; 0 after a punishment. */
    public int strikes(UUID uuid) {
        return strikes.getOrDefault(uuid, 0);
    }

    public int maxStrikes() {
        return Math.max(1, plugin.config().anticheatStrikes());
    }

    private void logMeasurements(Player player, Evaluation evaluation) {
        Analysis analysis = evaluation.analysis();
        plugin.getLogger().info("[AutoFish] " + player.getName()
                + " cycles=" + analysis.cycles()
                + " castSpread=" + analysis.castSpreadMs() + "ms"
                + " castMean=" + analysis.castMeanMs() + "ms"
                + " reelSpread=" + analysis.reelSpreadMs() + "ms"
                + " reelMean=" + analysis.reelMeanMs() + "ms"
                + " tolerance=" + evaluation.toleranceMs() + "ms"
                + " verdict=" + evaluation.verdict());
    }

    /**
     * Snapshot of the measurements behind both checks. The alert path and
     * /openfish debug call this, so the command reports exactly the samples the
     * next cycle is judged on.
     */
    public Analysis analyze(UUID uuid) {
        Tracker tracker = trackers.get(uuid);
        if (tracker == null) {
            return Analysis.empty();
        }
        List<Cycle> cycles;
        long lastActivityAt;
        synchronized (tracker) {
            cycles = new ArrayList<>(tracker.cycles);
            lastActivityAt = tracker.lastActivityAt;
        }
        if (cycles.isEmpty()) {
            return Analysis.empty(lastActivityAt);
        }

        List<Long> recastValues = new ArrayList<>(cycles.size());
        List<Long> reelValues = new ArrayList<>(cycles.size());
        for (Cycle cycle : cycles) {
            recastValues.add(cycle.recastMs());
            reelValues.add(cycle.reelMs());
        }
        return new Analysis(
                cycles.size(),
                spread(recastValues),
                mean(recastValues),
                spread(reelValues),
                mean(reelValues),
                lastActivityAt,
                List.copyOf(recastValues),
                List.copyOf(reelValues)
        );
    }

    /**
     * The single decision used by both the alert path and /openfish debug.
     * Gates run from the earliest condition to the alert so the verdict names
     * the first reason an alert would not fire.
     */
    public Evaluation evaluate(UUID uuid) {
        Analysis analysis = analyze(uuid);
        long now = clock.getAsLong();
        int required = requiredSamples();
        int limit = sampleLimit();
        long tolerance = toleranceMs();
        AlertRecord lastAlert = lastAlerts.get(uuid);
        long lastAlertAt = lastAlert == null ? 0L : lastAlert.at();
        boolean stale = analysis.cycles() > 0
                && now - analysis.lastEventAt() > SAMPLE_WINDOW_MILLIS;

        Check cast = check(CAST_CHECK, analysis.recastValues(), required, tolerance);
        Check reel = check(REEL_CHECK, analysis.reelValues(), required, tolerance);

        Verdict verdict;
        if (stale) {
            verdict = Verdict.STALE_WINDOW;
        } else if (analysis.cycles() < required) {
            verdict = Verdict.NOT_ENOUGH_SAMPLES;
        } else if (!cast.flagged() && !reel.flagged()) {
            verdict = Verdict.NO_MATCH;
        } else if (lastAlertAt != 0 && now - lastAlertAt
                < plugin.config().autoFishAlertCooldownSeconds() * 1000L) {
            verdict = Verdict.ALERT_COOLDOWN;
        } else {
            verdict = Verdict.ALERT;
        }
        return new Evaluation(analysis, verdict, required, limit, tolerance,
                lastAlertAt, lastAlert, cast, reel);
    }

    private static Check check(String name, List<Long> samples, int required, long tolerance) {
        long spread = spread(samples);
        return new Check(name, samples.size(), spread, deviation(samples), tolerance,
                samples.size() >= required && spread <= tolerance);
    }

    /** Sample standard deviation (n-1), the number the alert hover reports. */
    private static long deviation(List<Long> values) {
        if (values.size() < 2) {
            return 0L;
        }
        double mean = 0;
        for (long value : values) {
            mean += value;
        }
        mean /= values.size();
        double variance = 0;
        for (long value : values) {
            double delta = value - mean;
            variance += delta * delta;
        }
        return Math.round(Math.sqrt(variance / (values.size() - 1)));
    }

    /** Largest difference between the sampled intervals; 0 for one sample. */
    private static long spread(List<Long> values) {
        if (values.isEmpty()) {
            return 0L;
        }
        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;
        for (long value : values) {
            min = Math.min(min, value);
            max = Math.max(max, value);
        }
        return max - min;
    }

    private static long mean(List<Long> values) {
        if (values.isEmpty()) {
            return 0L;
        }
        long total = 0;
        for (long value : values) {
            total += value;
        }
        return total / values.size();
    }

    public int requiredSamples() {
        return Math.max(3, plugin.config().autoFishMinCatches());
    }

    public int sampleLimit() {
        return Math.max(plugin.config().autoFishMinCatches() + 1, plugin.config().autoFishSampleSize());
    }

    /** The window both checks allow, in milliseconds (ticks are 50 ms). */
    public long toleranceMs() {
        return plugin.config().autoFishToleranceTicks() * MILLIS_PER_TICK;
    }

    private void alert(Player player, Evaluation evaluation, int filled, int max) {
        Component message = plugin.messages().prefixed(plugin.messages().parse(ALERT_BODY
                .replace("<player>", player.getName())
                .replace("<checks>", evaluation.checksMiniMessage())
                .replace("<bar>", bar(filled, max))));
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("openfish.alerts")
                    && plugin.stats().alertsEnabled(online.getUniqueId())) {
                online.sendMessage(message);
            }
        }
        Bukkit.getConsoleSender().sendMessage(message);
    }

    /** The strike bar: dark grey until a failed check turns a segment blue. */
    private static String bar(int filled, int max) {
        StringBuilder bar = new StringBuilder("<dark_gray>[</dark_gray>");
        for (int index = 0; index < max; index++) {
            bar.append(index < filled
                    ? "<color:#38bdf8>|</color>"
                    : "<dark_gray>|</dark_gray>");
        }
        return bar.append("<dark_gray>]</dark_gray>").toString();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        trackers.remove(uuid);
        lastAlerts.remove(uuid);
    }

    /** The first gate that would stop an alert, or {@link #ALERT}. */
    public enum Verdict {
        STALE_WINDOW,
        NOT_ENOUGH_SAMPLES,
        NO_MATCH,
        ALERT_COOLDOWN,
        ALERT
    }

    /**
     * @param cycles       completed cast/reel cycles in the current window
     * @param castSpreadMs spread of the recast delays (reel to next cast)
     * @param castMeanMs   average recast delay
     * @param reelSpreadMs spread of the cast-to-reel times
     * @param reelMeanMs   average cast-to-reel time
     * @param lastEventAt  epoch millis of the newest cast or reel
     * @param recastValues every recast delay, oldest first, for the debug view
     * @param reelValues   every reel duration, oldest first, for the debug view
     */
    public record Analysis(
            int cycles,
            long castSpreadMs,
            long castMeanMs,
            long reelSpreadMs,
            long reelMeanMs,
            long lastEventAt,
            List<Long> recastValues,
            List<Long> reelValues
    ) {
        public static Analysis empty() {
            return empty(0L);
        }

        public static Analysis empty(long lastEventAt) {
            return new Analysis(0, 0, 0, 0, 0, lastEventAt, List.of(), List.of());
        }
    }

    /**
     * One live check: how many samples it has, how tightly they bunch, its
     * standard deviation and the window it allows. {@code flagged} is true only
     * with enough samples.
     */
    public record Check(String name, int samples, long spreadMs, long deviationMs,
                        long toleranceMs, boolean flagged) {
        /** Hover text for the check name in the alert. */
        public String hoverText() {
            return "Std dev " + deviationMs + "ms over " + samples + " samples";
        }
    }

    /**
     * @param lastAlert the measurements of the newest alert, or null when none fired
     */
    public record Evaluation(
            Analysis analysis,
            Verdict verdict,
            int requiredSamples,
            int sampleLimit,
            long toleranceMs,
            long lastAlertAt,
            AlertRecord lastAlert,
            Check cast,
            Check reel
    ) {
        /** Names of the checks that match, for the plain debug view. */
        public String checksText() {
            List<String> names = new ArrayList<>(2);
            if (cast.flagged()) {
                names.add(cast.name());
            }
            if (reel.flagged()) {
                names.add(reel.name());
            }
            return String.join(" + ", names);
        }

        /**
         * The alert copy of the check names: Openfish blue, with that check's
         * standard deviation on hover.
         */
        public String checksMiniMessage() {
            StringBuilder text = new StringBuilder();
            for (Check check : new Check[]{cast, reel}) {
                if (!check.flagged()) {
                    continue;
                }
                if (!text.isEmpty()) {
                    text.append("<dark_gray> + </dark_gray>");
                }
                text.append("<hover:show_text:'").append(check.hoverText()).append("'>")
                        .append("<color:#38bdf8>").append(check.name()).append("</color></hover>");
            }
            return text.toString();
        }
    }

    /** What triggered the newest alert, kept after the sample window is cleared. */
    public record AlertRecord(
            long at,
            int cycles,
            String checks,
            long castSpreadMs,
            long reelSpreadMs
    ) {
        static AlertRecord of(long at, Evaluation evaluation) {
            return new AlertRecord(at, evaluation.analysis().cycles(), evaluation.checksText(),
                    evaluation.analysis().castSpreadMs(), evaluation.analysis().reelSpreadMs());
        }
    }

    private static final class Tracker {
        private final Deque<Cycle> cycles = new ArrayDeque<>();
        private long castAt;
        private long pendingReelMs = -1;
        private long pendingReelAt;
        private boolean pendingCatch;
        private long lastActivityAt;
    }

    /** Completed cycle: a cast, its reel, and the delay before the next cast. */
    private record Cycle(long at, long recastMs, long reelMs) {
    }
}
