package dev.openfish.config;

import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Settings that moved between OpenFish releases.
 *
 * <p>Kept apart from the plugin so an upgrade can be tested without booting a
 * server. The order matters: this runs before {@code copyDefaults}, because a
 * config that already has its defaults applied reports every new key as
 * present, and a migration that only fills in a missing key would then keep the
 * default and drop the value the server was really using.</p>
 */
public final class ConfigMigrations {
    /**
     * Message defaults whose placeholders changed with the two-check window.
     * A server keeps its own wording unless it still contains the old marker,
     * which would leave literal placeholders such as {@code <recast-mean>} on
     * screen. The alert is not in this list: it is fixed in code, and the
     * migration deletes any leftover copy instead.
     */
    private static final Map<String, String> OLD_ANTICHEAT_MESSAGES = Map.of(
            "messages.debug-settings-autofish", "<alerts>",
            "messages.debug-settings-timing", "<min-interval>",
            "messages.debug-entry", "<recast>",
            "messages.debug-autofish-state", "<alerts>",
            "messages.debug-catches", "<recast-mean>",
            "messages.debug-window", "<look>",
            "messages.debug-last-alert-stats", "<recast-mean>"
    );

    /**
     * Distinctive parts of the level-up wording earlier releases shipped. A
     * legacy ampersand copy is matched after its colour codes are stripped, so
     * it is upgraded in any colour. copyDefaults leaves an existing value
     * alone, so an upgraded server would keep the old wording.
     */
    private static final String ROD_LEVEL_UP_WORDING = "You are now Fishing Level";
    /** Both level-up keys share the list so a swapped old wording is replaced too. */
    private static final List<String> OLD_ROD_LEVEL_UP_MARKERS = List.of(
            "Fishing Rod Level",
            "You are now fishing level",
            ROD_LEVEL_UP_WORDING
    );

    /** Distinctive part of the stock prestige-ready text before the reset warning. */
    private static final String OLD_PRESTIGE_READY_MARKER =
            "climb again with stars and a permanent XP bonus";
    /** New warning that tells an already-current prestige-ready message apart. */
    private static final String PRESTIGE_READY_WARNING = "Resets XP, enchants and coins";
    /** Distinctive part of the stock outfit message before materials replaced styles. */
    private static final String OLD_OUTFIT_GIVEN_MARKER = "to change its color, trim and style";
    /** Distinctive closing line of the stock prestige-done text before the boost. */
    private static final String OLD_PRESTIGE_DONE_MARKER =
            "The next run needs more XP per level.";

    private ConfigMigrations() {
    }

    /**
     * Rewrites obsolete keys in place and returns one human-readable note per
     * change, for the plugin to log.
     */
    public static List<String> apply(FileConfiguration config) {
        List<String> notes = new ArrayList<>();
        // rods.require-permission switched the removed openfish.rod.use node on
        // and off. Custom rods now follow openfish.nofish.
        if (config.contains("rods.require-permission")) {
            config.set("rods.require-permission", null);
            notes.add("Removed obsolete rods.require-permission; custom rods now follow openfish.nofish.");
        }
        if (config.contains("rods.enchant-levels")) {
            config.set("rods.enchant-levels", null);
            notes.add("Removed obsolete rods.enchant-levels; enchant points now unlock with rods.enchant-point-every.");
        }
        // The old AutoFish heuristic (reel/recast interval filters plus a
        // standard deviation and a still view) was replaced by two tick
        // consistency checks over a fixed rolling window.
        boolean removedAutoFishKeys = false;
        for (String obsolete : List.of("anticheat.auto-fish-alerts",
                "anticheat.min-interval-ms", "anticheat.max-interval-ms",
                "anticheat.max-deviation-ms", "anticheat.max-look-change")) {
            if (config.contains(obsolete)) {
                config.set(obsolete, null);
                removedAutoFishKeys = true;
            }
        }
        if (removedAutoFishKeys) {
            notes.add("Replaced the old AutoFish thresholds with AutoFish/Cast and AutoFish/Reel "
                    + "tick checks (anticheat.tolerance-ticks); alerts now follow /openfish alerts.");
        }
        // Port untouched sample settings to the new 8-of-15 window; a server
        // that tuned these values keeps them.
        if (!config.contains("anticheat.tolerance-ticks")
                && config.getInt("anticheat.min-catches", 8) == 6
                && config.getInt("anticheat.sample-size", 15) == 8) {
            config.set("anticheat.min-catches", 8);
            config.set("anticheat.sample-size", 15);
            notes.add("Raised the AutoFish window to 8 samples over 15 cycles.");
        }
        // The old key only counted damage taken and included drowning, cactus
        // and fall damage. Carry its value over to the new out-of-combat window.
        // The legacy key is deleted by this migration, so a config that still has
        // it has never been migrated and its value is authoritative.
        if (config.contains("autorod.damage-cooldown-seconds")) {
            int legacy = config.getInt("autorod.damage-cooldown-seconds", 60);
            config.set("combat.out-of-combat-seconds", legacy);
            config.set("autorod.damage-cooldown-seconds", null);
            notes.add("Moved autorod.damage-cooldown-seconds to combat.out-of-combat-seconds (" + legacy + "s).");
        }
        migratePrestigeBoosts(config, notes);
        migrateAnticheatMessages(config, notes);
        migrateLevelUpMessages(config, notes);
        migratePrestigeReadyMessage(config, notes);
        migratePrestigeDoneMessage(config, notes);
        migrateGradientMessages(config, notes);
        migrateOutfitMessages(config, notes);
        return notes;
    }

