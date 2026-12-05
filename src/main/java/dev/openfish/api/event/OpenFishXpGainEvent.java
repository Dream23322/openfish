package dev.openfish.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired before OpenFish adds fishing XP. Plugins may change the amount or
 * cancel the gain entirely. This event is fired by both the built-in catch
 * loop and {@code OpenFishApi#addFishingXp}.
 */
public final class OpenFishXpGainEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private long amount;
    private boolean cancelled;

    public OpenFishXpGainEvent(Player player, long amount) {
        this.player = player;
        this.amount = Math.max(0, amount);
    }

    public Player getPlayer() {
        return player;
    }

    public long getAmount() {
        return amount;
    }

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

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
