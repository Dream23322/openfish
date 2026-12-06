package dev.openfish.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired before OpenFish adds fishing XP.
 *
 * <p>Plugins may change the amount with {@link #setAmount(long)} or cancel the
 * gain entirely. The event is fired by the built-in catch loop while
 * {@code rods.internal-xp} is enabled, by
 * {@code OpenFishApi#addFishingXp(Player, long)}, and by
 * {@code OpenFishApi#buyRodLevel(Player)}. It is not fired by
 * {@code setFishingXp}, which is the direct path for an external progression
 * plugin.</p>
 *
 * <p>The event runs synchronously on the server thread. A cancelled event
 * leaves the stored XP unchanged.</p>
 *
 * @since 1.0.0
 */
public final class OpenFishXpGainEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private long amount;
    private boolean cancelled;

    /**
     * Creates the event.
     *
     * @param player the player gaining XP; must not be {@code null}
     * @param amount the XP about to be added; negative values become {@code 0}
     */
    public OpenFishXpGainEvent(Player player, long amount) {
        this.player = player;
        this.amount = Math.max(0, amount);
    }

    /**
     * Returns the player gaining XP.
     *
     * @return the player; never {@code null}
     */
    public Player getPlayer() {
        return player;
    }

    /**
     * Returns the XP that will be added if the event is not cancelled.
     *
     * @return a non-negative amount
     */
    public long getAmount() {
        return amount;
    }

    /**
     * Changes the XP that will be added.
     *
     * <p>Negative values are clamped to {@code 0}, which leaves the stored XP
     * unchanged without needing to cancel the event.</p>
     *
     * @param amount the replacement amount
     */
    public void setAmount(long amount) {
        this.amount = Math.max(0, amount);
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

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
