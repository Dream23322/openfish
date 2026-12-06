package dev.openfish.api;

import dev.openfish.PluginTestBase;
import dev.openfish.api.event.OpenFishXpGainEvent;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercises the supported surface through {@link OpenFishApi}, the way another
 * plugin sees it: no casts to the implementation and no access to stats
 * internals except where the fixture needs to inspect an item.
 */
class OpenFishApiTest extends PluginTestBase {
    private OpenFishApi api() {
        return plugin.api();
    }

    private ItemStack customRod(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (plugin.rods().items().isCustomRod(item)) {
                return item;
            }
        }
        return null;
    }

    private static final class XpListener implements Listener {
        private final long replacement;
        private final boolean cancel;
        private long seen = -1;

        private XpListener(long replacement, boolean cancel) {
            this.replacement = replacement;
            this.cancel = cancel;
        }

        @EventHandler
        public void onXp(OpenFishXpGainEvent event) {
            seen = event.getAmount();
            if (cancel) {
                event.setCancelled(true);
            } else {
                event.setAmount(replacement);
            }
        }
    }

    @Test
    void thePluginPublishesTheVersionedApi() {
        assertNotNull(api());
        assertEquals(1, OpenFishApi.API_VERSION);
    }

    @Test
    void aFreshPlayerReadsAsLevelOneWithoutAStatsRecord() {
        Player player = server.addPlayer("Angler");

        assertEquals(0, api().getFishingXp(player));
        assertEquals(1, api().getRodLevel(player));
        assertEquals(0, api().getCoins(player));
        assertEquals(1, api().getBaitLevel(player));
        assertTrue(api().hasRodAccess(player));
        assertFalse(api().hasCustomRod(player));

        CustomRodView view = api().getCustomRod(player);
        assertEquals(player.getUniqueId(), view.owner());
        assertEquals(0, view.xp());
        assertEquals(1, view.level());
        assertEquals(30, view.maxLevel());
        assertEquals(250, view.xpForNextLevel());
        assertEquals(250, view.xpRemaining());
        assertEquals(0, view.enchantPoints());
        assertEquals(0, view.enchantPointsAvailable());
        assertFalse(view.atMaxLevel());
    }

    @Test
    void offlineLookupsDoNotNeedAPlayerInstance() {
        UUID playerId = UUID.randomUUID();

        assertEquals(0, api().getFishingXp(playerId));
        assertEquals(1, api().getRodLevel(playerId));
        assertEquals(0, api().getCoins(playerId));
        assertEquals(1, api().getBaitLevel(playerId));

        CustomRodView view = api().getCustomRod(playerId);
        assertEquals(playerId, view.owner());
        assertEquals(1, view.level());
        assertEquals(30, view.maxLevel());
        assertEquals(250, view.xpRemaining());
    }

    @Test
    void theXpEventCanChangeTheReward() {
        Player player = server.addPlayer("Angler");
        XpListener listener = new XpListener(500, false);
        server.getPluginManager().registerEvents(listener, plugin);

        long newXp = api().addFishingXp(player, 250);

        assertEquals(250, listener.seen, "the listener must see the original amount");
        assertEquals(500, newXp);
        assertEquals(500, api().getFishingXp(player));
        assertEquals(2, api().getRodLevel(player));
    }

    @Test
    void cancellingTheXpEventLeavesProgressAlone() {
        Player player = server.addPlayer("Angler");
        server.getPluginManager().registerEvents(new XpListener(0, true), plugin);

        assertEquals(0, api().addFishingXp(player, 250));
        assertEquals(0, api().getFishingXp(player));
        assertEquals(1, api().getRodLevel(player));
    }

    @Test
    void negativeXpAndCoinAmountsAreIgnored() {
        Player player = server.addPlayer("Angler");

        assertEquals(0, api().addFishingXp(player, -50));
        assertEquals(0, api().setFishingXp(player, -50));
        assertEquals(0, api().addCoins(player, -50));
        assertEquals(0, api().getCoins(player));
        assertFalse(api().spendCoins(player, -1));
        assertTrue(api().spendCoins(player, 0));
    }

    @Test
    void coinsAreSpentOnlyWhenTheBalanceCoversThePrice() {
        Player player = server.addPlayer("Angler");

        assertEquals(100, api().addCoins(player, 100));
        assertTrue(api().spendCoins(player, 40));
        assertEquals(60, api().getCoins(player));
        assertFalse(api().spendCoins(player, 61));
        assertEquals(60, api().getCoins(player));
        assertTrue(api().spendCoins(player, 60));
        assertEquals(0, api().getCoins(player));
    }

    @Test
    void hugeApiAmountsSaturateInsteadOfOverflowing() {
        Player player = server.addPlayer("Angler");

        assertEquals(Long.MAX_VALUE, api().addCoins(player, Long.MAX_VALUE));
        assertEquals(Long.MAX_VALUE, api().addCoins(player, Long.MAX_VALUE));
        assertEquals(Long.MAX_VALUE, api().addFishingXp(player, Long.MAX_VALUE));

        assertEquals(Long.MAX_VALUE, api().getFishingXp(player));
        assertEquals(api().getMaxRodLevel(), api().getRodLevel(player));
        assertEquals(Long.MAX_VALUE, api().getCoins(player));
        assertEquals(0, api().getNextRodLevelCost(player));
    }

    @Test
    void rodCosmeticsFollowTheConfiguredLevelGates() {
        PlayerMock player = server.addPlayer("Angler");
        assertTrue(api().giveCustomRod(player));

        assertFalse(api().setCustomName(player, "Deep One"),
                "names unlock at rods.name-level (10 by default)");
        api().addFishingXp(player, plugin.rods().xpForLevel(10));

        assertTrue(api().setCustomName(player, "Deep One"));
        assertEquals("Deep One", api().getCustomRod(player).customName());
        assertFalse(api().setCustomName(player, "Diamond Sword"),
                "a name that imitates a valuable item must be rejected");
        assertFalse(api().setCustomName(player, "<red>coloured"));
        assertTrue(api().setCustomName(player, ""), "an empty name resets the field");
        assertEquals("", api().getCustomRod(player).customName());

        assertFalse(api().setCustomLore(player, "<red>not plain text"));
        assertTrue(api().setCustomLore(player, "A patient rod."));
        assertEquals("A patient rod.", api().getCustomRod(player).customLore());
    }

    @Test
    void enchantPointsAreSpentThroughTheApi() {
        PlayerMock player = server.addPlayer("Angler");
        assertTrue(api().giveCustomRod(player));
        api().addFishingXp(player, plugin.rods().xpForLevel(10));

        assertTrue(api().addRodEnchant(player, "LURE"));

        CustomRodView view = api().getCustomRod(player);
        assertEquals(1, view.lureLevel());
        assertEquals(0, view.luckLevel());
        assertEquals(0, view.weightLevel());
        assertEquals(5, view.enchantPoints());
        assertEquals(4, view.enchantPointsAvailable());
    }

    @Test
    void aRodSnapshotSeparatesTheThresholdFromTheRemainingXp() {
        Player player = server.addPlayer("Angler");
        api().addFishingXp(player, 100);

        CustomRodView view = api().getCustomRod(player);

        assertEquals(100, view.xp());
        assertEquals(1, view.level());
        assertEquals(250, view.xpForNextLevel(), "this is the absolute next-level threshold");
        assertEquals(150, view.xpRemaining(), "this is how much XP is still needed");
        assertFalse(view.atMaxLevel());
    }

    @Test
    void buyingALevelChargesCoinsAndGrantsTheLevel() {
        PlayerMock player = server.addPlayer("Angler");
        assertTrue(api().giveCustomRod(player));
        assertEquals(100, api().getNextRodLevelCost(player));

        assertFalse(api().buyRodLevel(player), "the player has no coins yet");
        assertEquals(1, api().getRodLevel(player));

        api().addCoins(player, 100);
        assertTrue(api().buyRodLevel(player));

        assertEquals(2, api().getRodLevel(player));
        assertEquals(0, api().getCoins(player));
        assertEquals(150, api().getNextRodLevelCost(player));
    }

    @Test
    void aPurchaseThatCannotReachTheNextLevelIsFullyRolledBack() {
        PlayerMock player = server.addPlayer("Angler");
        assertTrue(api().giveCustomRod(player));
        api().addCoins(player, 100);
        // A listener may rewrite the XP award; the purchase must not keep the
        // coins or the partial XP when the level never arrives.
        server.getPluginManager().registerEvents(new XpListener(1, false), plugin);

        assertFalse(api().buyRodLevel(player));

        assertEquals(100, api().getCoins(player), "the coins must be refunded");
        assertEquals(0, api().getFishingXp(player), "the partial XP must be rolled back");
        assertEquals(1, api().getRodLevel(player));
    }

    @Test
    void baitUsesCoinsAndStopsAtTheMaximum() {
        PlayerMock player = server.addPlayer("Angler");

        assertEquals(1, api().getBaitLevel(player));
        assertEquals(100, api().getBaitUpgradeCost(player));

        api().addCoins(player, 100);
        assertTrue(api().upgradeBait(player));

        assertEquals(2, api().getBaitLevel(player));
        assertEquals(150, api().getBaitUpgradeCost(player));
        assertEquals(0, api().getCoins(player));
    }

    @Test
    void rodOwnershipIsEnforcedByCanUseRod() {
        PlayerMock owner = server.addPlayer("Owner");
        PlayerMock other = server.addPlayer("Other");

        assertTrue(api().canUseRod(owner, null), "a null stack is not a custom rod");
        assertTrue(api().canUseRod(owner, new ItemStack(Material.FISHING_ROD)));
        assertTrue(api().giveCustomRod(owner));

        ItemStack rod = customRod(owner);
        assertNotNull(rod);
        assertTrue(api().canUseRod(owner, rod));
        assertFalse(api().canUseRod(other, rod), "another player's custom rod is unusable");
        assertFalse(api().hasCustomRod(other));
    }

    @Test
    void featurePermissionsAreMappedAndUnknownNamesThrow() {
        assertEquals("openfish.rod.name", api().featurePermission("name"));
        assertEquals("openfish.rod.lore", api().featurePermission("LORE"));
        assertEquals("openfish.rod.enchant", api().featurePermission("enchant"));
        assertThrows(IllegalArgumentException.class, () -> api().featurePermission("bait"));
        assertThrows(IllegalArgumentException.class, () -> api().featurePermission(null));
    }

    @Test
    void upgradeRodAppliesStoredXpWhenAutoUpgradeIsOff() {
        PlayerMock player = server.addPlayer("Angler");
        assertTrue(api().giveCustomRod(player));
        plugin.getConfig().set("rods.auto-upgrade", false);
        api().setFishingXp(player, plugin.rods().xpForLevel(5));

        assertEquals(1, plugin.rods().items().level(customRod(player)),
                "external progression owns the item while auto-upgrade is off");

        assertTrue(api().upgradeRod(player));
        assertEquals(5, plugin.rods().items().level(customRod(player)));
    }
}
