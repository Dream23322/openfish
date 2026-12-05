package dev.openfish.config;

import dev.openfish.OpenFishPlugin;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Typed view over config.yml plus the registry that powers /openfish config.
 */
public final class OpenFishConfig {
    private final OpenFishPlugin plugin;
    private final Map<String, Setting> settings = new LinkedHashMap<>();

    public OpenFishConfig(OpenFishPlugin plugin) {
        this.plugin = plugin;
        register();
    }

    public FileConfiguration raw() {
        return plugin.getConfig();
    }

    private void register() {
        integer("combat.out-of-combat-seconds", 60, 0, 600, "Seconds a player must be out of combat (no damage dealt or taken) before the autorod area hands out a rod.");

        bool("fishing.require-spot", false, "Only allow fishing inside a registered spot.");
        integer("fishing.nofish-cooldown", 3, 0, 60, "Seconds between blocked-fishing action bar notices.");
        decimal("fishing.exp-multiplier", 1.5, 0, 10, "Multiplier applied to experience dropped by a catch.");
        bool("fishing.compact-catches", true, "Show one compact catch action bar instead of catch and record chat; a level-up action bar follows the catch.");
        integer("fishing.catch-pickup-seconds", 3, 1, 60, "Seconds before an uncollected custom catch is moved into the catcher's inventory.");
        integer("fishing.fish-lifetime-seconds", 180, 10, 3600, "Seconds a caught fish or piece of junk stays in a player's inventory before OpenFish clears it.");
        decimal("fishing.junk-chance", 0.15, 0, 1, "Chance that a catch is a piece of junk worth coins instead of a fish.");
        integer("fishing.afk-minutes", 5, 1, 60, "Minutes without moving while fishing in a spot before the AFK warning.");
        integer("fishing.afk-grace-seconds", 15, 1, 120, "Seconds a warned AFK fisher has to move before being kicked.");
        list("fishing.disabled-worlds", "Worlds where OpenFish does nothing at all.");

        decimal("sizes.luck-bonus", 0.04, 0, 1, "Extra size multiplier per Luck of the Sea level.");
        decimal("sizes.rain-bonus", 0.06, 0, 1, "Extra size while the bobber is exposed to rain.");
        decimal("sizes.quality-min", 0.85, 0.1, 3, "Size multiplier for a quality 0 spot.");
        decimal("sizes.quality-max", 1.45, 0.1, 3, "Size multiplier for a quality 100 spot.");

        integer("spots.max-spots", 100, 1, 1000, "Maximum number of fishing spots.");
        integer("spots.max-volume", 4096, 8, 100000, "Maximum water blocks in one spot.");
        integer("spots.min-volume", 8, 1, 10000, "Minimum water blocks in one spot.");
        bool("spots.prevent-overlap", true, "Reject spots that overlap an existing spot.");
        bool("spots.allow-bubble-columns", true, "Treat bubble columns as fishable water.");
        integer("spots.max-radius", 24, 1, 64, "Maximum radius for circle and square spots.");
        bool("spots.toxic-water", false, "Deal one heart per second to players standing in spot water; armor, Protection and Resistance do not reduce it.");

        integer("gui.click-cooldown", 200, 0, 2000, "Click cooldown inside OpenFish menus.");
        integer("stats.leaderboard-size", 10, 1, 45, "Entries shown in leaderboards.");
        integer("stats.history-size", 30, 1, 100, "Catches kept per player for the catch-history menu.");

        integer("leaderboards.refresh-seconds", 10, 1, 300, "Seconds between automatic refreshes of the placeable leaderboards.");
        bool("sounds.enabled", true, "Play OpenFish sounds.");
        decimal("sounds.volume", 0.7, 0, 1, "Sound volume.");

        bool("anticheat.auto-fish-alerts", false, "Send an opt-in AutoFish/Subcheck chat alert for suspiciously regular recasts.");
        bool("anticheat.debug", false, "Log AutoFish timing measurements while tuning thresholds.");
        integer("anticheat.min-catches", 6, 3, 20, "Completed cast/reel cycles needed before the AutoFish heuristic can alert.");
        integer("anticheat.sample-size", 8, 3, 30, "Recent cast/reel cycles kept for the consistency check.");
        integer("anticheat.min-interval-ms", 750, 500, 20000, "Shortest cast-to-reel time counted as a real bite; faster reels are ignored.");
        integer("anticheat.max-interval-ms", 12000, 1000, 60000, "Longest recast delay (reel to next cast) the heuristic will sample.");
        integer("anticheat.max-deviation-ms", 250, 10, 3000, "Maximum standard deviation of recast times for a suspicious alert.");
        decimal("anticheat.max-look-change", 15.0, 0, 180, "Maximum total view movement across a suspicious sample.");
        integer("anticheat.alert-cooldown-seconds", 300, 10, 3600, "Minimum seconds between AutoFish alerts for one player.");

        bool("autorod.prevent-damage", false, "Cancel damage for players inside the autorod area.");
        integer("autorod.check-interval-ticks", 40, 10, 200, "How often the autorod area checks for players without a rod.");
        integer("autorod.max-volume", 100000, 1, 1000000, "Maximum blocks in the autorod cuboid.");

        bool("rods.auto-upgrade", true, "Refresh a custom rod automatically when the player levels up.");
        bool("rods.internal-xp", true, "Award fishing XP from catches. Disable when another plugin controls XP through the API.");
        integer("rods.max-level", 30, 1, 100, "Maximum custom fishing rod level.");
        integer("rods.xp-per-level", 250, 1, 100000, "XP needed for each custom rod level.");
        decimal("rods.xp-per-kg", 4, 0, 100, "Bonus fishing XP per kilogram.");
        decimal("rods.quality-bonus", 0.5, 0, 2, "Extra XP fraction at a quality 100 spot.");
        integer("rods.lore-level", 5, 1, 100, "Level required to edit the custom rod lore.");
        integer("rods.name-level", 10, 1, 100, "Level required to edit the custom rod name.");
        integer("rods.enchant-point-every", 2, 1, 100, "Every N rod levels grants one fishing-enchant point (up to 6 points).");
        integer("rods.level-cost-base", 100, 0, 100000, "Coins needed to buy the first rod level with junk money.");
        integer("rods.level-cost-per-level", 50, 0, 100000, "Extra coins added to the price of each rod level above the first.");
    }

