package dev.openfish.feedback;

import dev.openfish.OpenFishPlugin;
import dev.openfish.api.CustomRodView;
import dev.openfish.rod.RodRank;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * The ambient progression HUD: one Adventure boss bar per player.
 *
 * <p>The bar shows level completion, the current streak multiplier and the
 * colour of the player's {@link RodRank}. It appears whenever XP changes,
 * flashes for level and rank ups, and hides itself after
 * {@code feedback.boss-bar-seconds} (or stays until logout when that is 0).</p>
 *
 * <p>Boss bars are client-side. A server or test platform without Adventure
 * boss-bar support must not break fishing, so the first failure disables
 * rendering for this process and is logged once. The pure model still has
 * tests; only drawing is skipped.</p>
 */
public final class ProgressionBarManager implements Listener {
    private static final long FLASH_TICKS = 60L;

    private final OpenFishPlugin plugin;
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, BukkitTask> hideTasks = new HashMap<>();
    private final Map<UUID, BukkitTask> flashTasks = new HashMap<>();
    private boolean clientSupported = true;

    public ProgressionBarManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    /** Rebuilds the progress line, shows the bar and starts its hide timer. */
    public void update(Player player) {
        if (player == null) {
            return;
        }
        if (!plugin.config().bossBarEnabled()) {
            hide(player);
            return;
        }
        refresh(player);
        scheduleHide(player);
    }

    /**
     * Rebuilds and shows the bar without resetting its hide deadline. The
     * level-up flash uses this after its three seconds so a configured
     * eight-second bar does not linger for eleven.
     */
    private void refresh(Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        CustomRodView rod = plugin.rods().getCustomRod(player);
        ProgressionBarModel.View view = view(stats, rod);
        BossBar bar = bar(player, rod);
        Component name = plugin.messages().component(view.messageKey(), view.placeholders());
        if (plugin.config().bossBarStreak() && stats.currentStreak() > 0) {
            name = name.append(plugin.messages().component("boss-bar-streak", view.placeholders()));
        }
        bar.name(name);
        bar.progress(view.progress());
        bar.color(RodRank.forLevel(rod.level(), rod.maxLevel()).bossBarColor());
        show(player, bar);
    }

    /** Flashes a level-up or rank-up line, then returns to the progress line. */
    public void levelUp(Player player, int oldLevel, int newLevel) {
        if (player == null || newLevel <= oldLevel || !plugin.config().bossBarEnabled()) {
            return;
        }
        int max = plugin.rods().maxLevel();
        RodRank oldRank = RodRank.forLevel(oldLevel, max);
        RodRank newRank = RodRank.forLevel(newLevel, max);
        if (newRank != oldRank) {
            flash(player, "boss-bar-rank-up", Map.of(
                    "rank", newRank.displayName(),
                    "level", Integer.toString(newLevel)
            ));
        } else {
            flash(player, "boss-bar-level-up", Map.of(
                    "level", Integer.toString(newLevel),
                    "reward", plugin.rods().levelUpReward(oldLevel, newLevel,
                            plugin.rods().getCustomRod(player).prestige())
            ));
        }
    }

