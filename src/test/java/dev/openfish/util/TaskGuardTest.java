package dev.openfish.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The repeating tasks (inventory sweep, autorod check, leaderboard refresh) used
 * to die on the first exception, so junk stopped selling and rods stopped being
 * handed out until the server restarted.
 */
class TaskGuardTest {
    private final Logger logger = quietLogger();

    private static Logger quietLogger() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        return logger;
    }

    @Test
    void exceptionNeverEscapesToTheScheduler() {
        TaskGuard guard = new TaskGuard("test", logger);
        Runnable wrapped = guard.wrap(() -> {
            throw new IllegalStateException("boom");
        });

        assertDoesNotThrow(wrapped::run);
        assertEquals(1, guard.runs());
        assertEquals(1, guard.failures());
        assertTrue(guard.lastRunAt() > 0);
        assertTrue(guard.lastFailureAt() > 0);
    }

    @Test
    void taskKeepsRunningAfterAFailure() {
        TaskGuard guard = new TaskGuard("test", logger);
        List<String> ran = new ArrayList<>();
        Runnable wrapped = guard.wrap(() -> {
            ran.add("run");
            if (ran.size() == 1) {
                throw new IllegalStateException("boom");
            }
        });

        wrapped.run();
        wrapped.run();
        wrapped.run();

        assertEquals(3, ran.size());
        assertEquals(3, guard.runs());
        assertEquals(1, guard.failures());
    }

    @Test
    void aSuccessfulRunIsNotAFailure() {
        TaskGuard guard = new TaskGuard("test", logger);
        guard.wrap(() -> {
        }).run();

        assertEquals(1, guard.runs());
        assertEquals(0, guard.failures());
        assertTrue(guard.healthy(60_000L));
        assertTrue(guard.describe(60_000L).startsWith("alive"));
        assertFalse(guard.describe(60_000L).contains("1 error"));
    }

    @Test
    void failuresAreLoggedAtMostOncePerMinute() {
        List<LogRecord> logged = new ArrayList<>();
        Logger logger = quietLogger();
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                logged.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        TaskGuard guard = new TaskGuard("sweep", logger);
        Runnable failing = guard.wrap(() -> {
            throw new IllegalStateException("boom");
        });

        failing.run();
        failing.run();

        assertEquals(1, logged.size(), "a task failing every tick must not flood the console");
        assertTrue(logged.get(0).getMessage().contains("sweep"));
        assertEquals(2, guard.failures());
    }

    @Test
    void idleGuardIsNotHealthy() {
        TaskGuard guard = new TaskGuard("test", logger);
        assertFalse(guard.healthy(60_000L));
        assertEquals(0, guard.runs());
        assertTrue(guard.describe(60_000L).startsWith("idle"));
    }
}
