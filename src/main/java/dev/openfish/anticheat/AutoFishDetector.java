package dev.openfish.anticheat;

import dev.openfish.OpenFishPlugin;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A deliberately conservative heuristic. It flags a player only when several
 * completed cast/reel cycles show a very consistent recast delay and the view
 * is almost stationary across those cycles. Both conditions are configurable,
 * and alerts are off by default. The result is a suspicion, not proof, so the
 * alert wording says "might be using".
 *
 * <p>Each cycle is measured as two durations: the <em>reel time</em> from the
 * cast to the catch or manual reel, and the <em>recast time</em> from that
 * catch or reel to the next cast. Recast consistency is what a fishing bot
 * exposes; the reel time is bite-dependent and is reported for context.</p>
 */
public final class AutoFishDetector implements Listener {
    /** Samples older than this are dropped when the next cycle is recorded. */
    public static final long SAMPLE_WINDOW_MILLIS = 60_000L;

    private final OpenFishPlugin plugin;
    private final Map<UUID, Tracker> trackers = new ConcurrentHashMap<>();
    private final Map<UUID, AlertRecord> lastAlerts = new ConcurrentHashMap<>();

    public AutoFishDetector(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Called when a cast starts. If the previous cast ended in a catch or a
     * reel, this closes that cycle and records its reel and recast times.
     */
    public void recordCast(Player player) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Location location = player.getLocation();
        float yaw = location.getYaw();
        float pitch = location.getPitch();
        Tracker tracker = trackers.computeIfAbsent(uuid, ignored -> new Tracker());
        boolean recorded = false;
        synchronized (tracker) {
            if (tracker.pendingReelMs >= 0) {
                long reel = tracker.pendingReelMs;
                long recast = Math.max(0L, now - tracker.pendingReelAt);
                long minReel = plugin.config().autoFishMinIntervalMs();
                long maxRecast = plugin.config().autoFishMaxIntervalMs();
                // A reel shorter than the minimum is an early cancel, and a
                // recast longer than the maximum is a gap rather than a loop.
                // Slow bites are still counted: the recast delay, not the
                // bite length, is what exposes a bot.
                if (reel < minReel || recast > maxRecast) {
                    tracker.skippedCycles++;
                } else {
                    double look = tracker.poseKnown
                            ? movement(tracker.lastCastYaw, tracker.lastCastPitch, yaw, pitch)
                            : 0;
                    tracker.cycles.addLast(new Cycle(now, recast, reel, look));
                    trim(tracker, now);
                    recorded = true;
                }
                tracker.pendingReelMs = -1;
            }
            tracker.castAt = now;
            tracker.lastCastYaw = yaw;
            tracker.lastCastPitch = pitch;
            tracker.poseKnown = true;
            tracker.lastActivityAt = now;
        }
        if (recorded) {
            inspect(player);
        }
    }