    /**
     * Moves untouched stock prestige settings to the stronger defaults. A
     * server that tuned a value to anything else keeps it, and a key that is
     * absent is left for copyDefaults to fill with the new bundled default.
     */
    /** Stock value -> boosted value for each prestige setting. */
    private static final List<StockChange> PRESTIGE_BOOSTS = List.of(
            new StockChange("rods.prestige-xp-step", 0.25, 0.10),
            new StockChange("rods.prestige-xp-bonus", 0.10, 0.25),
            new StockChange("rods.prestige-enchant-points", 3, 5),
            new StockChange("rods.prestige-enchant-level", 1, 2),
            new StockChange("rods.prestige-reward-coins", 5000, 10000)
    );

    private record StockChange(String path, Number oldDefault, Number newDefault) {
    }

    private static void migratePrestigeBoosts(FileConfiguration config, List<String> notes) {
        List<String> changed = new ArrayList<>();
        for (StockChange change : PRESTIGE_BOOSTS) {
            if (setIfStockNumber(config, change.path(), change.oldDefault(), change.newDefault())) {
                changed.add(change.path().substring("rods.".length()) + " "
                        + change.oldDefault() + " -> " + change.newDefault());
            }
        }
        if (!changed.isEmpty()) {
            notes.add("Boosted untouched stock prestige settings (" + String.join(", ", changed) + ").");
        }
    }

    private static boolean setIfStockNumber(FileConfiguration config, String path,
                                            Number oldDefault, Number newDefault) {
        if (!config.contains(path)) {
            return false;
        }
        Object value = config.get(path);
        if (!(value instanceof Number number)
                || Double.compare(number.doubleValue(), oldDefault.doubleValue()) != 0) {
            return false;
        }
        config.set(path, newDefault);
        return true;
    }

    private static void migrateAnticheatMessages(FileConfiguration config, List<String> notes) {
        Configuration defaults = config.getDefaults();
        boolean changed = false;
        for (Map.Entry<String, String> entry : OLD_ANTICHEAT_MESSAGES.entrySet()) {
            if (replaceOldMessage(config, defaults, entry.getKey(), List.of(entry.getValue()))) {
                changed = true;
            }
        }
        for (String obsolete : List.of("messages.debug-intervals", "messages.alerts-global-disabled")) {
            if (config.contains(obsolete)) {
                config.set(obsolete, null);
                changed = true;
            }
        }
        // The alert body is fixed in code so its wording, check names, hover
        // and strike bar cannot be edited away. Drop any configured copy so an
        // upgraded server does not keep a message nothing reads.
        if (config.contains("messages.anticheat-alert")) {
            config.set("messages.anticheat-alert", null);
            notes.add("Removed messages.anticheat-alert; the AutoFish alert is fixed in code.");
        }
        if (changed) {
            notes.add("Updated the anticheat debug messages to the current placeholders.");
        }
    }

    /**
     * Replaces the stock level-up text with the wording the bundled config
     * ships now. A message that does not still contain the old text is kept, so
     * a server's own wording survives the upgrade.
     */
    private static void migrateLevelUpMessages(FileConfiguration config, List<String> notes) {
        Configuration defaults = config.getDefaults();
        boolean changed = replaceOldMessage(config, defaults,
                "messages.rod-level-up", OLD_ROD_LEVEL_UP_MARKERS);
        changed |= replaceOldMessage(config, defaults,
                "messages.rod-level-up-compact", OLD_ROD_LEVEL_UP_MARKERS);
        if (changed) {
            notes.add("Updated the level-up message to the Fishing Level wording.");
        }
    }

    /**
     * Adds the coin-reset warning to a stock prestige-ready message. A server
     * message that already has the warning, or that was written by the server,
     * is kept as is.
     */
    private static void migratePrestigeReadyMessage(FileConfiguration config, List<String> notes) {
        Configuration defaults = config.getDefaults();
        String current = config.getString("messages.prestige-ready");
        if (current == null || current.contains(PRESTIGE_READY_WARNING)) {
            return;
        }
        if (replaceOldMessage(config, defaults, "messages.prestige-ready",
                List.of(OLD_PRESTIGE_READY_MARKER))) {
            notes.add("Updated messages.prestige-ready with the prestige reset warning.");
        }
    }

