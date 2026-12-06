package dev.openfish.rod;

import dev.openfish.PluginTestBase;
import dev.openfish.api.CustomRodView;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A rod must not keep more enchant levels than the player's XP level pays for.
 * The repair clears the old allocation and leaves the level's real point pool
 * available again, instead of silently granting the extra levels forever.
 */
class EnchantRefundTest extends PluginTestBase {
    /** Level 10 with the defaults: 10 / 2 = 5 enchant points. */
    private PlayerMock rodOwner() {
        PlayerMock player = server.addPlayer("Angler");
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        stats.setXp(plugin.rods().xpForLevel(10));
        return player;
    }

    private PlayerStats statsOf(Player player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    /** Gives the player the rod their current stats describe. */
    private void addRod(Player player) {
        player.getInventory().addItem(plugin.rods().items().create(plugin.rods().getCustomRod(player)));
    }

    private ItemStack ownedRod(Player player) {
        ItemStack rod = null;
        for (ItemStack item : player.getInventory().getContents()) {
            if (plugin.rods().items().isCustomRod(item)) {
                rod = item;
            }
        }
        return rod;
    }

    private String loreOf(ItemStack item) {
        List<Component> lore = item.lore();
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
    void anOverBudgetRodIsResetAndTheLevelsWholePoolComesBack() {
        PlayerMock player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setLureLevel(5);
        stats.setLuckLevel(5);
        stats.setWeightLevel(5); // 15 spent, 5 allowed at level 10
        addRod(player);

        assertTrue(plugin.rods().repairExcessEnchants(player).repaired());

        assertEquals(0, stats.lureLevel());
        assertEquals(0, stats.luckLevel());
        assertEquals(0, stats.weightLevel());
        CustomRodView view = plugin.rods().getCustomRod(player);
        assertEquals(5, view.enchantPoints());
        assertEquals(5, view.enchantPointsAvailable(),
                "the whole pool the level really grants must be spendable again");

        ItemStack rod = ownedRod(player);
        assertNotNull(rod);
        assertFalse(rod.getEnchantments().containsKey(Enchantment.LURE));
        assertFalse(rod.getEnchantments().containsKey(Enchantment.LUCK_OF_THE_SEA));
        assertEquals(0, plugin.rods().items().weightLevel(rod),
                "the Weight item data has to follow the reset");

        String notice = ChatColor.stripColor(player.nextMessage());
        assertNotNull(notice);
        assertTrue(notice.contains("5 enchant point(s) are available again"), notice);
    }

    @Test
    void aRodWithinItsBudgetKeepsEveryEnchantment() {
        Player player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setLureLevel(2);
        stats.setLuckLevel(2);
        stats.setWeightLevel(1); // 5 spent, 5 allowed
        addRod(player);

        assertFalse(plugin.rods().repairExcessEnchants(player).repaired());

        assertEquals(2, stats.lureLevel());
        assertEquals(2, stats.luckLevel());
        assertEquals(1, stats.weightLevel());
        assertEquals(1, plugin.rods().items().weightLevel(ownedRod(player)));
    }

    @Test
    void joiningRepairsAnOverBudgetRodBeforeThePlayerCanFish() {
        PlayerMock player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setLureLevel(5);
        stats.setLuckLevel(5);
        stats.setWeightLevel(5);
        addRod(player);

        server.getPluginManager().callEvent(
                new PlayerJoinEvent(player, Component.text("Angler joined")));

        assertEquals(0, stats.lureLevel());
        assertEquals(0, stats.luckLevel());
        assertEquals(0, stats.weightLevel());
        assertEquals(0, plugin.rods().items().weightLevel(ownedRod(player)));
    }

    @Test
    void anOverBudgetRodCanBeEnchantedAgainImmediately() {
        PlayerMock player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setLureLevel(5);
        stats.setLuckLevel(5);
        stats.setWeightLevel(5);
        addRod(player);

        assertTrue(plugin.rods().addRodEnchant(player, "lure"),
                "the refund has to make the first re-enchant work");

        assertEquals(1, stats.lureLevel());
        assertEquals(0, stats.luckLevel());
        assertEquals(0, stats.weightLevel());
        assertEquals(4, plugin.rods().getCustomRod(player).enchantPointsAvailable());
    }

    @Test
    void openingTheRodGuiRepairsBeforeShowingPoints() {
        PlayerMock player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setLureLevel(5);
        stats.setLuckLevel(5);
        stats.setWeightLevel(5);
        addRod(player);

        plugin.gui().openRod(player);

        assertEquals(0, stats.lureLevel() + stats.luckLevel() + stats.weightLevel());
        Inventory top = player.getOpenInventory().getTopInventory();
        ItemStack info = top.getItem(4);
        ItemStack lure = top.getItem(20);
        assertNotNull(info);
        assertNotNull(lure);
        assertTrue(loreOf(info).contains("Enchant points: 0/5"), loreOf(info));
        assertTrue(loreOf(lure).contains("Available: 5"), loreOf(lure));
    }

    @Test
    void openingTheMainMenuAlsoRepairsBeforeShowingPoints() {
        PlayerMock player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setLureLevel(5);
        stats.setLuckLevel(5);
        stats.setWeightLevel(5);
        addRod(player);

        plugin.gui().openMain(player);

        assertEquals(0, stats.lureLevel() + stats.luckLevel() + stats.weightLevel());
        Inventory top = player.getOpenInventory().getTopInventory();
        ItemStack rod = top.getItem(21);
        assertNotNull(rod);
        assertTrue(loreOf(rod).contains("Enchant points: 0/5"), loreOf(rod));
    }

    @Test
    void theScheduledRodSweepRepairsAnOverBudgetRod() {
        Player player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setLureLevel(3);
        stats.setLuckLevel(3);
        stats.setWeightLevel(3);
        addRod(player);

        // normalizeOnlineRods starts after 40 ticks and repeats every 40.
        server.getScheduler().performTicks(41);

        assertEquals(0, stats.lureLevel());
        assertEquals(0, stats.luckLevel());
        assertEquals(0, stats.weightLevel());
        assertEquals(0, plugin.rods().items().weightLevel(ownedRod(player)));
    }

    @Test
    void loweringXpThroughTheApiRefundsTheRod() {
        Player player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setLureLevel(2);
        stats.setLuckLevel(2);
        stats.setWeightLevel(1);
        addRod(player);

        plugin.rods().setFishingXp(player, 0); // level 1 grants no points

        assertEquals(0, stats.lureLevel());
        assertEquals(0, stats.luckLevel());
        assertEquals(0, stats.weightLevel());
        assertEquals(0, plugin.rods().getCustomRod(player).enchantPointsAvailable());
    }

    @Test
    void externalXpStillEnforcesThePointBudget() {
        Player player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setLureLevel(3);
        stats.setLuckLevel(3);
        stats.setWeightLevel(3);
        // External progression drives the same stored XP that getRodLevel and
        // addRodEnchant use, so the point budget still applies.
        plugin.getConfig().set("rods.internal-xp", false);

        assertTrue(plugin.rods().repairExcessEnchants(player).repaired());

        assertEquals(0, stats.lureLevel() + stats.luckLevel() + stats.weightLevel());
        assertEquals(5, plugin.rods().getCustomRod(player).enchantPointsAvailable());
    }

    @Test
    void aRodStoredInAContainerLosesItsOldTooltipWhenTheBudgetIsReset() {
        Player player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setLureLevel(5);
        stats.setLuckLevel(5);
        stats.setWeightLevel(5);
        ItemStack stale = plugin.rods().items().create(plugin.rods().getCustomRod(player));
        Inventory chest = Bukkit.createInventory(null, 9);
        chest.setItem(0, stale);
        assertTrue(loreOf(stale).contains("Lure 5"), "the fixture must show the old tooltip");

        plugin.rods().repairExcessEnchants(player);
        player.openInventory(chest);

        ItemStack fixed = chest.getItem(0);
        assertNotNull(fixed);
        assertEquals(0, plugin.rods().items().weightLevel(fixed));
        String lore = loreOf(fixed);
        assertFalse(lore.contains("Lure 5"), lore);
        assertFalse(lore.contains("Luck of the Sea 5"), lore);
        assertFalse(lore.contains("Weight 5"), lore);
        assertTrue(lore.contains("5 enchant point(s) available"), lore);
    }

    @Test
    void aStaleWeightOnTheItemIsCorrectedFromStats() {
        Player player = rodOwner();
        PlayerStats stats = statsOf(player);
        int level = plugin.rods().getRodLevel(player);
        ItemStack stale = plugin.rods().items().create(new CustomRodView(
                player.getUniqueId(), stats.xp(), level, plugin.rods().maxLevel(),
                plugin.rods().xpForLevel(Math.min(plugin.rods().maxLevel(), level + 1)),
                "", "", 0, 0, 5, plugin.rods().enchantPointsFor(level), 5));
        player.getInventory().addItem(stale);
        stats.setWeightLevel(0); // the stats record is the source of truth

        plugin.rods().normalizeCustomRodEnchantments(player);

        assertEquals(0, plugin.rods().items().weightLevel(ownedRod(player)));
    }

    @Test
    void pointDisplayFollowsStoredXpEvenWhenTheItemLevelIsExternal() {
        Player player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(5)); // 2 points
        stats.setLureLevel(1);
        plugin.getConfig().set("rods.auto-upgrade", false);
        int externalLevel = 20;
        ItemStack external = plugin.rods().items().create(new CustomRodView(
                player.getUniqueId(), stats.xp(), externalLevel, plugin.rods().maxLevel(),
                plugin.rods().xpForLevel(externalLevel + 1), "", "", 1, 0, 5,
                plugin.rods().enchantPointsFor(externalLevel), 6));
        player.getInventory().addItem(external);

        // The stale Weight forces a re-render, which must keep the external
        // level but take the point pool from the XP level addRodEnchant uses.
        plugin.rods().normalizeCustomRodEnchantments(player);

        ItemStack fixed = ownedRod(player);
        assertEquals(externalLevel, plugin.rods().items().level(fixed),
                "external item progression must not be replaced by the XP level");
        assertTrue(loreOf(fixed).contains("1 enchant point(s) available"), loreOf(fixed));
    }

    @Test
    void theResetAndRefundArePersisted() {
        Player player = rodOwner();
        PlayerStats stats = statsOf(player);
        stats.setLureLevel(5);
        stats.setLuckLevel(5);
        stats.setWeightLevel(5);
        addRod(player);

        plugin.rods().repairExcessEnchants(player);
        plugin.stats().saveNow();
        plugin.stats().load();

        PlayerStats reloaded = plugin.stats().get(player.getUniqueId());
        assertNotNull(reloaded);
        assertEquals(0, reloaded.lureLevel() + reloaded.luckLevel() + reloaded.weightLevel(),
                "the cleared levels must reach stats.yml");
    }
}
