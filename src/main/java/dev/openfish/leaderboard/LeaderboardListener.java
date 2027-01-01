package dev.openfish.leaderboard;

import dev.openfish.OpenFishPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Turns an arm swing at a leaderboard into a per-player ranking toggle.
 *
 * <p>Display entities have no hitbox, so {@link LeaderboardManager#swing} does
 * the look-and-reach test itself against the box the board's text fills.</p>
 */
public final class LeaderboardListener implements Listener {
    private final OpenFishPlugin plugin;

    public LeaderboardListener(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) {
            return;
        }
        plugin.leaderboards().swing(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.leaderboards().forget(event.getPlayer());
    }
}
