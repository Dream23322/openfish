package dev.openfish.util;

import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Wrapper for OpenFish's repeating tasks.
 *
 * <p>A scheduler task that throws can stop repeating, which leaves the plugin
 * silently half-dead: no rod is ever handed out again, or fish and junk stop
 * aging. Every repeating body therefore runs through a guard that records the
 * failure, keeps the task alive and logs the stack trace at most once a minute
 * so a task that fails every tick cannot flood the console. The counters are
 * exposed so {@code /openfish debug} can show whether the background work is
 * still running.</p>
 */
public final class TaskGuard {
    private static final long LOG_INTERVAL_MILLIS = 60_000L;

    private final String name;
    private final Logger logger;
    private final AtomicLong runs = new AtomicLong();
    private final AtomicLong failures = new AtomicLong();
    private volatile long lastRunAt;
    private volatile long lastFailureAt;
    private volatile long lastLoggedAt;

    public TaskGuard(String name, Logger logger) {
        this.name = name;
        this.logger = logger;
    }

    /** Wraps a repeating body so a runtime failure never escapes to the scheduler. */
    public Runnable wrap(Runnable body) {
        return () -> {
            lastRunAt = System.currentTimeMillis();
            runs.incrementAndGet();
            try {
                body.run();
            } catch (RuntimeException exception) {
                failures.incrementAndGet();
                lastFailureAt = System.currentTimeMillis();
                long now = lastFailureAt;
                if (now - lastLoggedAt >= LOG_INTERVAL_MILLIS) {
                    lastLoggedAt = now;
                    logger.log(Level.WARNING,
                            "OpenFish task '" + name + "' failed and kept running", exception);
                }
            }
        };
    }

    public String name() {
        return name;
    }

    public long runs() {
        return runs.get();
    }

    public long failures() {
        return failures.get();
    }

    public long lastRunAt() {
        return lastRunAt;
    }

    public long lastFailureAt() {
        return lastFailureAt;
    }

    /** True when the task has run at least once and run again within the window. */
    public boolean healthy(long windowMillis) {
        return lastRunAt > 0 && System.currentTimeMillis() - lastRunAt <= windowMillis;
    }

    /** Short status text for the debug overview, for example {@code alive, 120 runs, 0 errors}. */
    public String describe(long windowMillis) {
        return (healthy(windowMillis) ? "alive" : "idle")
                + ", " + runs.get() + " runs, " + failures.get() + " error(s)";
    }
}
