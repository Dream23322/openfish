package dev.openfish.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired after OpenFish rolls a fish catch, before the catch is recorded,
 * rewarded or handed to the player.
 *
 * <p>Listeners can inspect the rolled species, size, spot and ratings, or
 * cancel the catch. Cancelling removes the caught item, gives no XP or loot
 * and leaves every stat unchanged. A cancelled Multi-Hook fish is simply not
 * added to the catch.</p>
 *
 * <p>The event runs synchronously on the server thread. The size tier is one of
 * {@code SMALL}, {@code AVERAGE}, {@code LARGE}, {@code HUGE}, {@code TROPHY};
 * the catch tier is one of {@code GOOD}, {@code GREAT}, {@code OUTSTANDING}.</p>
 *
 * @since 1.3.0
 */
public final class OpenFishCatchEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final String speciesKey;
    private final String speciesName;
    private final double weightKg;
    private final double lengthCm;
    private final String spotId;
    private final String spotName;
    private final int fishTier;
    private final String sizeTier;
    private final String catchTier;
    private final boolean legendary;
    private final boolean multiHook;
    private boolean cancelled;

    /**
     * Creates the event.
     *
     * @param player     the player who caught the fish; must not be {@code null}
     * @param speciesKey stable species enum name
     * @param speciesName display name of the species or legendary find
     * @param weightKg   caught weight in kilograms
     * @param lengthCm   caught length in centimetres
     * @param spotId     spot id, or an empty string
     * @param spotName   spot name or {@code Open Water}
     * @param fishTier   species rarity tier, 1-15
     * @param sizeTier   size tier enum name
     * @param catchTier  catch rating enum name
     * @param legendary  whether this is Nemo or Dory
     * @param multiHook  whether this is the extra Multi-Hook fish
     */
    public OpenFishCatchEvent(Player player, String speciesKey, String speciesName,
                              double weightKg, double lengthCm, String spotId,
                              String spotName, int fishTier, String sizeTier,
                              String catchTier, boolean legendary, boolean multiHook) {
        this.player = player;
        this.speciesKey = speciesKey == null ? "" : speciesKey;
        this.speciesName = speciesName == null ? "" : speciesName;
        this.weightKg = Math.max(0.0, weightKg);
        this.lengthCm = Math.max(0.0, lengthCm);
        this.spotId = spotId == null ? "" : spotId;
        this.spotName = spotName == null ? "" : spotName;
        this.fishTier = Math.max(1, fishTier);
        this.sizeTier = sizeTier == null ? "" : sizeTier;
        this.catchTier = catchTier == null ? "" : catchTier;
        this.legendary = legendary;
        this.multiHook = multiHook;
    }

    /**
     * Returns the player who caught the fish.
     *
     * @return the player; never {@code null}
     */
    public Player getPlayer() {
        return player;
    }

    /**
     * Returns the stable species enum name, such as {@code COD}.
     *
     * @return the species key
     */
    public String getSpeciesKey() {
        return speciesKey;
    }

    /**
     * Returns the display name, including a legendary find's name.
     *
     * @return the display name
     */
    public String getSpeciesName() {
        return speciesName;
    }

    /**
     * Returns the caught weight in kilograms.
     *
     * @return a non-negative weight
     */
    public double getWeightKg() {
        return weightKg;
    }

    /**
     * Returns the caught length in centimetres.
     *
     * @return a non-negative length
     */
    public double getLengthCm() {
        return lengthCm;
    }

    /**
     * Returns the registered spot id, or an empty string when there was none.
     *
     * @return the spot id
     */
    public String getSpotId() {
        return spotId;
    }

    /**
     * Returns the spot name or {@code Open Water}.
     *
     * @return the spot name
     */
    public String getSpotName() {
        return spotName;
    }

    /**
     * Returns the species rarity tier, 1-15.
     *
     * @return the fish tier
     */
    public int getFishTier() {
        return fishTier;
    }

    /**
     * Returns the size tier enum name.
     *
     * @return the size tier
     */
    public String getSizeTier() {
        return sizeTier;
    }

    /**
     * Returns the catch rating enum name.
     *
     * @return the catch tier
     */
    public String getCatchTier() {
        return catchTier;
    }

    /**
     * Returns whether this catch is the legendary Nemo or Dory.
     *
     * @return true for a legendary find
     */
    public boolean isLegendary() {
        return legendary;
    }

    /**
     * Returns whether this is the second fish added by Multi-Hook.
     *
     * @return true for a Multi-Hook catch
     */
    public boolean isMultiHook() {
        return multiHook;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    /**
     * Cancels the catch, discarding the item and all rewards for it.
     *
     * @param cancelled {@code true} to block the catch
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