    private void flash(Player player, String key, Map<String, String> placeholders) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        CustomRodView rod = plugin.rods().getCustomRod(player);
        BossBar bar = bar(player, rod);
        bar.name(plugin.messages().component(key, placeholders));
        bar.progress(view(stats, rod).progress());
        bar.color(RodRank.forLevel(rod.level(), rod.maxLevel()).bossBarColor());
        show(player, bar);
        // update() normally scheduled this already; only a standalone flash
        // needs to start the timer itself. Never extend the existing deadline.
        if (!hideTasks.containsKey(player.getUniqueId())) {
            scheduleHide(player);
        }
        cancel(flashTasks.remove(player.getUniqueId()));
        flashTasks.put(player.getUniqueId(), Bukkit.getScheduler().runTaskLater(plugin, () -> {
            flashTasks.remove(player.getUniqueId());
            if (player.isOnline() && plugin.config().bossBarEnabled()
                    && bars.containsKey(player.getUniqueId())) {
                refresh(player);
            }
        }, FLASH_TICKS));
    }

    private ProgressionBarModel.View view(PlayerStats stats, CustomRodView rod) {
        long start = plugin.rods().xpForLevel(rod.level(), rod.prestige());
        long next = plugin.rods().xpForLevel(Math.min(rod.maxLevel(), rod.level() + 1),
                rod.prestige());
        return ProgressionBarModel.view(
                rod.xp(),
                rod.level(),
                rod.maxLevel(),
                start,
                next,
                stats.currentStreak(),
                plugin.config().streakMaxSteps(),
                plugin.config().streakXpBonus(),
                rod.prestige()
        );
    }

    private BossBar bar(Player player, CustomRodView rod) {
        UUID id = player.getUniqueId();
        BossBar bar = bars.get(id);
        if (bar == null) {
            bar = BossBar.bossBar(Component.empty(), 0.0f,
                    RodRank.forLevel(rod.level(), rod.maxLevel()).bossBarColor(),
                    BossBar.Overlay.PROGRESS);
            bars.put(id, bar);
        }
        return bar;
    }

    /** Applies a reloaded config; turning the feature off removes live bars. */
    public void applyConfig() {
        if (!plugin.config().bossBarEnabled()) {
            hideAll();
            return;
        }
        if (plugin.config().bossBarSeconds() == 0) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                update(player);
            }
            return;
        }
        // A bar kept open by the old 0 timeout has to adopt the new hide timer
        // and the new streak setting when the config changes, not wait for the
        // next catch.
        for (UUID id : new ArrayList<>(bars.keySet())) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                update(player);
            }
        }
    }

    /** False after a server or test platform rejected Adventure boss bars. */
    public boolean isAvailable() {
        return clientSupported;
    }

    public void hide(Player player) {
        if (player == null) {
            return;
        }
        UUID id = player.getUniqueId();
        cancel(hideTasks.remove(id));
        cancel(flashTasks.remove(id));
        BossBar bar = bars.remove(id);
        if (bar != null) {
            hideBar(player, bar);
        }
    }

    /** Hides every bar; called on disable and when the feature is turned off. */
    public void hideAll() {
        for (UUID id : new ArrayList<>(bars.keySet())) {
            BossBar bar = bars.remove(id);
            Player player = Bukkit.getPlayer(id);
            if (player != null && bar != null) {
                hideBar(player, bar);
            }
        }
        for (BukkitTask task : hideTasks.values()) {
            task.cancel();
        }
        hideTasks.clear();
        for (BukkitTask task : flashTasks.values()) {
            task.cancel();
        }
        flashTasks.clear();
    }

    private void scheduleHide(Player player) {
        UUID id = player.getUniqueId();
        cancel(hideTasks.remove(id));
        int seconds = plugin.config().bossBarSeconds();
        if (seconds <= 0) {
            return;
        }
        hideTasks.put(id, Bukkit.getScheduler().runTaskLater(plugin, () -> {
            hideTasks.remove(id);
            hide(player);
        }, seconds * 20L));
    }

    private void show(Player player, BossBar bar) {
        if (!clientSupported) {
            return;
        }
        try {
            player.showBossBar(bar);
        } catch (RuntimeException exception) {
            // MockBukkit aborts unimplemented methods and some server
            // implementations do not support Adventure bars at all. The HUD is
            // optional, so degrade once instead of breaking every catch.
            clientSupported = false;
            plugin.getLogger().log(Level.INFO,
                    "Progression boss bars are unavailable on this server: " + exception.getMessage());
        }
    }

    private void hideBar(Player player, BossBar bar) {
        if (!clientSupported) {
            return;
        }
        try {
            player.hideBossBar(bar);
        } catch (RuntimeException exception) {
            clientSupported = false;
            plugin.getLogger().log(Level.INFO,
                    "Progression boss bars are unavailable on this server: " + exception.getMessage());
        }
    }

    private static void cancel(BukkitTask task) {
        if (task != null) {
            task.cancel();
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (plugin.config().bossBarEnabled() && plugin.config().bossBarSeconds() == 0
                && plugin.stats().get(event.getPlayer().getUniqueId()) != null) {
            update(event.getPlayer());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        hide(event.getPlayer());
    }
}
