package dev.openfish.achievements;

import dev.openfish.PluginTestBase;
import dev.openfish.gui.GuiHolder;
import dev.openfish.gui.GuiType;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.Bait;
import dev.openfish.fishing.CatchRoller;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import dev.openfish.fishing.SpecialFish;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Achievements are persistent, one-shot unlocks checked from live progress. */
class AchievementTest extends PluginTestBase {
    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return player;
    }

    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private Catch ordinary(SizeTier tier) {
        FishSpecies species = FishSpecies.COD;
        return new Catch(species,
                species.minKg() + 0.5 * (species.maxKg() - species.minKg()),
                species.minCm() + 0.5 * (species.maxCm() - species.minCm()),
                tier, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis());
    }

    private Catch trophy() {
        FishSpecies species = FishSpecies.COD;
        return new Catch(species, species.maxKg(), species.maxCm(),
                SizeTier.TROPHY, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis());
    }

    private Catch special(SpecialFish special) {
        FishSpecies species = special.species();
        return new Catch(species,
                species.minKg() + 0.5 * (species.maxKg() - species.minKg()),
                species.minCm() + 0.5 * (species.maxCm() - species.minCm()),
                SizeTier.HUGE, CatchTier.OUTSTANDING, "test", "Test Spot", 50,
                System.currentTimeMillis(), special);
    }

    private void record(PlayerMock player, Catch caught) {
        plugin.stats().record(player, caught);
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
    void firstCatchUnlocksOnceAndNotifies() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        Catch caught = ordinary(SizeTier.AVERAGE);
        record(player, caught);

        plugin.achievements().checkCatch(player, caught);

        assertTrue(stats.hasAchievement(Achievement.FIRST_CATCH.id()));
        assertEquals(1, plugin.achievements().unlockedCount(stats));
        String message = ChatColor.stripColor(player.nextMessage());
        assertNotNull(message);
        assertTrue(message.contains("First Catch"), message);

        plugin.achievements().checkCatch(player, caught);
        assertNull(player.nextMessage(), "an unlocked achievement must not announce twice");
    }

    @Test
    void fishMilestonesUnlockAtTenHundredAndThousand() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        Catch caught = ordinary(SizeTier.AVERAGE);

        for (int i = 0; i < 10; i++) {
            record(player, caught);
        }
        plugin.achievements().checkCatch(player, caught);
        assertTrue(stats.hasAchievement(Achievement.TEN_FISH.id()));
        assertFalse(stats.hasAchievement(Achievement.HUNDRED_FISH.id()));

        for (int i = 10; i < 100; i++) {
            record(player, caught);
        }
        plugin.achievements().checkCatch(player, caught);
        assertTrue(stats.hasAchievement(Achievement.HUNDRED_FISH.id()));
        assertFalse(stats.hasAchievement(Achievement.THOUSAND_FISH.id()));

        for (int i = 100; i < 1000; i++) {
            record(player, caught);
        }
        plugin.achievements().checkCatch(player, caught);
        assertTrue(stats.hasAchievement(Achievement.THOUSAND_FISH.id()));
        assertEquals(1000, stats.totalFish());
    }

    @Test
    void trophyStreakRodAndBaitUseLiveProgress() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);

        Catch trophy = trophy();
        record(player, trophy);
        plugin.achievements().checkCatch(player, trophy);
        assertTrue(stats.hasAchievement(Achievement.TROPHY_CATCH.id()));
        assertEquals(1, plugin.achievements().progress(Achievement.TROPHY_CATCH, player, stats));

        for (int i = 0; i < 10; i++) {
            record(player, ordinary(SizeTier.LARGE));
        }
        plugin.achievements().check(player);
        assertTrue(stats.hasAchievement(Achievement.STREAK_10.id()));

        stats.setXp(plugin.rods().xpForLevel(10));
        plugin.achievements().check(player);
        assertTrue(stats.hasAchievement(Achievement.ROD_LEVEL_10.id()));

        stats.setBaitLevel(Bait.MAX_LEVEL);
        plugin.achievements().check(player);
        assertTrue(stats.hasAchievement(Achievement.BAIT_MASTER.id()));
    }

    @Test
    void aTrophyInHistoryUnlocksEvenWhenTheBiggestIsNotATrophy() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        Catch whale = new Catch(FishSpecies.BLUE_WHALE, FishSpecies.BLUE_WHALE.minKg(), 2000,
                SizeTier.AVERAGE, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis());
        record(player, whale);
        Catch trophyGuppy = new Catch(FishSpecies.GUPPY, FishSpecies.GUPPY.maxKg(), 5,
                SizeTier.TROPHY, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis());
        record(player, trophyGuppy);

        plugin.achievements().check(player);

        assertTrue(stats.hasAchievement(Achievement.TROPHY_CATCH.id()));
    }

    @Test
    void nemoAndDoryUnlockTheirOwnAchievements() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);

        assertEquals(0, plugin.achievements().progress(Achievement.FINDING_NEMO, player, stats));
        Catch nemo = special(SpecialFish.NEMO);
        record(player, nemo);
        plugin.achievements().checkCatch(player, nemo);
        assertTrue(stats.hasAchievement(Achievement.FINDING_NEMO.id()));
        assertFalse(stats.hasAchievement(Achievement.FINDING_DORY.id()));
        assertEquals(1, plugin.achievements().progress(Achievement.FINDING_NEMO, player, stats));

        Catch dory = special(SpecialFish.DORY);
        record(player, dory);
        plugin.achievements().checkCatch(player, dory);
        assertTrue(stats.hasAchievement(Achievement.FINDING_DORY.id()));
    }

    @Test
    void theLegendaryVariantSurvivesAStatsReload() {
        PlayerMock player = angler();
        UUID uuid = player.getUniqueId();
        record(player, special(SpecialFish.NEMO));

        assertTrue(plugin.stats().saveNow());
        plugin.stats().load();

        PlayerStats reloaded = plugin.stats().get(uuid);
        assertNotNull(reloaded);
        assertNotNull(reloaded.last());
        assertEquals(SpecialFish.NEMO, reloaded.last().special());
        assertFalse(reloaded.history().isEmpty());
        assertEquals(SpecialFish.NEMO, reloaded.history().get(0).special());
    }

    @Test
    void unlocksAreWrittenToStatsAndSurviveAReload() {
        PlayerMock player = angler();
        UUID uuid = player.getUniqueId();
        PlayerStats stats = statsOf(player);
        Catch caught = ordinary(SizeTier.AVERAGE);
        record(player, caught);
        plugin.achievements().checkCatch(player, caught);

        assertTrue(plugin.stats().saveNow());
        plugin.stats().load();

        PlayerStats reloaded = plugin.stats().get(uuid);
        assertNotNull(reloaded);
        assertTrue(reloaded.hasAchievement(Achievement.FIRST_CATCH.id()));
    }

    @Test
    void theAchievementMenuShowsTheUnlockedBadge() {
        PlayerMock player = angler();
        Catch caught = ordinary(SizeTier.AVERAGE);
        record(player, caught);
        plugin.achievements().checkCatch(player, caught);

        plugin.gui().openAchievements(player);

        Inventory top = player.getOpenInventory().getTopInventory();
        ItemStack first = top.getItem(10);
        assertNotNull(first);
        assertEquals(Material.COD, first.getType());
        assertNotNull(first.getItemMeta());
        assertNotNull(first.getItemMeta().displayName());
        String name = PlainTextComponentSerializer.plainText()
                .serialize(first.getItemMeta().displayName());
        assertTrue(name.contains("First Catch"), name);
    }

    @Test
    void theMainMenuExposesTheAchievementsButton() {
        PlayerMock player = angler();

        plugin.gui().openMain(player);

        ItemStack button = player.getOpenInventory().getTopInventory().getItem(32);
        assertNotNull(button);
        assertNotNull(button.getItemMeta());
        assertEquals("main-achievements", button.getItemMeta().getPersistentDataContainer()
                .get(plugin.gui().actionKey(), PersistentDataType.STRING));
    }

    @Test
    void clickingTheMainMenuButtonOpensTheAchievementsMenu() {
        PlayerMock player = angler();
        plugin.gui().openMain(player);
        InventoryView view = player.getOpenInventory();

        InventoryClickEvent click = new InventoryClickEvent(view,
                InventoryType.SlotType.CONTAINER, 32, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(click);

        InventoryHolder holder = player.getOpenInventory().getTopInventory().getHolder();
        assertTrue(holder instanceof GuiHolder);
        assertEquals(GuiType.ACHIEVEMENTS, ((GuiHolder) holder).type());
    }

    @Test
    void theXpApiPathUnlocksRodMaster() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(9));
        long amount = plugin.rods().xpForLevel(10) - stats.xp();

        plugin.rods().addFishingXp(player, amount);

        assertTrue(stats.hasAchievement(Achievement.ROD_LEVEL_10.id()));
    }

    @Test
    void anExplicitRodUpgradeUnlocksRodMaster() {
        plugin.getConfig().set("rods.auto-upgrade", false);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        assertTrue(plugin.rods().giveCustomRod(player));
        stats.setXp(plugin.rods().xpForLevel(10));

        assertTrue(plugin.rods().upgradeRod(player));

        assertTrue(stats.hasAchievement(Achievement.ROD_LEVEL_10.id()));
    }

    @Test
    void theLegendaryChanceCanBeForcedAndIsCarriedByTheItem() {
        assertEquals("0.00001", plugin.config().setting("fishing.legendary-chance").defaultValue());
        plugin.getConfig().set("fishing.legendary-chance", 1.0);
        CatchRoller roller = new CatchRoller(plugin.config());

        Catch legendary = roller.roll(null, false, false, null, 1);

        assertTrue(legendary.legendary());
        assertNotNull(legendary.special());
        assertEquals(CatchTier.OUTSTANDING, legendary.catchTier());
        assertTrue(legendary.displayName().equals("Nemo")
                || legendary.displayName().equals("Dory"));
        ItemStack item = plugin.fishItems().create(legendary);
        assertEquals(legendary.special(), plugin.fishItems().special(item));
        assertNotNull(item.getItemMeta());
        String name = PlainTextComponentSerializer.plainText()
                .serialize(item.getItemMeta().displayName());
        assertTrue(name.contains(legendary.displayName()), name);
        assertTrue(loreOf(item).contains("LEGENDARY FIND"), loreOf(item));

        plugin.getConfig().set("fishing.legendary-chance", 0.0);
        Catch normal = new CatchRoller(plugin.config()).roll(null, false, false, null, 1);
        assertNull(normal.special());
        assertFalse(normal.legendary());
    }
}