    /**
     * Called on a catch or a manual reel. The first end event for a cast sets
     * the reel time; the follow-up REEL_IN after CAUGHT_FISH is ignored
     * because the active cast is already cleared.
     */
    public void recordReel(Player player) {
        UUID uuid = player.getUniqueId();
        Tracker tracker = trackers.get(uuid);
        if (tracker == null) {
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (tracker) {
            if (tracker.castAt <= 0) {
                return;
            }
            tracker.pendingReelMs = Math.max(0L, now - tracker.castAt);
            tracker.pendingReelAt = now;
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
        // Samples are always collected so /openfish debug can show the raw
        // timings while alerts are disabled. Logging follows anticheat.debug on
        // its own; only the alert itself requires alerts to be enabled.
        boolean alertsEnabled = plugin.config().autoFishAlerts();
        boolean debug = plugin.config().autoFishDebug();
        if (!alertsEnabled && !debug) {
            return;
        }

        Evaluation evaluation = evaluate(player.getUniqueId());
        Verdict verdict = evaluation.verdict();
        if (verdict == Verdict.STALE_WINDOW || verdict == Verdict.NOT_ENOUGH_SAMPLES) {
            return;
        }
        if (debug) {
            logMeasurements(player, evaluation.analysis());
        }
        if (!alertsEnabled || verdict != Verdict.ALERT) {
            return;
        }

        lastAlerts.put(player.getUniqueId(), AlertRecord.of(System.currentTimeMillis(),
                evaluation.analysis()));
        Tracker tracker = trackers.get(player.getUniqueId());
        if (tracker != null) {
            synchronized (tracker) {
                tracker.cycles.clear();
            }
        }
        alert(player, String.format(Locale.US, "consistent %.1fs recast, stationary view",
                evaluation.analysis().meanRecastMs() / 1000.0));
    }

    private void logMeasurements(Player player, Analysis analysis) {
        plugin.getLogger().info("[AutoFish] " + player.getName() + " cycles=" + analysis.cycles()
                + " recastMean=" + Math.round(analysis.meanRecastMs()) + "ms"
                + " recastDev=" + Math.round(analysis.recastDeviationMs()) + "ms"
                + " reelMean=" + Math.round(analysis.meanReelMs()) + "ms"
                + " reelDev=" + Math.round(analysis.reelDeviationMs()) + "ms"
                + " look=" + String.format(Locale.US, "%.1f", analysis.lookChange()));
    }

    /**
     * Snapshot of the measurements behind the heuristic. The alert path and
     * /openfish debug both call this, so the command reports exactly what the
     * next cycle is judged on instead of a second, drifting implementation.
     */
    public Analysis analyze(UUID uuid) {
        Tracker tracker = trackers.get(uuid);
        if (tracker == null) {
            return Analysis.empty();
        }
        List<Cycle> cycles;
        long lastActivityAt;
        long skipped;
        synchronized (tracker) {
            cycles = new ArrayList<>(tracker.cycles);
            lastActivityAt = tracker.lastActivityAt;
            skipped = tracker.skippedCycles;
        }
        if (cycles.isEmpty()) {
            return Analysis.empty(lastActivityAt, skipped);
        }

        List<Long> recastValues = new ArrayList<>(cycles.size());
        List<Long> reelValues = new ArrayList<>(cycles.size());
        double lookChange = 0;
        for (Cycle cycle : cycles) {
            recastValues.add(cycle.recastMs());
            reelValues.add(cycle.reelMs());
            lookChange += cycle.lookChange();
        }
        double recastMean = mean(recastValues);
        double reelMean = mean(reelValues);
        return new Analysis(
                cycles.size(),
                recastMean,
                deviation(recastValues, recastMean),
                reelMean,
                deviation(reelValues, reelMean),
                lookChange,
                lastActivityAt,
                skipped,
                List.copyOf(recastValues),
                List.copyOf(reelValues)
        );
    }

    /**
     * The single decision used by both the alert path and /openfish debug.
     * Checks are ordered from the earliest gate to the final alert so the
     * verdict names the first reason an alert would not fire.
     */
    public Evaluation evaluate(UUID uuid) {
        Analysis analysis = analyze(uuid);
        long now = System.currentTimeMillis();
        int required = requiredSamples();
        int limit = sampleLimit();
        AlertRecord lastAlert = lastAlerts.get(uuid);
        long lastAlertAt = lastAlert == null ? 0L : lastAlert.at();
        boolean stale = analysis.cycles() > 0
                && now - analysis.lastEventAt() > SAMPLE_WINDOW_MILLIS;

        Verdict verdict;
        if (stale) {
            verdict = Verdict.STALE_WINDOW;
        } else if (analysis.cycles() < required) {
            verdict = Verdict.NOT_ENOUGH_SAMPLES;
        } else if (analysis.recastDeviationMs() > plugin.config().autoFishMaxDeviationMs()) {
            verdict = Verdict.RECAST_DEVIATION_TOO_HIGH;
        } else if (analysis.lookChange() > plugin.config().autoFishMaxLookChange()) {
            verdict = Verdict.LOOK_CHANGE_TOO_HIGH;
        } else if (!plugin.config().autoFishAlerts()) {
            verdict = Verdict.ALERTS_DISABLED;
        } else if (lastAlertAt != 0 && now - lastAlertAt
                < plugin.config().autoFishAlertCooldownSeconds() * 1000L) {
            verdict = Verdict.ALERT_COOLDOWN;
        } else {
            verdict = Verdict.ALERT;
        }
        return new Evaluation(analysis, verdict, required, limit, lastAlertAt, lastAlert);
    }

    public int requiredSamples() {
        return Math.max(3, plugin.config().autoFishMinCatches());
    }

    public int sampleLimit() {
        return Math.max(plugin.config().autoFishMinCatches() + 1, plugin.config().autoFishSampleSize());
    }

    private void alert(Player player, String checks) {
        Component message = plugin.messages().component("anticheat-alert", Map.of(
                "player", player.getName(),
                "checks", checks
        ));
        boolean sent = false;
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("openfish.alerts")
                    && plugin.stats().alertsEnabled(online.getUniqueId())) {
                online.sendMessage(message);
                sent = true;
            }
        }
        Bukkit.getConsoleSender().sendMessage(message);
        if (!sent) {
            plugin.getLogger().info("AutoFish alert for " + player.getName() + " (" + checks + ")");
        }
    }

