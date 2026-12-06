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
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
        return new Catch(species, kg, kg * 10,
                SizeTier.AVERAGE, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis());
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
    void completingATierPaysTheTierReward() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        boolean completed = false;
        for (FishSpecies species : FishSpecies.values()) {
            if (species.tier() != 1) {
                continue;
            }
            CollectionManager.Result result = plugin.collection().record(player, catchOf(species, 2));
            completed |= result.tierCompleted();
        }

        assertTrue(completed, "the last tier-1 species has to complete the tier");
        assertEquals(plugin.collection().tierTotal(1), plugin.collection().tierCaught(stats, 1));
        assertTrue(plugin.collection().tierComplete(stats, 1));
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
    void aVersionTwoFileLoadsWithoutSpeciesAndIsSavedAsVersionThree() throws Exception {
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

        String saved = store.toYaml(loaded.values());
        assertTrue(saved.contains("version: 3"), saved);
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
    void theSpeciesLeaderboardRanksByUniqueDiscoveries() {
        PlayerMock player = angler();
        plugin.collection().record(player, catchOf(FishSpecies.COD, 2));
        plugin.collection().record(player, catchOf(FishSpecies.SALMON, 3));

        var top = plugin.stats().topBySpecies(10);

        assertEquals(1, top.size());
        assertEquals("2", top.get(0).value());
    }
}
