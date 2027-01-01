package dev.openfish.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Upgraded servers must keep the cooldown they were actually using.
 *
 * <p>copyDefaults used to run before the migration, so
 * {@code combat.out-of-combat-seconds} was already present with its default 60
 * and the old {@code autorod.damage-cooldown-seconds} value was dropped. The
 * tests below apply defaults first on purpose: that is the order in which the
 * bug appeared.</p>
 */
class ConfigMigrationTest {
    private static YamlConfiguration bundledDefaults() throws IOException, InvalidConfigurationException {
        try (InputStream stream = ConfigMigrationTest.class.getClassLoader()
                .getResourceAsStream("config.yml")) {
            assertNotNull(stream, "the bundled config.yml must be on the test classpath");
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
    }

    /** A config.yml written by the release before the combat window existed. */
    private static YamlConfiguration oldServerConfig() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("autorod.prevent-damage", false);
        config.set("autorod.damage-cooldown-seconds", 90);
        config.set("autorod.check-interval-ticks", 40);
        config.set("rods.require-permission", true);
        config.set("rods.enchant-levels", 3);
        return config;
    }

    @Test
    void legacyCooldownWinsEvenWhenDefaultsWereCopiedFirst()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = oldServerConfig();
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());
        // With defaults applied the new key already answers 60, which is exactly
        // what made the old "only fill in a missing key" migration a no-op.
        assertEquals(60, config.getInt("combat.out-of-combat-seconds"));

        ConfigMigrations.apply(config);

        assertEquals(90, config.getInt("combat.out-of-combat-seconds"),
                "the server's configured cooldown must be carried over, not the default");
        assertFalse(config.contains("autorod.damage-cooldown-seconds"),
                "the legacy key has to be removed so the migration runs once");
    }

    @Test
    void migrationIsReported() {
        YamlConfiguration config = oldServerConfig();

        List<String> notes = ConfigMigrations.apply(config);

        assertTrue(notes.stream().anyMatch(note -> note.contains("damage-cooldown-seconds")
                        && note.contains("90s")),
                "the upgrade must be visible in the log: " + notes);
    }

    @Test
    void obsoleteRodKeysAreRemoved() {
        YamlConfiguration config = oldServerConfig();

        ConfigMigrations.apply(config);

        assertFalse(config.contains("rods.require-permission"));
        assertFalse(config.contains("rods.enchant-levels"));
    }

    @Test
    void theStockLevelUpMessagesAreReplacedWithTheBundledText()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.rod-level-up",
                "<aqua>Fishing Rod Level <white><level></white> <dark_gray>| <aqua><xp> XP");
        config.set("messages.rod-level-up-compact",
                "<gold><bold>!! You are now fishing level <level> !!</bold></gold>");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        List<String> notes = ConfigMigrations.apply(config);

        YamlConfiguration defaults = bundledDefaults();
        assertEquals(defaults.getString("messages.rod-level-up"),
                config.getString("messages.rod-level-up"),
                "the stock level-up message has to become the bundled text");
        assertEquals(defaults.getString("messages.rod-level-up-compact"),
                config.getString("messages.rod-level-up-compact"));
        assertTrue(notes.stream().anyMatch(note -> note.contains("level-up message")),
                "the upgrade must be visible in the log: " + notes);
    }

    @Test
    void theLegacyLevelUpMessagesAreReplacedWithTheBundledText()
            throws IOException, InvalidConfigurationException {
        String legacy = "&g[&r&f&ke&r&g] &rYou are now &bFishing Level &r&6{level}&r! &g[&r&f&ke&r&g]";
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.rod-level-up", legacy);
        config.set("messages.rod-level-up-compact", legacy);
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        List<String> notes = ConfigMigrations.apply(config);

        YamlConfiguration defaults = bundledDefaults();
        assertEquals(defaults.getString("messages.rod-level-up"),
                config.getString("messages.rod-level-up"),
                "a server with the legacy ampersand text has to get the bundled text");
        assertEquals(defaults.getString("messages.rod-level-up-compact"),
                config.getString("messages.rod-level-up-compact"));
        assertTrue(notes.stream().anyMatch(note -> note.contains("level-up message")),
                "the upgrade must be visible in the log: " + notes);
    }

    @Test
    void aLegacyLevelUpMessageIsReplacedWhateverTheColours()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.rod-level-up",
                "&9[&r&f&ke&r&9] &rYou are now &eFishing Level &r&6{level}&r! &9[&r&f&ke&r&9]");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);

        assertEquals(bundledDefaults().getString("messages.rod-level-up"),
                config.getString("messages.rod-level-up"),
                "the colour codes of an old copy must not hide it from the upgrade");
    }

    @Test
    void anOldWordingInTheOtherLevelUpKeyIsReplaced()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.rod-level-up",
                "<gold><bold>!! You are now fishing level <level> !!</bold></gold>");
        config.set("messages.rod-level-up-compact",
                "<aqua>Fishing Rod Level <white><level></white> <dark_gray>| <aqua><xp> XP");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);

        YamlConfiguration defaults = bundledDefaults();
        assertEquals(defaults.getString("messages.rod-level-up"),
                config.getString("messages.rod-level-up"));
        assertEquals(defaults.getString("messages.rod-level-up-compact"),
                config.getString("messages.rod-level-up-compact"));
    }

    @Test
    void theStockPrestigeReadyMessageGetsTheResetWarning()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.prestige-ready",
                "<gold><bold>PRESTIGE READY</bold></gold> <gray>Run <white>/openfish prestige</white>"
                        + " to climb again with stars and a permanent XP bonus."
                        + " <dark_gray>(<prestige>/<max>)</dark_gray>");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        List<String> notes = ConfigMigrations.apply(config);

        assertTrue(config.getString("messages.prestige-ready")
                        .contains("Resets XP, enchants and coins."),
                "the stock ready message must warn that coins reset");
        assertEquals(bundledDefaults().getString("messages.prestige-ready"),
                config.getString("messages.prestige-ready"));
        assertTrue(notes.stream().anyMatch(note -> note.contains("prestige-ready")),
                "the upgrade must be visible in the log: " + notes);
    }

    @Test
    void aLegacyPrestigeReadyMessageIsUpgradedWhateverTheColours()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.prestige-ready",
                "&6&lPRESTIGE READY &7Run &f/openfish prestige&7 to climb again with stars"
                        + " and a permanent XP bonus. &8(<prestige>/<max>)");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);

        assertEquals(bundledDefaults().getString("messages.prestige-ready"),
                config.getString("messages.prestige-ready"));
    }

    @Test
    void anEditedPrestigeReadyMessageIsKept() throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.prestige-ready", "<red>Ready to prestige!</red>");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);

        assertEquals("<red>Ready to prestige!</red>", config.getString("messages.prestige-ready"),
                "a message the server wrote itself must not be overwritten");
    }

    @Test
    void oldOutfitStyleMessagesAreRetiredAndTheStockOutfitMessageIsUpdated()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.outfit-given",
                "<green>You received the <white>Fishing Outfit</white>. Open"
                        + " <white>/openfish outfit</white> to change its color, trim and style.");
        config.set("messages.outfit-style-set", "<green>Outfit style set.");
        config.set("messages.outfit-style-locked", "<red>Buy that style first.");
        config.set("messages.outfit-style-bought", "<green>Bought that style.");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        List<String> notes = ConfigMigrations.apply(config);

        assertEquals(bundledDefaults().getString("messages.outfit-given"),
                config.getString("messages.outfit-given"));
        assertFalse(config.contains("messages.outfit-style-set"));
        assertFalse(config.contains("messages.outfit-style-locked"));
        assertFalse(config.contains("messages.outfit-style-bought"));
        assertTrue(notes.stream().anyMatch(note -> note.contains("outfit")),
                "the outfit message upgrade must be visible in the log: " + notes);
    }

    @Test
    void aCurrentPrestigeReadyMessageIsNotReportedAsMigrated()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        List<String> notes = ConfigMigrations.apply(config);

        assertTrue(notes.stream().noneMatch(note -> note.contains("prestige-ready")),
                "a current config must not log a prestige-ready upgrade: " + notes);
    }

    @Test
    void anEditedLevelUpMessageIsKept() throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.rod-level-up", "<red>Level <level>!");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);

        assertEquals("<red>Level <level>!", config.getString("messages.rod-level-up"),
                "a message the server wrote itself must not be overwritten");
    }

    @Test
    void anEditedCompactLevelUpMessageIsKept() throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.rod-level-up-compact", "<red>Level <level>!");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);

        assertEquals("<red>Level <level>!",
                config.getString("messages.rod-level-up-compact"),
                "a compact message the server wrote itself must not be overwritten");
    }

    @Test
    void theLevelUpUpgradeIsLoggedOnce() throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.rod-level-up",
                "<aqua>Fishing Rod Level <white><level></white> <dark_gray>| <aqua><xp> XP");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        List<String> first = ConfigMigrations.apply(config);
        List<String> second = ConfigMigrations.apply(config);

        assertEquals(1, first.stream().filter(note -> note.contains("level-up message")).count(),
                "the upgrade must be logged once: " + first);
        assertEquals(0, second.stream().filter(note -> note.contains("level-up message")).count(),
                "a repeated run must not log the upgrade again: " + second);
    }

    @Test
    void anExistingCombatSettingIsKept() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("combat.out-of-combat-seconds", 45);

        ConfigMigrations.apply(config);

        assertEquals(45, config.getInt("combat.out-of-combat-seconds"));
    }

    @Test
    void aFreshConfigKeepsTheDefault() throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);

        assertEquals(60, config.getInt("combat.out-of-combat-seconds"));
    }

    @Test
    void theBundledConfigHasNoConfigurableAlert()
            throws IOException, InvalidConfigurationException {
        assertFalse(bundledDefaults().contains("messages.anticheat-alert"),
                "the AutoFish alert is fixed in code, not a message setting");
    }

    @Test
    void untouchedStockPrestigeSettingsGetTheBoost()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("rods.prestige-xp-step", 0.25);
        config.set("rods.prestige-xp-bonus", 0.10);
        config.set("rods.prestige-enchant-points", 3);
        config.set("rods.prestige-enchant-level", 1);
        config.set("rods.prestige-reward-coins", 5000);
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        List<String> notes = ConfigMigrations.apply(config);

        assertEquals(0.10, config.getDouble("rods.prestige-xp-step"), 1e-9);
        assertEquals(0.25, config.getDouble("rods.prestige-xp-bonus"), 1e-9);
        assertEquals(5, config.getInt("rods.prestige-enchant-points"));
        assertEquals(2, config.getInt("rods.prestige-enchant-level"));
        assertEquals(10000L, config.getLong("rods.prestige-reward-coins"));
        assertTrue(notes.stream().anyMatch(note -> note.contains("prestige settings")),
                "the prestige boost must be visible in the log: " + notes);

        List<String> second = ConfigMigrations.apply(config);
        assertTrue(second.stream().noneMatch(note -> note.contains("prestige settings")),
                "a repeated run must not migrate or log again: " + second);
    }

    @Test
    void mixedStockAndTunedPrestigeSettingsOnlyBoostTheStockOnes()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("rods.prestige-xp-step", 0.25);
        config.set("rods.prestige-xp-bonus", 0.10);
        config.set("rods.prestige-enchant-points", 3);
        config.set("rods.prestige-enchant-level", 1);
        config.set("rods.prestige-reward-coins", 7500);
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);

        assertEquals(0.10, config.getDouble("rods.prestige-xp-step"), 1e-9);
        assertEquals(0.25, config.getDouble("rods.prestige-xp-bonus"), 1e-9);
        assertEquals(5, config.getInt("rods.prestige-enchant-points"));
        assertEquals(2, config.getInt("rods.prestige-enchant-level"));
        assertEquals(7500L, config.getLong("rods.prestige-reward-coins"),
                "a tuned coin reward must survive the boost");
    }

    @Test
    void tunedPrestigeSettingsAreKept()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("rods.prestige-xp-step", 0.40);
        config.set("rods.prestige-xp-bonus", 0.30);
        config.set("rods.prestige-enchant-points", 7);
        config.set("rods.prestige-enchant-level", 3);
        config.set("rods.prestige-reward-coins", 7500);
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);

        assertEquals(0.40, config.getDouble("rods.prestige-xp-step"), 1e-9);
        assertEquals(0.30, config.getDouble("rods.prestige-xp-bonus"), 1e-9);
        assertEquals(7, config.getInt("rods.prestige-enchant-points"));
        assertEquals(3, config.getInt("rods.prestige-enchant-level"));
        assertEquals(7500L, config.getLong("rods.prestige-reward-coins"));
    }

    @Test
    void theStockPrestigeDoneMessageGetsTheBoostWording()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.prestige-done",
                "<gradient:#fbbf24:#f97316><bold>PRESTIGE <prestige></bold></gradient>"
                        + " <gold><stars></gold> <gray>Back to level 1 with <gold><coins></gold> coins"
                        + " and <green>+<bonus>% catch XP</green>. You now get <green>+<enchant-points>"
                        + " bonus enchant points</green> and enchants can reach level"
                        + " <green><max-enchant></green>. The next run needs more XP per level.");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        List<String> notes = ConfigMigrations.apply(config);

        assertEquals(bundledDefaults().getString("messages.prestige-done"),
                config.getString("messages.prestige-done"));
        assertTrue(config.getString("messages.prestige-done").contains("<step>% more XP"),
                "the message has to show the longer curve next to the catch bonus");
        assertTrue(notes.stream().anyMatch(note -> note.contains("prestige-done")),
                "the upgrade must be visible in the log: " + notes);
    }

    @Test
    void stockGradientMessagesBecomeTheFlatBundledDefaults()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.prefix",
                "<gradient:#7dd3fc:#38bdf8><bold>OPENFISH</bold></gradient> <dark_gray>»");
        config.set("messages.legendary-catch",
                "<gradient:#fbbf24:#f97316><bold>LEGENDARY FIND!</bold></gradient>"
                        + " <gray>You found <white><fish></white>!");
        config.set("messages.title-rank-up",
                "<gradient:#fbbf24:#f97316><bold>RANK UP</bold></gradient>");
        config.set("messages.prestige-done",
                "<gradient:#fbbf24:#f97316><bold>PRESTIGE <prestige></bold></gradient>"
                        + " <gold><stars></gold> <gray>Back to level 1 with <gold><coins></gold> coins"
                        + " and <green>+<bonus>% catch XP</green>. You now get <green>+<enchant-points>"
                        + " bonus enchant points</green> and enchants can reach level"
                        + " <green><max-enchant></green>. Levels need <step>% more XP,"
                        + " and your catches earn <bonus>% more XP.");
        config.set("messages.title-prestige",
                "<gradient:#fbbf24:#f97316><bold>PRESTIGE!</bold></gradient>");
        config.set("messages.title-quest-complete",
                "<gradient:#fbbf24:#34d399><bold>QUEST COMPLETE</bold></gradient>");
        config.set("messages.boss-bar-rank-up",
                "<gradient:#fbbf24:#f97316><bold><rank></bold></gradient>"
                        + " <dark_gray>|</dark_gray> <white>LEVEL <level>");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        List<String> notes = ConfigMigrations.apply(config);
        YamlConfiguration defaults = bundledDefaults();

        for (String path : List.of("messages.prefix", "messages.legendary-catch",
                "messages.title-rank-up", "messages.prestige-done", "messages.title-prestige",
                "messages.title-quest-complete", "messages.boss-bar-rank-up")) {
            assertEquals(defaults.getString(path), config.getString(path), path);
            assertFalse(config.getString(path).contains("<gradient"), path);
        }
        assertTrue(notes.stream().anyMatch(note -> note.contains("gradients")),
                "the gradient cleanup must be visible in the log: " + notes);
    }

    @Test
    void aCustomMessageWithAStockGradientHeadingKeepsItsWording()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.legendary-catch",
                "<gradient:#fbbf24:#f97316><bold>LEGENDARY FIND!</bold></gradient>"
                        + " <gray>Custom line for <fish>.");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        List<String> notes = ConfigMigrations.apply(config);

        assertEquals("<gold><bold>LEGENDARY FIND!</bold></gold> <gray>Custom line for <fish>.",
                config.getString("messages.legendary-catch"),
                "only the gradient heading may change; the custom body must survive");
        assertTrue(notes.stream().anyMatch(note -> note.contains("gradients")), notes.toString());
    }

    @Test
    void anEditedPrestigeDoneMessageIsKept() throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.prestige-done", "<gold>Prestige <prestige>! Ready for another climb?");
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);

        assertEquals("<gold>Prestige <prestige>! Ready for another climb?",
                config.getString("messages.prestige-done"),
                "a message the server wrote itself must not be overwritten");
    }

    @Test
    void anOldConfigurableAlertIsRemoved()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());
        config.set("messages.anticheat-alert",
                "<gray>OPENFISH >> <white><player> <gray>might be using AutoFish"
                        + " <dark_gray>(<checks>)");

        List<String> notes = ConfigMigrations.apply(config);

        assertFalse(config.contains("messages.anticheat-alert"),
                "an upgraded server must not keep an alert text nothing reads");
        assertTrue(notes.stream().anyMatch(note -> note.contains("messages.anticheat-alert")),
                "the removal must be visible in the log: " + notes);
    }

    @Test
    void anOldDebugMessageWithLiteralPlaceholdersIsRefreshed()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.addDefaults(bundledDefaults());
        config.set("messages.debug-catches",
                "<gray>mean recast <white><recast-mean>ms</white>");

        ConfigMigrations.apply(config);

        String migrated = config.getString("messages.debug-catches");
        assertFalse(migrated.contains("<recast-mean>"), migrated);
        assertTrue(migrated.contains("<cast-mean>"), migrated);
    }

    @Test
    void aReleasedDebugStateMessageGainsTheStrikeCounter()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.addDefaults(bundledDefaults());
        config.set("messages.debug-autofish-state",
                "<gray>AutoFish: alerts <alerts> <dark_gray>| <gray>log <debug>"
                        + " <dark_gray>| <gray>keeps <white><limit></white> cycles over <white><window>s");

        ConfigMigrations.apply(config);

        String migrated = config.getString("messages.debug-autofish-state");
        assertTrue(migrated.contains("<strikes>"), migrated);
        assertTrue(migrated.contains("<alerts>"),
                "the new wording still needs the alerts placeholder: " + migrated);
    }

    @Test
    void theBundledDebugStateMessageIsNotReportedAsMigrated()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        List<String> notes = ConfigMigrations.apply(config);

        assertTrue(notes.stream().noneMatch(note -> note.contains("anticheat messages")),
                "a current config must not log an upgrade note: " + notes);
    }

    @Test
    void unusedAnticheatMessagesAreRemoved() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("messages.debug-intervals", "<gray>intervals");
        config.set("messages.alerts-global-disabled", "<gray>off");

        ConfigMigrations.apply(config);

        assertFalse(config.contains("messages.debug-intervals"));
        assertFalse(config.contains("messages.alerts-global-disabled"));
    }

    @Test
    void runningTheMigrationTwiceIsHarmless()
            throws IOException, InvalidConfigurationException {
        YamlConfiguration config = oldServerConfig();
        config.options().copyDefaults(true);
        config.addDefaults(bundledDefaults());

        ConfigMigrations.apply(config);
        ConfigMigrations.apply(config);

        assertEquals(90, config.getInt("combat.out-of-combat-seconds"));
    }
}