    private void bool(String path, boolean def, String description) {
        settings.put(path, new Setting(path, "boolean", description, Boolean.toString(def),
                value -> {
                    String normalized = value.trim().toLowerCase(Locale.ROOT);
                    if (!normalized.equals("true") && !normalized.equals("false")) {
                        throw new IllegalArgumentException("expected true or false");
                    }
                    return normalized;
                },
                (config, value) -> config.set(path, Boolean.parseBoolean(value)),
                config -> Boolean.toString(config.getBoolean(path, def))));
    }

    private void integer(String path, int def, int min, int max, String description) {
        settings.put(path, new Setting(path, "integer", description, Integer.toString(def),
                value -> {
                    int parsed;
                    try {
                        parsed = Integer.parseInt(value.trim());
                    } catch (NumberFormatException exception) {
                        throw new IllegalArgumentException("expected a whole number");
                    }
                    if (parsed < min || parsed > max) {
                        throw new IllegalArgumentException("expected " + min + ".." + max);
                    }
                    return Integer.toString(parsed);
                },
                (config, value) -> config.set(path, Integer.parseInt(value)),
                config -> Integer.toString(config.getInt(path, def))));
    }

    private void decimal(String path, double def, double min, double max, String description) {
        settings.put(path, new Setting(path, "decimal", description, trimDouble(def),
                value -> {
                    double parsed;
                    try {
                        parsed = Double.parseDouble(value.trim());
                    } catch (NumberFormatException exception) {
                        throw new IllegalArgumentException("expected a number");
                    }
                    if (Double.isNaN(parsed) || Double.isInfinite(parsed) || parsed < min || parsed > max) {
                        throw new IllegalArgumentException("expected " + min + ".." + max);
                    }
                    return trimDouble(parsed);
                },
                (config, value) -> config.set(path, Double.parseDouble(value)),
                config -> trimDouble(config.getDouble(path, def))));
    }

    private void list(String path, String description) {
        list(path, "", description);
    }

    private void list(String path, String defaultValue, String description) {
        settings.put(path, new Setting(path, "list", description, defaultValue,
                value -> {
                    List<String> parsed = new ArrayList<>();
                    for (String part : value.split(",")) {
                        String trimmed = part.trim().toLowerCase(Locale.ROOT);
                        if (!trimmed.isEmpty()) {
                            parsed.add(trimmed);
                        }
                    }
                    return String.join(",", parsed);
                },
                (config, value) -> config.set(path, value.isEmpty() ? List.of() : Arrays.asList(value.split(","))),
                config -> String.join(", ", config.getStringList(path))));
    }

    private static String trimDouble(double value) {
        if (value == Math.rint(value)) {
            return Integer.toString((int) value);
        }
        return Double.toString(value);
    }

    public List<Setting> settings() {
        return List.copyOf(settings.values());
    }

    public Set<String> messageKeys() {
        Set<String> keys = new TreeSet<>();
        FileConfiguration config = raw();
        if (config.getDefaults() != null) {
            for (String key : config.getDefaults().getKeys(true)) {
                if (key.startsWith("messages.") && config.getDefaults().isString(key)) {
                    keys.add(key);
                }
            }
        }
        for (String key : config.getKeys(true)) {
            if (key.startsWith("messages.") && config.isString(key)) {
                keys.add(key);
            }
        }
        return keys;
    }