    /**
     * Replaces the stock prestige-done wording that only warned about the
     * longer curve with the bundled text that shows both sides of the boost.
     * A message the server wrote itself is kept.
     */
    private static void migratePrestigeDoneMessage(FileConfiguration config, List<String> notes) {
        if (replaceOldMessage(config, config.getDefaults(), "messages.prestige-done",
                List.of(OLD_PRESTIGE_DONE_MARKER))) {
            notes.add("Updated messages.prestige-done with the boosted prestige wording.");
        }
    }

    /**
     * Flattens stock gradient headings to the bundled Hypixel-style colours.
     * Only the exact old heading is replaced, so a server's own wording in the
     * rest of the message survives. A stock message becomes the bundled text.
     */
    private static void migrateGradientMessages(FileConfiguration config, List<String> notes) {
        boolean changed = false;
        changed |= replaceGradientHeading(config, "messages.prefix",
                "<gradient:#7dd3fc:#38bdf8><bold>OPENFISH</bold></gradient>",
                "<aqua><bold>OPENFISH</bold></aqua>");
        changed |= replaceGradientHeading(config, "messages.legendary-catch",
                "<gradient:#fbbf24:#f97316><bold>LEGENDARY FIND!</bold></gradient>",
                "<gold><bold>LEGENDARY FIND!</bold></gold>");
        changed |= replaceGradientHeading(config, "messages.title-rank-up",
                "<gradient:#fbbf24:#f97316><bold>RANK UP</bold></gradient>",
                "<gold><bold>RANK UP</bold></gold>");
        changed |= replaceGradientHeading(config, "messages.prestige-done",
                "<gradient:#fbbf24:#f97316><bold>PRESTIGE <prestige></bold></gradient>",
                "<gold><bold>PRESTIGE <prestige></bold></gold>");
        changed |= replaceGradientHeading(config, "messages.title-prestige",
                "<gradient:#fbbf24:#f97316><bold>PRESTIGE!</bold></gradient>",
                "<gold><bold>PRESTIGE!</bold></gold>");
        changed |= replaceGradientHeading(config, "messages.title-quest-complete",
                "<gradient:#fbbf24:#34d399><bold>QUEST COMPLETE</bold></gradient>",
                "<gold><bold>QUEST COMPLETE</bold></gold>");
        changed |= replaceGradientHeading(config, "messages.boss-bar-rank-up",
                "<gradient:#fbbf24:#f97316><bold><rank></bold></gradient>",
                "<gold><bold><rank></bold></gold>");
        if (changed) {
            notes.add("Removed gradients from the stock OpenFish messages.");
        }
    }

    private static boolean replaceGradientHeading(FileConfiguration config, String path,
                                                  String oldHeading, String newHeading) {
        String current = config.getString(path);
        if (current == null || !current.contains(oldHeading)) {
            return false;
        }
        config.set(path, current.replace(oldHeading, newHeading));
        return true;
    }

    /**
     * Updates the stock outfit message for the material rename and removes the
     * retired style messages. Messages edited by the server are kept.
     */
    private static void migrateOutfitMessages(FileConfiguration config, List<String> notes) {
        Configuration defaults = config.getDefaults();
        if (replaceOldMessage(config, defaults, "messages.outfit-given",
                List.of(OLD_OUTFIT_GIVEN_MARKER))) {
            notes.add("Updated messages.outfit-given for outfit materials.");
        }
        boolean removed = false;
        for (String obsolete : List.of("messages.outfit-style-set",
                "messages.outfit-style-locked", "messages.outfit-style-bought")) {
            if (config.contains(obsolete)) {
                config.set(obsolete, null);
                removed = true;
            }
        }
        if (removed) {
            notes.add("Removed the old outfit style messages; trim materials replace outfit styles.");
        }
    }

    /**
     * Replaces a message that still has one of the old wordings with the
     * bundled text. Legacy colour codes are stripped before matching, so an old
     * {@code &}-coded copy is upgraded in any colour. A message the server
     * wrote itself is kept, so the upgrade cannot reset an admin's own text on
     * every restart.
     */
    private static boolean replaceOldMessage(FileConfiguration config, Configuration defaults,
                                             String path, List<String> oldMarkers) {
        if (defaults == null || !defaults.isString(path)) {
            return false;
        }
        String bundled = defaults.getString(path);
        String current = config.getString(path);
        if (current == null || current.equals(bundled)) {
            return false;
        }
        String plain = current.replaceAll("[&\u00a7].", "");
        for (String marker : oldMarkers) {
            if (current.contains(marker) || plain.contains(marker)) {
                config.set(path, bundled);
                return true;
            }
        }
        return false;
    }
}
