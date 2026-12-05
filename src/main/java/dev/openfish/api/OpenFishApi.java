package dev.openfish.api;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * Public OpenFish API. Obtain it with {@code OpenFishPlugin#api()}.
 *
 * <p>XP and rod upgrades are deliberately mutable here so a server can disable
 * OpenFish's internal reward loop with {@code rods.internal-xp: false} and drive
 * progression from another plugin instead. The API fires
 * {@link dev.openfish.api.event.OpenFishXpGainEvent} and
 * {@link dev.openfish.api.event.OpenFishRodUpgradeEvent} for integrations that
 * want to observe or veto changes.</p>
 */
public interface OpenFishApi {
    long getFishingXp(Player player);

    long getFishingXp(UUID playerId);

    int getRodLevel(Player player);

    int getRodLevel(UUID playerId);

    CustomRodView getCustomRod(Player player);

    boolean hasCustomRod(Player player);

    boolean hasRodAccess(Player player);

    boolean canUseRod(Player player, ItemStack stack);

    boolean giveCustomRod(Player player);

    boolean refreshCustomRod(Player player);

    long addFishingXp(Player player, long amount);

    long setFishingXp(Player player, long xp);

    boolean upgradeRod(Player player);

    boolean setCustomName(Player player, String name);

    boolean setCustomLore(Player player, String lore);

    boolean addRodEnchant(Player player, String enchant);

    /**
     * Buys one rod level with the player's junk coins and returns true when the
     * level was granted. Coins are refunded if a listener vetoes the XP.
     */
    boolean buyRodLevel(Player player);

    long getCoins(Player player);

    long getCoins(UUID playerId);

    long addCoins(Player player, long amount);

    boolean spendCoins(Player player, long amount);

    String featurePermission(String feature);

    boolean isInternalXpEnabled();
}
