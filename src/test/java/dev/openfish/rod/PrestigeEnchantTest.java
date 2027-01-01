package dev.openfish.rod;

import dev.openfish.PluginTestBase;
import dev.openfish.api.CustomRodView;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Prestige adds enchant points and opens more room to spend them. */
class PrestigeEnchantTest extends PluginTestBase {
    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return player;
    }

    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private void reachCap(PlayerMock player) {
        assertTrue(plugin.rods().giveCustomRod(player));
        statsOf(player).setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel()));
    }

    private ItemStack ownedRod(PlayerMock player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (plugin.rods().items().isCustomRod(item)) {
                return item;
            }
        }
        return null;
    }

    private String loreOf(ItemStack item) {
        List<Component> lore = item == null ? null : item.lore();
        if (lore == null) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (Component line : lore) {
            text.append(PlainTextComponentSerializer.plainText().serialize(line)).append('\n');
        }
        return text.toString();
    }

    @Test
    void aPrestigeUnlocksBonusEnchantPointsRightAway() {
        PlayerMock player = angler();
        reachCap(player);
        PlayerStats stats = statsOf(player);
        assertEquals(15, plugin.api().getCustomRod(player).enchantPoints(),
                "the base run earns 15 points at level 30");

        assertEquals(RodManager.PrestigeResult.DONE, plugin.rods().prestige(player));

        CustomRodView view = plugin.api().getCustomRod(player);
        assertEquals(0, view.xp(), "prestige resets the run");
        assertEquals(5, view.enchantPoints(),
                "prestige 1 adds its bonus points before any new XP is earned");
        assertEquals(5, view.enchantPointsAvailable());
        assertEquals(12, plugin.rods().maxEnchantLevel(1));

        assertTrue(plugin.rods().addRodEnchant(player, "lure"));
        assertEquals(1, stats.lureLevel(), "the bonus points can be spent at level 1");
        assertEquals(4, plugin.api().getCustomRod(player).enchantPointsAvailable());
    }

    @Test
    void prestigePointsCanBeSpentPastTheBaseCap() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel(), 1));
        stats.setLureLevel(10);
        stats.setLuckLevel(4); // 14 spent of 20 allowed

        assertFalse(plugin.rods().repairExcessEnchants(player).repaired());
        assertTrue(plugin.rods().addRodEnchant(player, "lure"),
                "prestige 1 raises the Lure cap from 10 to 12");
        assertTrue(plugin.rods().addRodEnchant(player, "lure"));
        assertEquals(12, stats.lureLevel());
        assertFalse(plugin.rods().addRodEnchant(player, "lure"),
                "the raised cap is still a cap");
        assertTrue(plugin.rods().addRodEnchant(player, "luck"),
                "the pool is 20, so points remain past the old 15-point cap");
        assertEquals(5, stats.luckLevel());

        CustomRodView view = plugin.api().getCustomRod(player);
        assertEquals(20, view.enchantPoints());
        assertEquals(17, view.enchantPointsUsed());
        assertEquals(3, view.enchantPointsAvailable());
    }

    @Test
    void aPrestigeRunLevelsTheRodOnThePrestigeCurve() {
        PlayerMock player = angler();
        reachCap(player);
        assertEquals(RodManager.PrestigeResult.DONE, plugin.rods().prestige(player));

        plugin.rods().addFishingXp(player, plugin.rods().xpForLevel(10, 1));

        CustomRodView view = plugin.api().getCustomRod(player);
        assertEquals(10, view.level());
        assertEquals(plugin.rods().xpForLevel(11, 1), view.xpForNextLevel(),
                "the next-level threshold follows the prestige curve");
        assertEquals(10, view.enchantPoints(), "5 level points plus 5 prestige points");
        ItemStack rod = ownedRod(player);
        assertNotNull(rod);
        assertEquals(10, plugin.rods().items().level(rod),
                "the item must show the prestige level, not the old base-curve level");
        String lore = loreOf(rod);
        assertTrue(lore.contains("+5 enchant points"), lore);
        assertTrue(lore.contains("max 12 per enchant"), lore);
        assertTrue(lore.contains("+25% catch XP"), lore);
    }

    @Test
    void thePrestigeEnchantBonusesAreConfigurableAndClamped() {
        plugin.getConfig().set("rods.prestige-enchant-points", 6);
        plugin.getConfig().set("rods.prestige-enchant-level", 3);

        assertEquals(6, plugin.rods().enchantPointsFor(1, 1));
        assertEquals(13, plugin.rods().maxEnchantLevel(1));
        assertEquals(52, plugin.rods().maxEnchantPoints(1));
        assertEquals(75, plugin.rods().enchantPointsFor(30, 10),
                "15 level points plus 60 prestige points");

        plugin.getConfig().set("rods.max-enchant-level", 50);
        assertEquals(50, plugin.rods().maxEnchantLevel(10),
                "the effective cap never passes the storage ceiling");
        assertEquals(200, plugin.rods().maxEnchantPoints(10));
    }

    @Test
    void removingThePrestigeBonusResetsAnOverBudgetRod() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel(), 1));
        stats.setLureLevel(12);
        stats.setLuckLevel(5);
        stats.setWeightLevel(3); // 20 spent, all valid at prestige 1

        assertFalse(plugin.rods().repairExcessEnchants(player).repaired());

        plugin.getConfig().set("rods.prestige-enchant-level", 0);
        RodManager.EnchantRefund refund = plugin.rods().repairExcessEnchants(player);

        assertTrue(refund.repaired(), "Lure 12 is above the lowered cap of 10");
        assertEquals(0, stats.lureLevel() + stats.luckLevel() + stats.weightLevel());
        assertEquals(20, plugin.api().getCustomRod(player).enchantPointsAvailable());
    }

    @Test
    void configChangesRefreshTheOwnedRodTooltip() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(10, 1));
        plugin.rods().refreshCustomRod(player);
        String before = loreOf(ownedRod(player));
        assertTrue(before.contains("+5 enchant points"), before);
        assertTrue(before.contains("max 12 per enchant"), before);

        plugin.config().set("rods.prestige-enchant-points", "9");
        plugin.config().set("rods.prestige-enchant-level", "3");

        String after = loreOf(ownedRod(player));
        assertTrue(after.contains("+9 enchant points"), after);
        assertTrue(after.contains("max 13 per enchant"), after);
        assertTrue(after.contains("All four enchants need 52 points"), after);
    }

    @Test
    void prestigeHintsOnlyShowWhenAnotherPrestigeCanHelp() {
        RodManager.PrestigeEnchantGain first = plugin.rods().nextPrestigeEnchantGain(0);
        assertEquals(5, first.points());
        assertEquals(12, first.maxEnchantLevel());
        assertTrue(first.raisesCap());
        assertTrue(first.grantsAnything());

        plugin.getConfig().set("rods.max-enchant-level", 50);
        RodManager.PrestigeEnchantGain capped = plugin.rods().nextPrestigeEnchantGain(0);
        assertFalse(capped.raisesCap(), "the storage ceiling leaves no room for a higher cap");
        assertEquals(5, capped.points());

        plugin.getConfig().set("rods.max-enchant-level", 10);
        plugin.getConfig().set("rods.max-prestige", 0);
        assertFalse(plugin.rods().nextPrestigeEnchantGain(0).grantsAnything(),
                "prestige turned off must not promise enchant bonuses");

        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel()));
        stats.setLureLevel(10);
        plugin.gui().openRod(player);
        String maxed = loreOf(player.getOpenInventory().getTopInventory().getItem(20));
        assertTrue(maxed.contains("Already at maximum level"), maxed);
        assertFalse(maxed.contains("Prestige raises"), maxed);

        plugin.getConfig().set("rods.max-level", 30);
        plugin.getConfig().set("rods.max-prestige", 10);
        plugin.getConfig().set("rods.prestige-enchant-points", 0);
        plugin.getConfig().set("rods.prestige-enchant-level", 0);
        assertFalse(plugin.rods().nextPrestigeEnchantGain(0).grantsAnything());
    }

    @Test
    void theAdminSetXpCommandReachesAnOfflineRecordAndRepairsEnchants() {
        PlayerStats stats = plugin.stats().getOrCreate(UUID.randomUUID(), "OfflineAngler");
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(30, 1));
        stats.setLureLevel(5);
        stats.setMultiHookLevel(2);
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);

        assertTrue(Bukkit.dispatchCommand(admin, "openfish rod setxp OfflineAngler 0"),
                "the setxp command has to accept a stored offline name");
        assertEquals(0, stats.xp());
        assertEquals(0, stats.lureLevel() + stats.multiHookLevel(),
                "lowering XP has to refund over-budget enchantments");
    }

    @Test
    void theRodMenuShowsThePrestigePoolAndEffectiveCap() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel(), 1));

        plugin.gui().openRod(player);

        Inventory top = player.getOpenInventory().getTopInventory();
        String info = loreOf(top.getItem(4));
        String lure = loreOf(top.getItem(20));
        assertTrue(info.contains("Enchant points: 0/20"), info);
        assertTrue(info.contains("all four need 48"), info);
        assertTrue(info.contains("Prestige bonus: +5 points"), info);
        assertTrue(lure.contains("/12"), lure);
    }
}