    public Set<String> allKeys() {
        Set<String> keys = new TreeSet<>(settings.keySet());
        keys.addAll(messageKeys());
        return keys;
    }

    public Setting setting(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        Setting registered = settings.get(path);
        if (registered != null) {
            return registered;
        }
        if (path.startsWith("messages.") && raw().isString(path)) {
            String defaultValue = "";
            if (raw().getDefaults() != null) {
                defaultValue = Objects.requireNonNullElse(raw().getDefaults().getString(path), "");
            }
            String fallback = defaultValue;
            return new Setting(path, "message", "MiniMessage text", fallback,
                    OpenFishConfig::validateMessage,
                    (config, value) -> config.set(path, value),
                    config -> Objects.requireNonNullElse(config.getString(path), ""));
        }
        return null;
    }

    private static String validateMessage(String value) {
        try {
            MiniMessage.miniMessage().deserialize(value);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("invalid MiniMessage: " + exception.getMessage());
        }
        return value;
    }

    public String set(String path, String value) {
        Setting setting = setting(path);
        if (setting == null) {
            throw new IllegalArgumentException("Unknown configuration key");
        }
        String normalized = setting.validator().apply(value);
        crossValidate(path, normalized);
        setting.writer().accept(raw(), normalized);
        plugin.saveConfig();
        return normalized;
    }

    private void crossValidate(String path, String normalized) {
        if (path.equals("sizes.quality-min")) {
            double candidate = Double.parseDouble(normalized);
            if (candidate > qualityMax()) {
                throw new IllegalArgumentException("quality-min cannot exceed quality-max (" + trimDouble(qualityMax()) + ")");
            }
        } else if (path.equals("sizes.quality-max")) {
            double candidate = Double.parseDouble(normalized);
            if (candidate < qualityMin()) {
                throw new IllegalArgumentException("quality-max cannot be below quality-min (" + trimDouble(qualityMin()) + ")");
            }
        } else if (path.equals("spots.max-volume")) {
            int candidate = Integer.parseInt(normalized);
            if (candidate < minVolume()) {
                throw new IllegalArgumentException("max-volume cannot be below min-volume (" + minVolume() + ")");
            }
        } else if (path.equals("spots.min-volume")) {
            int candidate = Integer.parseInt(normalized);
            if (candidate > maxVolume()) {
                throw new IllegalArgumentException("min-volume cannot exceed max-volume (" + maxVolume() + ")");
            }
        }
    }

    /** Seconds a player must be out of combat before an autorod is handed out. */
    public int combatSeconds() {
        return clamp(raw().getInt("combat.out-of-combat-seconds", 60), 0, 600);
    }

    public boolean requireSpot() {
        return raw().getBoolean("fishing.require-spot", false);
    }

    public int nofishCooldown() {
        return clamp(raw().getInt("fishing.nofish-cooldown", 3), 0, 60);
    }

    public double expMultiplier() {
        return clamp(raw().getDouble("fishing.exp-multiplier", 1.5), 0, 10);
    }

    public boolean compactCatches() {
        return raw().getBoolean("fishing.compact-catches", true);
    }

    public int catchPickupSeconds() {
        return clamp(raw().getInt("fishing.catch-pickup-seconds", 3), 1, 60);
    }

    public int fishLifetimeSeconds() {
        return clamp(raw().getInt("fishing.fish-lifetime-seconds", 180), 10, 3600);
    }

    public double junkChance() {
        return clamp(raw().getDouble("fishing.junk-chance", 0.15), 0, 1);
    }

    public int afkMinutes() {
        return clamp(raw().getInt("fishing.afk-minutes", 5), 1, 60);
    }

    public int afkGraceSeconds() {
        return clamp(raw().getInt("fishing.afk-grace-seconds", 15), 1, 120);
    }

    public boolean isWorldDisabled(String worldName) {
        for (String disabled : raw().getStringList("fishing.disabled-worlds")) {
            if (disabled.equalsIgnoreCase(worldName)) {
                return true;
            }
        }
        return false;
    }

    public double luckBonus() {
        return clamp(raw().getDouble("sizes.luck-bonus", 0.04), 0, 1);
    }

    public double rainBonus() {
        return clamp(raw().getDouble("sizes.rain-bonus", 0.06), 0, 1);
    }

    public double qualityMin() {
        return clamp(raw().getDouble("sizes.quality-min", 0.85), 0.1, 3);
    }

    public double qualityMax() {
        return clamp(raw().getDouble("sizes.quality-max", 1.45), 0.1, 3);
    }

    public int maxSpots() {
        return clamp(raw().getInt("spots.max-spots", 100), 1, 1000);
    }