    private double movement(float fromYaw, float fromPitch, float toYaw, float toPitch) {
        return Math.abs(normalizeYaw(toYaw - fromYaw)) + Math.abs(toPitch - fromPitch);
    }

    private double normalizeYaw(double yaw) {
        while (yaw > 180) {
            yaw -= 360;
        }
        while (yaw < -180) {
            yaw += 360;
        }
        return yaw;
    }

    private static double mean(List<Long> values) {
        if (values.isEmpty()) {
            return 0;
        }
        double total = 0;
        for (long value : values) {
            total += value;
        }
        return total / values.size();
    }

    private static double deviation(List<Long> values, double mean) {
        if (values.size() < 2) {
            return 0;
        }
        double variance = 0;
        for (long value : values) {
            double delta = value - mean;
            variance += delta * delta;
        }
        return Math.sqrt(variance / (values.size() - 1));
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
        RECAST_DEVIATION_TOO_HIGH,
        LOOK_CHANGE_TOO_HIGH,
        ALERTS_DISABLED,
        ALERT_COOLDOWN,
        ALERT
    }

    /**
     * @param cycles              completed cast/reel cycles in the current window
     * @param meanRecastMs        average catch-or-reel to next-cast delay
     * @param recastDeviationMs   sample standard deviation of the recast delays
     * @param meanReelMs          average cast to catch-or-reel duration
     * @param reelDeviationMs     sample standard deviation of the reel durations
     * @param lookChange          total yaw and pitch movement across the window
     * @param lastEventAt         epoch millis of the newest cast or reel
     * @param skippedCycles       cycles filtered out by the reel/recast range
     * @param recastValues        every recast delay, oldest first, for the debug view
     * @param reelValues          every reel duration, oldest first, for the debug view
     */
    public record Analysis(
            int cycles,
            double meanRecastMs,
            double recastDeviationMs,
            double meanReelMs,
            double reelDeviationMs,
            double lookChange,
            long lastEventAt,
            long skippedCycles,
            List<Long> recastValues,
            List<Long> reelValues
    ) {
        public static Analysis empty() {
            return empty(0, 0);
        }

        public static Analysis empty(long lastEventAt, long skippedCycles) {
            return new Analysis(0, 0, 0, 0, 0, 0, lastEventAt, skippedCycles, List.of(), List.of());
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
            long lastAlertAt,
            AlertRecord lastAlert
    ) {
    }

    /** What triggered the newest alert, kept after the sample window is cleared. */
    public record AlertRecord(
            long at,
            int cycles,
            long recastMeanMs,
            double recastDeviationMs,
            long reelMeanMs,
            double reelDeviationMs,
            double lookChange
    ) {
        static AlertRecord of(long at, Analysis analysis) {
            return new AlertRecord(at, analysis.cycles(),
                    Math.round(analysis.meanRecastMs()), analysis.recastDeviationMs(),
                    Math.round(analysis.meanReelMs()), analysis.reelDeviationMs(),
                    analysis.lookChange());
        }
    }

    private static final class Tracker {
        private final Deque<Cycle> cycles = new ArrayDeque<>();
        private long castAt;
        private float lastCastYaw;
        private float lastCastPitch;
        private boolean poseKnown;
        private long pendingReelMs = -1;
        private long pendingReelAt;
        private long lastActivityAt;
        private long skippedCycles;
    }

    /** Completed cycle: a cast, its reel, and the delay before the next cast. */
    private record Cycle(long at, long recastMs, long reelMs, double lookChange) {
    }
}
