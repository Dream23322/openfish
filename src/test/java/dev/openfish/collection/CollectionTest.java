package dev.openfish.collection;

import dev.openfish.PluginTestBase;
import dev.openfish.achievements.Achievement;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import dev.openfish.gui.GuiType;
import dev.openfish.gui.GuiHolder;
import dev.openfish.stats.PlayerStats;
import dev.openfish.stats.SpeciesRecord;
import dev.openfish.stats.StatsStore;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The long track: species discovery, personal bests and tier rewards. */
class CollectionTest extends PluginTestBase {
    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return player;
    }

    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private Catch catchOf(FishSpecies species, double kg) {
        return catchOf(species, kg, SizeTier.AVERAGE);
    }

    private Catch catchOf(FishSpecies species, double kg, SizeTier sizeTier) {
        return new Catch(species, kg, kg * 10,
                sizeTier, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis());
    }

    private String loreOf(ItemStack item) {
        List<net.kyori.adventure.text.Component> lines = item == null ? null : item.lore();
        if (lines == null) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        for (var line : lines) {
            text.append(plain.serialize(line)).append('\n');
        }
        return text.toString();
    }

    @Test
    void theFirstCatchFillsAnEntryAndPaysTierScaledCoins() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        long before = stats.coins();

        CollectionManager.Result result = plugin.collection().record(player, catchOf(FishSpecies.COD, 2));

        assertTrue(result.firstCatch());
        assertEquals(1, result.unique());
        assertEquals(1, stats.speciesCount());
        assertEquals(5L * FishSpecies.COD.tier(), stats.coins() - before,
                "the default is five coins per tier");
    }

    @Test
    void laterCatchesKeepTheBestAndDoNotPayTwice() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        plugin.collection().record(player, catchOf(FishSpecies.COD, 2));
        long afterFirst = stats.coins();

        CollectionManager.Result second = plugin.collection().record(player, catchOf(FishSpecies.COD, 9));

        assertFalse(second.firstCatch());
        assertEquals(1, stats.speciesCount());
        assertEquals(afterFirst, stats.coins(), "only the first catch pays");
        SpeciesRecord record = stats.speciesRecord("COD");
        assertNotNull(record);
        assertEquals(2, record.count());
        assertEquals(9.0, record.bestKg(), 0.0001);
    }

    @Test
    void completingATierPaysTheTierRewardOnlyOnce() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        List<FishSpecies> tierOne = new ArrayList<>();
        for (FishSpecies species : FishSpecies.values()) {
            if (species.tier() == 1) {
                tierOne.add(species);
            }
        }

        boolean completed = false;
        long lastReward = 0;
        for (int index = 0; index < tierOne.size(); index++) {
            long before = stats.coins();
            CollectionManager.Result result = plugin.collection().record(
                    player, catchOf(tierOne.get(index), 2));
            completed |= result.tierCompleted();
            if (index == tierOne.size() - 1) {
                lastReward = stats.coins() - before;
            }
        }

        assertTrue(completed, "the last tier-1 species has to complete the tier");
        assertEquals(205, lastReward, "the last catch pays 5 first-catch coins and the 200 tier reward");
        assertEquals(plugin.collection().tierTotal(1), plugin.collection().tierCaught(stats, 1));
        assertTrue(plugin.collection().tierComplete(stats, 1));

        long balance = stats.coins();
        CollectionManager.Result again = plugin.collection().record(
                player, catchOf(tierOne.get(tierOne.size() - 1), 3));
        assertFalse(again.tierCompleted());
        assertEquals(balance, stats.coins(), "a completed tier must not pay again");
    }

    @Test
    void discoveringEverySpeciesUnlocksTheCompleteLogAchievement() {
        PlayerMock player = angler();
        for (FishSpecies species : FishSpecies.values()) {
            plugin.collection().record(player, catchOf(species, 2));
        }

        plugin.achievements().check(player);

        assertTrue(statsOf(player).hasAchievement(Achievement.COLLECTION_ALL.id()));
    }

    @Test
    void statsShowsCollectionProgress() {
        PlayerMock player = angler();
        plugin.collection().record(player, catchOf(FishSpecies.COD, 2));

        player.performCommand("openfish stats");
        String messages = drainMessages(player);

        assertTrue(messages.contains("Collection:"), messages);
        assertTrue(messages.contains(Integer.toString(FishSpecies.values().length)), messages);
        assertTrue(messages.contains("species"), messages);
    }

    private String drainMessages(PlayerMock player) {
        StringBuilder text = new StringBuilder();
        String message;
        while ((message = player.nextMessage()) != null) {
            text.append(message).append('\n');
        }
        return text.toString();
    }

    @Test
    void discoveringTwentyFiveSpeciesUnlocksTheNaturalistAchievement() {
        PlayerMock player = angler();
        int recorded = 0;
        for (FishSpecies species : FishSpecies.values()) {
            if (recorded >= 25) {
                break;
            }
            plugin.collection().record(player, catchOf(species, 2));
            recorded++;
        }

        plugin.achievements().check(player);

        assertTrue(statsOf(player).hasAchievement(Achievement.COLLECTION_25.id()));
        assertFalse(statsOf(player).hasAchievement(Achievement.COLLECTION_ALL.id()));
    }

    @Test
    void theLogSurvivesAStatsSaveAndReload() {
        PlayerMock player = angler();
        UUID uuid = player.getUniqueId();
        plugin.collection().record(player, catchOf(FishSpecies.SALMON, 4));
        plugin.collection().record(player, catchOf(FishSpecies.SALMON, 7));

        assertTrue(plugin.stats().saveNow());
        StatsStore store = new StatsStore(plugin);
        Map<UUID, PlayerStats> loaded = store.load();
        PlayerStats reloaded = loaded.get(uuid);

        assertNotNull(reloaded);
        SpeciesRecord record = reloaded.speciesRecord("SALMON");
        assertNotNull(record);
        assertEquals(2, record.count());
        assertEquals(7.0, record.bestKg(), 0.0001);
    }

    @Test
    void aMalformedSpeciesRowIsSkippedOnImport() throws Exception {
        PlayerMock player = angler();
        UUID uuid = player.getUniqueId();
        Path file = plugin.getDataFolder().toPath().resolve("stats.yml");
        Files.createDirectories(file.getParent());
        Files.writeString(file,
                "version: 3\n"
                        + "players:\n"
                        + "  " + uuid + ":\n"
                        + "    name: Angler\n"
                        + "    species:\n"
                        + "      COD: broken\n"
                        + "      SALMON:\n"
                        + "        count: 2\n"
                        + "        best-kg: 5.0\n",
                StandardCharsets.UTF_8);

        StatsStore store = new StatsStore(plugin);
        Map<UUID, PlayerStats> loaded = store.load();
        assertNotNull(loaded.get(uuid));
        assertEquals(1, loaded.get(uuid).speciesCount(), "the valid row has to import");
        assertNotNull(loaded.get(uuid).speciesRecord("SALMON"));
        assertNull(loaded.get(uuid).speciesRecord("COD"), "the malformed row has to be skipped");
    }

    @Test
    void aVersionTwoFileIsSavedAsVersionThree() throws Exception {
        PlayerMock player = angler();
        UUID uuid = player.getUniqueId();
        Path file = plugin.getDataFolder().toPath().resolve("stats.yml");
        Files.createDirectories(file.getParent());
        Files.writeString(file,
                "version: 2\n"
                        + "players:\n"
                        + "  " + uuid + ":\n"
                        + "    name: Angler\n"
                        + "    xp: 10\n",
                StandardCharsets.UTF_8);

        StatsStore store = new StatsStore(plugin);
        Map<UUID, PlayerStats> loaded = store.load();
        assertNotNull(loaded.get(uuid));
        assertEquals(0, loaded.get(uuid).speciesCount(), "an old file starts with an empty log");
        store.markSchemaCurrent();
        assertTrue(store.saveNow(loaded.values()));

        StatsStore reloaded = new StatsStore(plugin);
        Map<UUID, PlayerStats> after = reloaded.load();
        assertEquals(StatsStore.VERSION, reloaded.loadedVersion());
        assertEquals(10, after.get(uuid).xp());
    }

    @Test
    void theMainMenuAndTheLogShowCollectionProgress() {
        PlayerMock player = angler();
        plugin.collection().record(player, catchOf(FishSpecies.COD, 2));

        plugin.gui().openMain(player);
        ItemStack button = player.getOpenInventory().getTopInventory().getItem(24);
        assertNotNull(button);
        assertEquals("main-collection", button.getItemMeta().getPersistentDataContainer()
                .get(plugin.gui().actionKey(), PersistentDataType.STRING));

        plugin.gui().openCollection(player, 1);
        Inventory top = player.getOpenInventory().getTopInventory();
        assertTrue(top.getHolder() instanceof GuiHolder);
        assertEquals(GuiType.COLLECTION, ((GuiHolder) top.getHolder()).type());
        ItemStack first = top.getItem(10);
        assertNotNull(first);
        assertEquals(FishSpecies.COD.material(), first.getType());
    }

    @Test
    void sizeMilestonesUnlockCascadePayOnceAndPersist() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        plugin.collection().record(player, catchOf(FishSpecies.COD, 2));
        long before = stats.coins();

        CollectionManager.Result huge = plugin.collection().record(
                player, catchOf(FishSpecies.COD, 9, SizeTier.HUGE));

        assertEquals(List.of(SizeMilestone.LARGE, SizeMilestone.HUGE), huge.sizeMilestones());
        long base = plugin.config().collectionSizeMilestoneCoins();
        assertEquals(base * 1 + base * 2, stats.coins() - before,
                "a Huge catch unlocks Large and Huge once each");
        assertTrue(plugin.collection().hasSizeMilestone(stats, "COD", SizeMilestone.LARGE));
        assertTrue(plugin.collection().hasSizeMilestone(stats, "COD", SizeMilestone.HUGE));
        assertFalse(plugin.collection().hasSizeMilestone(stats, "COD", SizeMilestone.TROPHY));

        long afterHuge = stats.coins();
        CollectionManager.Result again = plugin.collection().record(
                player, catchOf(FishSpecies.COD, 10, SizeTier.HUGE));
        assertTrue(again.sizeMilestones().isEmpty(), "an earned size record never pays twice");
        assertEquals(afterHuge, stats.coins());

        CollectionManager.Result trophy = plugin.collection().record(
                player, catchOf(FishSpecies.COD, 12, SizeTier.TROPHY));
        assertEquals(List.of(SizeMilestone.TROPHY), trophy.sizeMilestones());
        assertEquals(base * 4, stats.coins() - afterHuge,
                "Trophy pays only its own milestone after Large and Huge are owned");
        assertEquals(3, plugin.collection().sizeMilestonesUnlocked(stats));

        assertTrue(plugin.stats().saveNow());
        plugin.stats().load();
        PlayerStats reloaded = plugin.stats().get(player.getUniqueId());
        assertNotNull(reloaded);
        assertTrue(plugin.collection().hasSizeMilestone(reloaded, "COD", SizeMilestone.TROPHY));
        assertEquals(3, plugin.collection().sizeMilestonesUnlocked(reloaded));
    }

    @Test
    void theFishingLogShowsSizeRecordMilestones() {
        PlayerMock player = angler();
        plugin.collection().record(player, catchOf(FishSpecies.COD, 2, SizeTier.AVERAGE));
        plugin.collection().record(player, catchOf(FishSpecies.COD, 9, SizeTier.LARGE));

        plugin.gui().openCollection(player, 1);
        Inventory top = player.getOpenInventory().getTopInventory();
        String header = loreOf(top.getItem(4));
        assertTrue(header.contains("Size records: 1/"
                + plugin.collection().sizeMilestoneTotal()), header);
        String entry = loreOf(top.getItem(10));
        assertTrue(entry.contains("Records: Large | Huge | Trophy"), entry);
    }

    @Test
    void theSpeciesLeaderboardRanksByUniqueDiscoveries() {
        PlayerMock player = angler();
        plugin.collection().record(player, catchOf(FishSpecies.COD, 2));
        plugin.collection().record(player, catchOf(FishSpecies.SALMON, 3));

        var top = plugin.stats().topBySpecies(10);

        assertEquals(1, top.size());
        assertEquals("2", top.get(0).value());
    }
}
