package dev.openfish.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a custom rod is about to be refreshed to a new level.
 *
 * <p>Timing depends on how the upgrade started:</p>
 * <ul>
 *   <li>An XP-driven upgrade (a catch, {@code addFishingXp}, {@code setFishingXp}
 *       or {@code buyRodLevel}) fires this event <em>before</em> the new XP is
 *       committed. Cancelling therefore rejects the whole upgrade: the stored
 *       XP and item level stay unchanged. A cancelled {@code buyRodLevel}
 *       refunds the coins.</li>
 *   <li>An explicit {@code upgradeRod} call fires the event after the caller
 *       already owns the stored XP. Cancelling rolls the stored level back to
 *       the item's current level and skips the item refresh.</li>
 * </ul>
 *
 * <p>The event runs synchronously on the server thread.</p>
 *
 * @since 1.0.0
 */
public final class OpenFishRodUpgradeEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final int oldLevel;
    private final int newLevel;
    private boolean cancelled;

    /**
     * Creates the event.
     *
     * @param player   the rod owner; must not be {@code null}
     * @param oldLevel the level currently on the rod, at least {@code 1}
     * @param newLevel the level the rod would become, at least {@code 1}
     */
    public OpenFishRodUpgradeEvent(Player player, int oldLevel, int newLevel) {
        this.player = player;
        this.oldLevel = oldLevel;
        this.newLevel = newLevel;
    }

    /**
     * Returns the rod owner.
     *
     * @return the player; never {@code null}
     */
    public Player getPlayer() {
        return player;
    }

    /**
     * Returns the level currently on the rod.
     *
     * @return the old level
     */
    public int getOldLevel() {
        return oldLevel;
    }

    /**
     * Returns the level the rod would become.
     *
     * @return the requested new level
     */
    public int getNewLevel() {
        return newLevel;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    /**
     * Vetoes the upgrade.
     *
     * <p>See the class documentation for what is rolled back when the event is
     * cancelled at each call site.</p>
     *
     * @param cancelled {@code true} to block the upgrade
     */
    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    /**
     * Returns the static handler list required by Bukkit.
     *
     * @return the handler list for this event
     */
    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
