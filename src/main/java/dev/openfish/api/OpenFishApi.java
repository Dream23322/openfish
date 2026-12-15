package dev.openfish.api;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * Public, documented entry point for OpenFish fishing progression.
 *
 * <h2>Getting the API</h2>
 *
 * <p>OpenFish must be enabled before the API is used. Add
 * {@code depend: [OpenFish]} (or {@code softdepend}) to your {@code plugin.yml}
 * and resolve the plugin once it has loaded:</p>
 *
 * <pre>{@code
 * OpenFishPlugin openFish = (OpenFishPlugin) Bukkit.getPluginManager().getPlugin("OpenFish");
 * if (openFish != null && openFish.isEnabled()) {
 *     OpenFishApi api = openFish.api();
 * }
 * }</pre>
 *
 * <h2>Threading</h2>
 *
 * <p>Every method touches Bukkit state: player inventories, the synchronous
 * event bus, or the server-thread stats store. Call the API from the server
 * thread only. From an asynchronous task, schedule the call with
 * {@code Bukkit.getScheduler().runTask(plugin, ...)}.</p>
 *
 * <h2>Who awards XP?</h2>
 *
 * <p>By default OpenFish awards XP for catches ({@code rods.internal-xp: true}).
 * Set {@code rods.internal-xp: false} when another plugin owns XP; catches then
 * award nothing, while this API still reads and writes the stored record and
 * custom rod. {@link #isInternalXpEnabled()} reports the current mode.</p>
 *
 * <p>Mutating calls fire the events in {@code dev.openfish.api.event} so other
 * plugins can observe or veto them. Read methods do not create stats records.
 * XP and coin amounts are non-negative {@code long}s; negative quantities are
 * ignored by additions and rejected by {@link #spendCoins(Player, long)}.</p>
 *
 * <h2>Versioning</h2>
 *
 * <p>{@link #API_VERSION} identifies this source-compatible contract. It is
 * incremented only when an existing method changes meaning or is removed.
 * Methods may be added in a minor release, so compile against the version you
 * test with and guard optional calls when supporting older servers.</p>
 *
 * @since 1.0.0
 * @see dev.openfish.api.event.OpenFishXpGainEvent
 * @see dev.openfish.api.event.OpenFishRodUpgradeEvent
 */
public interface OpenFishApi {
    /**
     * Source-compatible contract version of this interface.
     *
     * <p>Version {@code 1} is the OpenFish 1.0.0 API. Minor releases such as
     * 1.2.0 add members without changing this version.</p>
     */
    int API_VERSION = 1;

    /**
     * Returns the player's stored fishing XP.
     *
     * @param player the online player; must not be {@code null}
     * @return total fishing XP, or {@code 0} when the player has no record
     */
    long getFishingXp(Player player);

    /**
     * Returns a player's stored fishing XP by UUID, including while offline.
     *
     * @param playerId the player UUID; must not be {@code null}
     * @return total fishing XP, or {@code 0} when no record exists
     */
    long getFishingXp(UUID playerId);

    /**
     * Returns the rod level the player's stored XP buys.
     *
     * <p>Level 1 is the starting level, so this never returns less than {@code 1}.
     * With {@code rods.auto-upgrade: false}, this is still the stored-XP level
     * even when the held item shows a level owned by another plugin.</p>
     *
     * @param player the online player; must not be {@code null}
     * @return the stored-XP rod level, between {@code 1} and {@link #getMaxRodLevel()}
     */
    int getRodLevel(Player player);

    /**
     * Returns the rod level a player's stored XP buys, including while offline.
     *
     * @param playerId the player UUID; must not be {@code null}
     * @return the stored-XP rod level, between {@code 1} and {@link #getMaxRodLevel()}
     */
    int getRodLevel(UUID playerId);

    /**
     * Returns the configured maximum custom rod level ({@code rods.max-level}).
     *
     * @return a value of at least {@code 1}
     */
    int getMaxRodLevel();

    /**
     * Returns a read-only snapshot of the player's rod progression.
     *
     * <p>The snapshot is built from the stored stats record; it does not inspect
     * the player's inventory. Use {@link #hasCustomRod(Player)} to ask whether
     * they actually hold one. Reading does not create a stats record: a player
     * who has never fished gets an empty level-1 view.</p>
     *
     * @param player the online player; must not be {@code null}
     * @return an immutable snapshot; never {@code null}
     */
    CustomRodView getCustomRod(Player player);

    /**
     * Returns a read-only rod snapshot by UUID, including while offline.
     *
     * <p>No stats record is created. An unknown UUID gets an empty level-1
     * snapshot with the configured maximum level.</p>
     *
     * @param playerId the player UUID; must not be {@code null}
     * @return an immutable snapshot; never {@code null}
     */
    CustomRodView getCustomRod(UUID playerId);

    /**
     * Returns whether the player currently owns an OpenFish custom rod.
     *
     * <p>Both the inventory and the item on the cursor are checked. Rods inside
     * containers are not counted.</p>
     *
     * @param player the online player; must not be {@code null}
     * @return {@code true} when an owned custom rod is in the inventory or on the cursor
     */
    boolean hasCustomRod(Player player);

    /**
     * Returns whether the player is allowed to fish and use custom rods.
     *
     * <p>This mirrors the {@code openfish.nofish} gate: it is {@code false} only
     * while {@code openfish.nofish} is granted and
     * {@code openfish.nofish.bypass} is not. It does not check rod ownership.</p>
     *
     * @param player the online player; must not be {@code null}
     * @return {@code true} unless the restrictive no-fishing permission blocks the player
     */
    boolean hasRodAccess(Player player);

    /**
     * Returns whether a particular item may be used as the player's fishing rod.
     *
     * <p>A normal fishing rod, air, or any other non-OpenFish item is always
     * usable. A custom rod is usable only by its owner and only while
     * {@link #hasRodAccess(Player)} is {@code true}.</p>
     *
     * @param player the online player; must not be {@code null}
     * @param stack  the item to test; may be {@code null}
     * @return {@code true} when the item is not a custom rod or the player may use it
     */
    boolean canUseRod(Player player, ItemStack stack);

    /**
     * Gives the player one custom rod built from their stored progression.
     *
     * <p>Nothing is given when the player is blocked by {@code openfish.nofish},
     * already owns a custom rod, or has no inventory space. The rod is never
     * dropped into the world; the caller can retry after space is available.</p>
     *
     * @param player the online player; must not be {@code null}
     * @return {@code true} when the rod was added to the inventory
     */
    boolean giveCustomRod(Player player);

    /**
     * Re-renders every owned custom rod from the stored stats record.
     *
     * <p>This applies the stored-XP level as well as the current name, lore and
     * enchantments. Use it after {@link #setFishingXp(Player, long)} when
     * {@code rods.auto-upgrade} is {@code false}. Rods owned by other players are
     * left alone.</p>
     *
     * @param player the online player; must not be {@code null}
     * @return {@code true} when at least one owned rod in the inventory changed
     */
    boolean refreshCustomRod(Player player);

    /**
     * Adds fishing XP and fires {@link dev.openfish.api.event.OpenFishXpGainEvent}.
     *
     * <p>Listeners may change the amount or cancel the gain. A level increase
     * follows {@code rods.auto-upgrade} and fires
     * {@link dev.openfish.api.event.OpenFishRodUpgradeEvent} before the XP is
     * committed, so a cancelled upgrade leaves both the item and the stored
     * level untouched. Negative amounts are ignored.</p>
     *
     * @param player the online player; must not be {@code null}
     * @param amount the XP to add; negative values are treated as {@code 0}
     * @return the new stored XP total
     */
    long addFishingXp(Player player, long amount);

    /**
     * Sets the player's stored fishing XP to an absolute value.
     *
     * <p>This is the direct path for an external progression plugin, so it does
     * not fire {@code OpenFishXpGainEvent}. It does fire
     * {@code OpenFishRodUpgradeEvent} when auto-upgrade would raise the level.
     * Negative values become {@code 0}. With {@code rods.auto-upgrade: true} an
     * owned rod is refreshed or downgraded to the new level; with
     * {@code false}, only stored XP changes and the caller should invoke
     * {@link #refreshCustomRod(Player)} when it wants the item to follow.</p>
     *
     * @param player the online player; must not be {@code null}
     * @param xp     the absolute XP total; negative values are clamped to {@code 0}
     * @return the stored XP after clamping
     */
    long setFishingXp(Player player, long xp);

    /**
     * Applies the stored-XP level to the player's owned custom rod.
     *
     * <p>Fires a cancellable
     * {@link dev.openfish.api.event.OpenFishRodUpgradeEvent}. Cancelling skips
     * the item refresh and caps the stored XP at the level already on the item.
     * Returns {@code false} when the player has no custom rod or no owned rod is
     * behind the stored level.</p>
     *
     * @param player the online player; must not be {@code null}
     * @return {@code true} when an item was refreshed to a new level
     */
    boolean upgradeRod(Player player);

    /**
     * Buys one rod level with the player's junk coins.
     *
     * <p>The level is granted as regular XP, so the XP and upgrade events run.
     * If a listener cancels the XP event, or reduces it below the next level,
     * the coins and any partial XP are rolled back and the method returns
     * {@code false}. The price is {@code rods.level-cost-base} plus
     * {@code rods.level-cost-per-level} for every level above the first.</p>
     *
     * @param player the online player; must not be {@code null}
     * @return {@code true} when a level was granted and paid for
     */
    boolean buyRodLevel(Player player);

    /**
     * Returns the coin price of the player's next rod level.
     *
     * @param player the online player; must not be {@code null}
     * @return the next level's price, or {@code 0} when the rod is at the maximum level
     */
    long getNextRodLevelCost(Player player);

    /**
     * Sets a custom name on the player's rod record.
     *
     * <p>The player must have rod access, the {@code openfish.rod.name}
     * permission, and the configured rod level ({@code rods.name-level}).
     * Names are limited to letters, numbers, spaces, underscores and dashes
     * (1-24 characters) and may not imitate expensive items. An empty string
     * clears the name. The value is stored in the player's record even when no
     * rod is currently held, and appears the next time the rod is rendered.</p>
     *
     * @param player the online player; must not be {@code null}
     * @param name   the new name, or an empty string to reset; may be {@code null}
     * @return {@code true} when the name was accepted and stored
     */
    boolean setCustomName(Player player, String name);

    /**
     * Sets custom lore on the player's rod record.
     *
     * <p>The player must have rod access, the {@code openfish.rod.lore}
     * permission, and the configured rod level ({@code rods.lore-level}).
     * Lore is limited to plain letters, numbers and simple punctuation
     * (1-80 characters); MiniMessage and colour codes are rejected. An empty
     * string clears the lore.</p>
     *
     * @param player the online player; must not be {@code null}
     * @param lore   the new lore, or an empty string to reset; may be {@code null}
     * @return {@code true} when the lore was accepted and stored
     */
    boolean setCustomLore(Player player, String lore);

    /**
     * Spends one enchant point on Lure, Luck of the Sea, Weight or Multi-Hook.
     *
     * <p>The player must have rod access, the {@code openfish.rod.enchant}
     * permission, enough level-granted and prestige-bonus points, and headroom
     * below the effective cap ({@code rods.max-enchant-level} plus
     * {@code rods.prestige-enchant-level} per prestige). The enchantment is
     * stored on the player's record and the owned rod is re-rendered. The
     * feature name is case-insensitive.</p>
     *
     * @param player  the online player; must not be {@code null}
     * @param enchant {@code "lure"}, {@code "luck"}, {@code "weight"} or {@code "multi"}
     *                (Multi-Hook unlocks after the first prestige)
     * @return {@code true} when a level was purchased with a point
     */
    boolean addRodEnchant(Player player, String enchant);

    /**
     * Returns the player's junk-coin balance.
     *
     * @param player the online player; must not be {@code null}
     * @return the balance, or {@code 0} when the player has no record
     */
    long getCoins(Player player);

    /**
     * Returns a player's junk-coin balance by UUID, including while offline.
     *
     * @param playerId the player UUID; must not be {@code null}
     * @return the balance, or {@code 0} when no record exists
     */
    long getCoins(UUID playerId);

    /**
     * Adds junk coins to the player's balance.
     *
     * <p>Negative amounts are ignored. The balance is capped at
     * {@link Long#MAX_VALUE}. No event is fired.</p>
     *
     * @param player the online player; must not be {@code null}
     * @param amount the coins to add; negative values are treated as {@code 0}
     * @return the new balance
     */
    long addCoins(Player player, long amount);

    /**
     * Spends junk coins when the balance covers the amount.
     *
     * <p>Zero is accepted as a successful no-op; a negative amount is rejected.
     * No event is fired.</p>
     *
     * @param player the online player; must not be {@code null}
     * @param amount the coins to spend; must be {@code 0} or greater
     * @return {@code true} when the balance covered the amount (or it was zero)
     */
    boolean spendCoins(Player player, long amount);

    /**
     * Returns the player's bait level.
     *
     * <p>Bait level 1 is the starting level. Levels 1-5 unlock fish tiers 1-10,
     * so level 5 catches every regular tier. Levels 6-8 are abyssal bait: they
     * unlock fish tiers 11-15 and can only be bought once the rod has reached
     * {@code rods.abyssal-unlock-level} (100 by default).</p>
     *
     * @param player the online player; must not be {@code null}
     * @return the bait level, between {@code 1} and {@code 8}
     */
    int getBaitLevel(Player player);

    /**
     * Returns a player's bait level by UUID, including while offline.
     *
     * @param playerId the player UUID; must not be {@code null}
     * @return the bait level, or {@code 1} when no record exists
     */
    int getBaitLevel(UUID playerId);

    /**
     * Returns the coin price of the player's next bait level.
     *
     * @param player the online player; must not be {@code null}
     * @return the next bait upgrade's price, or {@code 0} when bait is maxed
     */
    long getBaitUpgradeCost(Player player);

    /**
     * Spends junk coins on the next bait level.
     *
     * <p>Each level unlocks two more fish tiers. Bait is available to every
     * player with rod access, whether or not they currently hold a custom rod.
     * The upgrade has no custom event.</p>
     *
     * @param player the online player; must not be {@code null}
     * @return {@code true} when the bait level increased
     */
    boolean upgradeBait(Player player);

    /**
     * Returns the Bukkit permission node that gates one rod feature.
     *
     * @param feature {@code "name"}, {@code "lore"} or {@code "enchant"}
     *                (case-insensitive)
     * @return the matching permission node
     * @throws IllegalArgumentException when the feature is unknown or {@code null}
     */
    String featurePermission(String feature);

    /**
     * Returns whether OpenFish itself awards XP for catches.
     *
     * <p>When {@code false} ({@code rods.internal-xp: false}), another plugin is
     * expected to drive progression through {@link #addFishingXp(Player, long)}
     * or {@link #setFishingXp(Player, long)}.</p>
     *
     * @return the value of {@code rods.internal-xp}
     */
    boolean isInternalXpEnabled();
}
