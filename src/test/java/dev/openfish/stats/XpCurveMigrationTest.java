package dev.openfish.stats;

import dev.openfish.OpenFishPlugin;
import dev.openfish.api.CustomRodView;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * The widening XP curve changed what a stored XP total buys. Upgrading has to
 * rescale existing players once, not wipe their progression and not charge
 * them twice.
 */
class XpCurveMigrationTest {
    private static final UUID ANGLER = UUID.fromString("00000000-0000-0000-0000-000000000071");

    private ServerMock server;
    private OpenFishPlugin plugin;

    @AfterEach
    void tearDown() {
        if (MockBukkit.isMocked()) {
            MockBukkit.unmock();
        }
    }

    private static String dataFolderName() throws IOException {
        try (InputStream stream = XpCurveMigrationTest.class.getClassLoader()
                .getResourceAsStream("plugin.yml")) {
            assertNotNull(stream, "plugin.yml must be on the test classpath");
            YamlConfiguration description = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
            return description.getString("name") + "-" + description.getString("version");
        }
    }

    /** Boots OpenFish with a stats.yml written by the given stats version. */
    private Path boot(int version, long xp) throws IOException {
        return boot(version, xp, null);
    }

    /**
     * Boots with an optional config.yml fragment, so a test can turn off
     * internal XP before the plugin reads the stats file.
     */
    private Path boot(int version, long xp, String configFragment) throws IOException {
        server = MockBukkit.mock();
        Path folder = server.getPluginsFolder().toPath().resolve(dataFolderName());
        Files.createDirectories(folder);
        if (configFragment != null) {
            Files.writeString(folder.resolve("config.yml"), configFragment, StandardCharsets.UTF_8);
        }
        Files.writeString(folder.resolve("stats.yml"),
                "version: " + version + "\n"
                        + "players:\n"
                        + "  " + ANGLER + ":\n"
                        + "    name: Angler\n"
                        + "    xp: " + xp + "\n",
                StandardCharsets.UTF_8);
        plugin = MockBukkit.load(OpenFishPlugin.class);
        return folder;
    }

    @Test
    void aLevelSeventyOnePlayerKeepsThreeQuartersOfTheirXpAtTheNewLevel() throws IOException {
        Path folder = boot(1, 17_500, "rods:\n  max-level: 100\n"); // level 71 under the old flat 250 curve

        assertEquals(13_125, plugin.stats().xp(ANGLER),
                "migration must remove 25% of the stored XP");
        assertEquals(17, plugin.rods().getRodLevel(ANGLER),
                "the new curve turns that XP total into level 17");

        Path backup;
        try (var files = Files.list(folder)) {
            backup = files.filter(path -> path.getFileName().toString()
                            .startsWith("stats-before-xp-curve-"))
                    .findFirst().orElse(null);
        }
        assertNotNull(backup, "stats.yml has to be backed up before the cut");
        YamlConfiguration original = YamlConfiguration.loadConfiguration(backup.toFile());
        assertEquals(17_500, original.getLong("players." + ANGLER + ".xp"),
                "the backup has to hold the XP from before the migration");

        YamlConfiguration saved = YamlConfiguration.loadConfiguration(
                folder.resolve("stats.yml").toFile());
        assertEquals(StatsStore.VERSION, saved.getInt("version"),
                "the file has to record the migration");
        assertEquals(13_125, saved.getLong("players." + ANGLER + ".xp"),
                "the scaled XP has to reach the file");
    }

    @Test
    void aSecondBootDoesNotRemoveAnotherQuarter() throws IOException {
        boot(StatsStore.VERSION, 10_000);

        assertEquals(10_000, plugin.stats().xp(ANGLER),
                "the version marker has to keep the cut to one migration");
    }

    @Test
    void externalXpIsLeftAloneAndKeepsTheOldMarker() throws IOException {
        Path folder = boot(1, 10_000,
                "rods:\n  internal-xp: false\n  max-level: 100\n");

        assertEquals(10_000, plugin.stats().xp(ANGLER),
                "another plugin owns the XP, so the migration must not cut it");
        plugin.stats().saveNow();
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(
                folder.resolve("stats.yml").toFile());
        assertEquals(1, saved.getInt("version"),
                "the unapplied migration has to stay pending for when internal XP returns");
    }

    @Test
    void aFutureStatsVersionNeitherCutsNorGetsDowngraded() throws IOException {
        Path folder = boot(StatsStore.VERSION + 1, 10_000, "rods:\n  max-level: 100\n");

        assertEquals(10_000, plugin.stats().xp(ANGLER),
                "the cut is scoped to the old stats version, not every later one");
        plugin.stats().saveNow();
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(
                folder.resolve("stats.yml").toFile());
        assertEquals(StatsStore.VERSION + 1, saved.getInt("version"),
                "an older build must keep a newer file's version marker");
    }

    @Test
    void aStaleRodLevelIsRewrittenToTheLevelItsXpGrants() throws IOException {
        boot(StatsStore.VERSION, 0);
        Player player = server.addPlayer();
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName()).setXp(13_125);
        CustomRodView stale = new CustomRodView(player.getUniqueId(), 13_125, 71,
                plugin.rods().maxLevel(), plugin.rods().xpForLevel(plugin.rods().maxLevel()),
                "", "", 0, 0, 0, 0, 0);
        player.getInventory().addItem(plugin.rods().items().create(stale));

        plugin.rods().reconcileRodLevel(player);

        ItemStack rod = null;
        for (ItemStack item : player.getInventory().getContents()) {
            if (plugin.rods().items().isCustomRod(item)) {
                rod = item;
            }
        }
        assertNotNull(rod, "the player should still own the rod");
        assertEquals(17, plugin.rods().items().level(rod),
                "the item's stored level has to follow the new curve");
    }
}
