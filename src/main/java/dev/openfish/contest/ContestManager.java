package dev.openfish.contest;

import dev.openfish.OpenFishPlugin;
import dev.openfish.fishing.Catch;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import dev.openfish.util.TaskGuard;
import dev.openfish.util.UiSound;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * An admin-triggered, time-boxed fishing contest: whoever catches the most
 * fish before the timer runs out wins a configurable coin and XP prize.
 *
 * <p>The contest is deliberately in-memory and lightweight; it is a social
 * moment a server can start when players are around, not a permanent event
 * system. Scores break ties by total weight and then by name.</p>
 */
public final class ContestManager {
    private static final long TICK_TICKS = 20L;

    private final OpenFishPlugin plugin;
    private final TaskGuard guard;
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    private BukkitTask task;
    private boolean running;
    private long endsAtTick;
    private int durationSeconds;

    public ContestManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.guard = new TaskGuard("fishing contest", plugin.getLogger());
    }

    public record Standing(UUID playerId, String name, int fish, double totalWeight, double biggestKg) {
    }

    private static final class Entry {
        private final UUID playerId;
        private String name;
        private int fish;
        private double totalWeight;
        private double biggestKg;

        private Entry(UUID playerId, String name) {
            this.playerId = playerId;
            this.name = name;
        }

        private void add(double kg) {
            fish++;
            totalWeight += Math.max(0.0, kg);
            biggestKg = Math.max(biggestKg, kg);
        }
    }

    public boolean enabled() {
        return plugin.config().contestEnabled();
    }

    public boolean isRunning() {
        return running;
    }

    public long secondsLeft() {
        if (!running) {
            return 0;
        }
        long ticks = Math.max(0, endsAtTick - Bukkit.getCurrentTick());
        return (ticks + 19L) / 20L;
    }

    /** Starts a contest for the default configured duration. */
    public boolean start(CommandSender sender) {
        return start(sender, plugin.config().contestDefaultSeconds(), true);
    }

    /** Starts a contest with an explicit duration in seconds. */
    public boolean start(CommandSender sender, int seconds) {
        return start(sender, seconds, false);
    }

    private boolean start(CommandSender sender, int seconds, boolean defaultDuration) {
        if (!enabled()) {
            plugin.messages().send(sender, "contest-disabled", Map.of());
            return false;
        }
        if (running) {
            plugin.messages().send(sender, "contest-running", Map.of());
            return false;
        }
        int safeSeconds = Math.max(10, Math.min(3600, seconds));
        entries.clear();
        durationSeconds = safeSeconds;
        endsAtTick = Bukkit.getCurrentTick() + safeSeconds * 20L;
        running = true;
        startTask();
        String starter = sender.getName();
        Map<String, String> placeholders = Map.of(
                "player", starter,
                "seconds", Integer.toString(safeSeconds),
                "coins", Fmt.coins(plugin.config().contestRewardCoins()),
                "xp", Fmt.number(plugin.config().contestRewardXp())
        );
        Bukkit.broadcast(plugin.messages().prefixed(
                plugin.messages().component("contest-started", placeholders)));
        if (sender instanceof Player player) {
            plugin.sounds().play(player, UiSound.OUTSTANDING);
        }
        plugin.getLogger().info("Fishing contest started by " + starter + " for "
                + safeSeconds + "s" + (defaultDuration ? " (default duration)" : ""));
        return true;
    }

    private void startTask() {
        stopTask();
        task = Bukkit.getScheduler().runTaskTimer(plugin, guard.wrap(this::check),
                TICK_TICKS, TICK_TICKS);
    }

    private void stopTask() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    /** Called by the scheduler while a contest is active. */
    public void check() {
        if (running && Bukkit.getCurrentTick() >= endsAtTick) {
            finish();
        }
    }

    /** Stops an active contest early and announces its result. */
    public boolean stop(CommandSender sender) {
        if (!running) {
            plugin.messages().send(sender, "contest-none", Map.of());
            return false;
        }
        finish();
        return true;
    }

    /** Records a fish for the active contest; junk and cancelled catches are ignored. */
    public void recordCatch(Player player, Catch caught) {
        if (!running || player == null || caught == null) {
            return;
        }
        entries.computeIfAbsent(player.getUniqueId(), id -> new Entry(id, player.getName()))
                .add(caught.weightKg());
    }

    /** Current standings, best first. */
    public List<Standing> standings() {
        List<Standing> standings = new ArrayList<>(entries.size());
        for (Entry entry : entries.values()) {
            standings.add(new Standing(entry.playerId, entry.name, entry.fish,
                    entry.totalWeight, entry.biggestKg));
        }
        standings.sort(Comparator.comparingInt(Standing::fish).reversed()
                .thenComparing(Comparator.comparingDouble(Standing::totalWeight).reversed())
                .thenComparing(Standing::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(standings);
    }

    public void sendStatus(CommandSender sender) {
        if (!running) {
            plugin.messages().send(sender, "contest-none", Map.of());
            return;
        }
        plugin.messages().send(sender, "contest-status-header", Map.of(
                "time", formatDuration(secondsLeft()),
                "fish", Integer.toString(entries.values().stream().mapToInt(e -> e.fish).sum()),
                "players", Integer.toString(entries.size())
        ));
        List<Standing> standings = standings();
        if (standings.isEmpty()) {
            plugin.messages().send(sender, "contest-status-empty", Map.of());
            return;
        }
        int shown = Math.min(3, standings.size());
        for (int index = 0; index < shown; index++) {
            Standing standing = standings.get(index);
            plugin.messages().send(sender, "contest-status-entry", Map.of(
                    "rank", Integer.toString(index + 1),
                    "player", standing.name(),
                    "fish", Integer.toString(standing.fish()),
                    "weight", Fmt.kg(standing.totalWeight())
            ));
        }
    }

    private void finish() {
        if (!running) {
            return;
        }
        running = false;
        stopTask();
        List<Standing> standings = standings();
        if (standings.isEmpty()) {
            Bukkit.broadcast(plugin.messages().prefixed(
                    plugin.messages().component("contest-finished-empty", Map.of())));
            reset();
            return;
        }
        Standing winner = standings.get(0);
        long coins = Math.max(0L, plugin.config().contestRewardCoins());
        long xp = Math.max(0L, plugin.config().contestRewardXp());
        Player online = Bukkit.getPlayer(winner.playerId());
        if (online != null && online.isOnline()) {
            if (coins > 0) {
                plugin.api().addCoins(online, coins);
            }
            if (xp > 0) {
                plugin.api().addFishingXp(online, xp);
            }
            plugin.sounds().play(online, UiSound.OUTSTANDING);
        }
        Map<String, String> placeholders = Map.of(
                "player", winner.name(),
                "fish", Integer.toString(winner.fish()),
                "weight", Fmt.kg(winner.totalWeight()),
                "coins", Fmt.coins(coins),
                "xp", Fmt.number(xp)
        );
        Bukkit.broadcast(plugin.messages().prefixed(
                plugin.messages().component("contest-finished", placeholders)));
        plugin.getLogger().info("Fishing contest finished: " + winner.name() + " won with "
                + winner.fish() + " fish (" + Fmt.kg(winner.totalWeight()) + ")");
        reset();
    }

    private void reset() {
        entries.clear();
        durationSeconds = 0;
        endsAtTick = 0L;
    }

    /** Cancels the timer when the plugin disables; no result is broadcast. */
    public void shutdown() {
        running = false;
        stopTask();
        reset();
    }

    public static String formatDuration(long seconds) {
        long safe = Math.max(0L, seconds);
        long minutes = safe / 60L;
        long remainder = safe % 60L;
        if (minutes <= 0) {
            return remainder + "s";
        }
        return remainder == 0 ? minutes + "m" : minutes + "m " + remainder + "s";
    }
}
