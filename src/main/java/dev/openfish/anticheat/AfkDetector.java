package dev.openfish.anticheat;

import dev.openfish.OpenFishPlugin;
import dev.openfish.spot.Spot;
import dev.openfish.util.UiSound;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Watches players who keep fishing in an OpenFish spot. A session survives
 * catches and recasts: only real movement resets the idle clock, so a player
 * (or autofisher) that never moves still accumulates AFK time while catching.
 * The session ends when the bobber and the player are out of a spot, or when
 * no cast or reel happens inside the recast window.
 */
public final class AfkDetector implements Listener {
    private static final double MOVE_EPSILON = 1.0E-4;
    private static final long CHECK_INTERVAL_TICKS = 20L;
    /** Time after a reel during which the next cast continues the same session. */
    private static final long RECAST_GRACE_MILLIS = 30_000L;

    private final OpenFishPlugin plugin;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    /** AFK kicks accumulated toward the punish command, per player. */
    private final Map<UUID, Integer> kicks = new ConcurrentHashMap<>();
    private BukkitTask task;

    public AfkDetector(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    public void startTask() {
        if (task != null) {
            task.cancel();
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick,
                CHECK_INTERVAL_TICKS, CHECK_INTERVAL_TICKS);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Session session = sessions.get(event.getPlayer().getUniqueId());
        if (session == null || !moved(event.getFrom(), event.getTo())) {
            return;
        }
        session.movedAt = System.currentTimeMillis();
        cancelWarning(event.getPlayer(), session);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        if (event.getState() == PlayerFishEvent.State.FISHING) {
            Session session = sessions.get(uuid);
            if (session == null) {
                sessions.put(uuid, new Session(event.getHook(), now));
            } else {
                // A recast is not movement, and a catch is not movement either:
                // the same session keeps running so an autofisher that casts
                // and catches forever still reaches the AFK warning.
                session.hook = event.getHook();
                session.lastCastAt = now;
            }
            return;
        }
        Session session = sessions.get(uuid);
        if (session != null) {
            session.lastReelAt = now;
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        long idleMillis = plugin.config().afkMinutes() * 60_000L;
        for (Player player : Bukkit.getOnlinePlayers()) {
            Session session = sessions.get(player.getUniqueId());
            if (session == null) {
                continue;
            }
            if (!active(player, session, now)) {
                sessions.remove(player.getUniqueId());
                cancelWarning(player, session);
                continue;
            }
            if (session.warnedAt == 0 && now - session.movedAt >= idleMillis) {
                warn(player, session);
            }
        }
    }

    private void warn(Player player, Session session) {
        long graceMillis = plugin.config().afkGraceSeconds() * 1000L;
        session.warnedAt = System.currentTimeMillis();
        session.kickAt = session.warnedAt + graceMillis;
        player.showTitle(Title.title(
                plugin.messages().component("afk-title", Map.of()),
                plugin.messages().component("afk-subtitle", Map.of(
                        "seconds", Integer.toString(plugin.config().afkGraceSeconds())
                )),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(graceMillis), Duration.ofMillis(400))
        ));
        plugin.sounds().play(player, UiSound.ERROR);
        session.kickTask = Bukkit.getScheduler().runTaskLater(plugin,
                () -> kick(player, session), Math.max(1L, graceMillis / 50L));
    }

    private void kick(Player player, Session session) {
        session.kickTask = null;
        if (sessions.get(player.getUniqueId()) != session) {
            return;
        }
        sessions.remove(player.getUniqueId());
        if (!player.isOnline()) {
            return;
        }
        player.kick(plugin.messages().component("afk-kick", Map.of()));
        recordKick(player);
    }

    /**
     * Counts AFK kicks and runs the configured command on the limit. Called
     * after the kick, so the ban command can name a player who is already
     * offline; package-private so the limit is testable without a scheduler.
     */
    void recordKick(Player player) {
        int count = kicks.merge(player.getUniqueId(), 1, Integer::sum);
        if (count < plugin.config().afkKicksBeforePunish()) {
            return;
        }
        kicks.remove(player.getUniqueId());
        Punishments.run(plugin, plugin.config().anticheatAfkPunishCommand(), player.getName());
    }

    /** AFK kicks since the last AFK punishment. */
    public int kicks(UUID uuid) {
        return kicks.getOrDefault(uuid, 0);
    }

    private void cancelWarning(Player player, Session session) {
        if (session.kickTask != null) {
            session.kickTask.cancel();
            session.kickTask = null;
        }
        if (session.warnedAt == 0) {
            return;
        }
        session.warnedAt = 0;
        session.kickAt = 0;
        if (player.isOnline()) {
            player.clearTitle();
        }
    }

    /**
     * Read-only view for /openfish debug. It never ends a session or cancels a
     * warning; the ticking task remains the only thing that expires one.
     */
    public Status status(Player player) {
        boolean worldDisabled = plugin.config().isWorldDisabled(player.getWorld().getName());
        Spot playerSpot = plugin.spots().findAt(player.getLocation());
        Session session = sessions.get(player.getUniqueId());
        if (session == null) {
            return new Status(false, false, false, 0, 0,
                    null, spotName(playerSpot), false, worldDisabled);
        }
        boolean hookValid = session.hook != null && session.hook.isValid();
        Spot hookSpot = hookValid ? plugin.spots().findAtBobber(session.hook.getLocation()) : null;
        long now = System.currentTimeMillis();
        long graceRemaining = session.warnedAt == 0 ? 0 : Math.max(0, session.kickAt - now);
        return new Status(true, session.warnedAt != 0, hookValid, now - session.movedAt, graceRemaining,
                spotName(hookSpot), spotName(playerSpot), active(player, session, now), worldDisabled);
    }

    private static String spotName(Spot spot) {
        return spot == null ? null : spot.name();
    }

    /**
     * @param session              a cast is currently being tracked
     * @param warned               the AFK title was shown and a kick is scheduled
     * @param hookValid            the tracked bobber still exists
     * @param idleMillis           time since the last real position change
     * @param graceRemainingMillis time left before the scheduled kick
     * @param hookSpot             spot at the bobber, when inside one
     * @param playerSpot           spot at the player, when inside one
     * @param inFishingArea        the same area test the ticking task uses
     * @param worldDisabled        OpenFish is disabled in the player's world
     */
    public record Status(
            boolean session,
            boolean warned,
            boolean hookValid,
            long idleMillis,
            long graceRemainingMillis,
            String hookSpot,
            String playerSpot,
            boolean inFishingArea,
            boolean worldDisabled
    ) {
    }

    /**
     * The session lives while the bobber is in a spot, and for a short window
     * after a reel so the next cast keeps the same idle clock instead of
     * looking like the player stopped fishing.
     */
    private boolean active(Player player, Session session, long now) {
        if (plugin.config().isWorldDisabled(player.getWorld().getName())) {
            return false;
        }
        FishHook hook = session.hook;
        if (hook != null && hook.isValid()
                && plugin.spots().findAtBobber(hook.getLocation()) != null) {
            return true;
        }
        // A shore fisher is briefly outside every spot between casts; the
        // recency check keeps that gap from ending the session and resetting
        // the idle clock after each catch.
        return now - Math.max(session.lastCastAt, session.lastReelAt) <= RECAST_GRACE_MILLIS;
    }

    /**
     * Head rotation is not movement; only a real position change resets the
     * idle clock, so a player who turns to look around while casting is still
     * treated as AFK.
     */
    private boolean moved(Location from, Location to) {
        if (from == null || to == null) {
            return false;
        }
        if (from.getWorld() != to.getWorld()) {
            return true;
        }
        return Math.abs(from.getX() - to.getX()) > MOVE_EPSILON
                || Math.abs(from.getY() - to.getY()) > MOVE_EPSILON
                || Math.abs(from.getZ() - to.getZ()) > MOVE_EPSILON;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Session session = sessions.remove(event.getPlayer().getUniqueId());
        if (session != null) {
            cancelWarning(event.getPlayer(), session);
        }
    }

    private static final class Session {
        private FishHook hook;
        private long movedAt;
        private long lastCastAt;
        private long lastReelAt;
        private long warnedAt;
        /** Wall-clock deadline of the scheduled kick, kept for debug output. */
        private long kickAt;
        private BukkitTask kickTask;

        private Session(FishHook hook, long now) {
            this.hook = hook;
            this.movedAt = now;
            this.lastCastAt = now;
        }
    }
}
