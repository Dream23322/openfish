package dev.openfish.rod;

import dev.openfish.PluginTestBase;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.ChatColor;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Prestige: it needs the cap, resets the run and makes the next run stronger. */
class PrestigeTest extends PluginTestBase {
    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return player;
    }

    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private ItemStack ownedRod(PlayerMock player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (plugin.rods().items().isCustomRod(item)) {
                return item;
            }
        }
        return null;
    }

    private static String loreOf(ItemStack item) {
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
    void aPrestigeNeedsTheLevelCap() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(10));
        stats.addCoins(777);

        assertEquals(RodManager.PrestigeResult.NOT_AT_MAX, plugin.rods().prestige(player));
        assertEquals(0, stats.prestige());
        assertEquals(777, stats.coins(), "a failed prestige must not clear coins");
    }

    @Test
    void aPrestigeResetsTheRunCoinsAndPaysTheReward() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel()));
        stats.setLureLevel(3);
        stats.setLuckLevel(2);
        stats.setWeightLevel(1);
        stats.setMultiHookLevel(2);
        stats.addCoins(7000);

        assertEquals(RodManager.PrestigeResult.DONE, plugin.rods().prestige(player));

        assertEquals(1, stats.prestige());
        assertEquals(0, stats.xp());
        assertEquals(0, stats.lureLevel());
        assertEquals(0, stats.luckLevel());
        assertEquals(0, stats.weightLevel());
        assertEquals(0, stats.multiHookLevel());
        assertTrue(plugin.outfits().items().hasFullSet(player),
                "prestige 1 has to hand over the fishing outfit");
        assertEquals(10000L, stats.coins(),
                "prestige must clear the old balance before paying the 10,000-coin reward");
        assertEquals(1, plugin.rods().getRodLevel(player));
        assertEquals("★", plugin.rods().getCustomRod(player).prestigeStars());
    }

    @Test
    void aPrestigeClearsCoinsWhenTheRewardIsZero() {
        plugin.getConfig().set("rods.prestige-reward-coins", 0);
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel()));
        stats.addCoins(7000);

        assertEquals(RodManager.PrestigeResult.DONE, plugin.rods().prestige(player));

        assertEquals(1, stats.prestige());
        assertEquals(0L, stats.coins(), "prestige must not keep old coins when the reward is zero");
    }

    @Test
    void aPrestigeRaisesTheXpEveryLevelNeeds() {
        long base = plugin.rods().xpForLevel(10);
        long first = plugin.rods().xpForLevel(10, 1);

        assertTrue(first > base);
        assertEquals(0.10, (first - base) / (double) base, 0.01);
        assertEquals(10, plugin.rods().levelForXp(first, 1));
        assertEquals(9, plugin.rods().levelForXp(first - 1, 1));
    }

    @Test
    void thePrestigeDoneMessageShowsBothSidesOfTheBoost() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        statsOf(player).setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel()));

        assertEquals(RodManager.PrestigeResult.DONE, plugin.rods().prestige(player));

        StringBuilder chat = new StringBuilder();
        String line;
        while ((line = player.nextMessage()) != null) {
            chat.append(ChatColor.stripColor(line)).append('\n');
        }
        String messages = chat.toString();
        assertTrue(messages.contains("+25% catch XP"), messages);
        assertTrue(messages.contains("+5 bonus enchant points"), messages);
        assertTrue(messages.contains("enchants can reach level 12"), messages);
        assertTrue(messages.contains("Levels need 10% more XP"), messages);
        assertTrue(messages.contains("your catches earn 25% more XP"), messages);
        assertTrue(messages.contains("10,000 coins"), messages);
    }

    @Test
    void loweringThePrestigeXpStepMovesAStaleRodToTheNewLevel() {
        plugin.getConfig().set("rods.prestige-xp-step", 0.25);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(10, 1) - 1);
        assertTrue(plugin.rods().giveCustomRod(player));
        ItemStack before = ownedRod(player);
        assertNotNull(before);
        assertEquals(9, plugin.rods().items().level(before),
                "the old curve leaves the rod one level short of 10");

        plugin.getConfig().set("rods.prestige-xp-step", 0.10);
        assertEquals(10, plugin.rods().getRodLevel(player));
        plugin.rods().reconcileRodLevel(player);

        ItemStack after = ownedRod(player);
        assertNotNull(after);
        assertEquals(10, plugin.rods().items().level(after),
                "the owned rod has to follow the level the boosted curve now grants");
    }

    @Test
    void aPrestigePaysMoreCatchXp() {
        assertEquals(100, plugin.rods().withPrestigeBonus(100, 0));
        assertEquals(125, plugin.rods().withPrestigeBonus(100, 1));
        assertEquals(150, plugin.rods().withPrestigeBonus(100, 2));
        assertEquals(3, plugin.rods().levelForXp(plugin.rods().xpForLevel(3), 0));
    }

    @Test
    void everyPrestigeReadySurfaceWarnsAboutTheCoinReset() {
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        statsOf(player).setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel()));

        plugin.gui().openRod(player);
        String info = loreOf(player.getOpenInventory().getTopInventory().getItem(4));
        assertTrue(info.contains("Prestige ready"), info);
        assertTrue(info.contains("Resets XP, enchants and coins."), info);
        assertTrue(info.contains("New balance: 10,000 coins."), info);

        plugin.gui().openProgression(player);
        Inventory tree = player.getOpenInventory().getTopInventory();
        String journey = loreOf(tree.getItem(13));
        String prestige = loreOf(tree.getItem(40));
        assertTrue(journey.contains("Prestige ready"), journey);
        assertTrue(journey.contains("Resets XP, enchants and coins."), journey);
        assertTrue(journey.contains("New balance: 10,000 coins."), journey);
        assertTrue(prestige.contains("Resets XP, enchants and coins."), prestige);
        assertTrue(prestige.contains("New balance: 10,000 coins."), prestige);
    }

    @Test
    void theHighestPrestigeCannotBeExceeded() {
        plugin.getConfig().set("rods.max-prestige", 1);
        PlayerMock player = angler();
        assertTrue(plugin.rods().giveCustomRod(player));
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(plugin.rods().maxLevel(), 1));

        assertEquals(RodManager.PrestigeResult.MAX_PRESTIGE, plugin.rods().prestige(player));
        assertEquals(1, stats.prestige());
    }
}