    public int maxVolume() {
        return clamp(raw().getInt("spots.max-volume", 4096), 8, 100000);
    }

    public int minVolume() {
        return clamp(raw().getInt("spots.min-volume", 8), 1, 10000);
    }

    public boolean preventOverlap() {
        return raw().getBoolean("spots.prevent-overlap", true);
    }

    public boolean allowBubbleColumns() {
        return raw().getBoolean("spots.allow-bubble-columns", true);
    }

    public int maxRadius() {
        return clamp(raw().getInt("spots.max-radius", 24), 1, 64);
    }

    public boolean toxicWater() {
        return raw().getBoolean("spots.toxic-water", false);
    }

    public int clickCooldownMs() {
        int legacy = raw().getInt("gui.click-cooldown-ms", 200);
        return clamp(raw().getInt("gui.click-cooldown", legacy), 0, 2000);
    }

    public int leaderboardSize() {
        return clamp(raw().getInt("stats.leaderboard-size", 10), 1, 45);
    }

    public int historySize() {
        return clamp(raw().getInt("stats.history-size", 30), 1, 100);
    }

    public int leaderboardRefreshSeconds() {
        return clamp(raw().getInt("leaderboards.refresh-seconds", 10), 1, 300);
    }

    public boolean soundsEnabled() {
        return raw().getBoolean("sounds.enabled", true);
    }

    public double soundVolume() {
        return clamp(raw().getDouble("sounds.volume", 0.7), 0, 1);
    }

    public boolean autoFishAlerts() {
        return raw().getBoolean("anticheat.auto-fish-alerts", false);
    }

    public int autoFishMinCatches() {
        return clamp(raw().getInt("anticheat.min-catches", 6), 3, 20);
    }

    public int autoFishSampleSize() {
        return clamp(raw().getInt("anticheat.sample-size", 8), 3, 30);
    }

    public boolean autoFishDebug() {
        return raw().getBoolean("anticheat.debug", false);
    }

    public long autoFishMinIntervalMs() {
        return clamp(raw().getLong("anticheat.min-interval-ms", 750L), 500L, 20000L);
    }

    public long autoFishMaxIntervalMs() {
        return clamp(raw().getLong("anticheat.max-interval-ms", 12000L), 1000L, 60000L);
    }

    public long autoFishMaxDeviationMs() {
        return clamp(raw().getLong("anticheat.max-deviation-ms", 250L), 10L, 3000L);
    }

    public double autoFishMaxLookChange() {
        return clamp(raw().getDouble("anticheat.max-look-change", 15.0), 0, 180);
    }

    public int autoFishAlertCooldownSeconds() {
        return clamp(raw().getInt("anticheat.alert-cooldown-seconds", 300), 10, 3600);
    }

    public boolean autorodPreventDamage() {
        return raw().getBoolean("autorod.prevent-damage", false);
    }

    public int autorodCheckIntervalTicks() {
        return clamp(raw().getInt("autorod.check-interval-ticks", 40), 10, 200);
    }

    public long autorodMaxVolume() {
        return clamp(raw().getLong("autorod.max-volume", 100000L), 1L, 1000000L);
    }

    public boolean rodsAutoUpgrade() {
        return raw().getBoolean("rods.auto-upgrade", true);
    }

    public boolean rodsInternalXp() {
        return raw().getBoolean("rods.internal-xp", true);
    }

    public int rodMaxLevel() {
        return clamp(raw().getInt("rods.max-level", 30), 1, 100);
    }

    public int rodXpPerLevel() {
        return clamp(raw().getInt("rods.xp-per-level", 250), 1, 100000);
    }

    public double rodXpPerKg() {
        return clamp(raw().getDouble("rods.xp-per-kg", 4), 0, 100);
    }

    public double rodXpQualityBonus() {
        return clamp(raw().getDouble("rods.quality-bonus", 0.5), 0, 2);
    }

    public int rodLoreLevel() {
        return clamp(raw().getInt("rods.lore-level", 5), 1, 100);
    }

    public int rodNameLevel() {
        return clamp(raw().getInt("rods.name-level", 10), 1, 100);
    }

    public int rodEnchantPointEvery() {
        return clamp(raw().getInt("rods.enchant-point-every", 2), 1, 100);
    }

    public long rodLevelCostBase() {
        return clamp(raw().getLong("rods.level-cost-base", 100L), 0L, 100000L);
    }

    public long rodLevelCostPerLevel() {
        return clamp(raw().getLong("rods.level-cost-per-level", 50L), 0L, 100000L);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        if (Double.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    public record Setting(
            String path,
            String type,
            String description,
            String defaultValue,
            Function<String, String> validator,
            BiConsumer<FileConfiguration, String> writer,
            Function<FileConfiguration, String> reader
    ) {
        public String current(FileConfiguration config) {
            return reader.apply(config);
        }
    }
}
