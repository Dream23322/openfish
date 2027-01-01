package dev.openfish.config;

import dev.openfish.OpenFishPlugin;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.FileConfiguration;

import java.math.BigDecimal;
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
        bool("fishing.regen-only-in-autorod", true, "Only grant a fish's Regeneration burst inside the saved autorod area. Outside the area the fish still restores hunger; with no area saved, every fish still grants it.");
        bool("fishing.keep-trophy-catches", false, "Keep Trophy-sized and legendary fish in inventories instead of letting them expire.");
        decimal("fishing.junk-chance", 0.15, 0, 1, "Chance that a catch is a piece of junk worth coins instead of a fish.");
        decimal("fishing.streak-xp-bonus", 0.05, 0, 1, "Extra XP fraction per catch streak step; any fish keeps the streak and junk breaks it.");
        decimal("fishing.streak-coin-bonus", 0.05, 0, 1, "Extra junk-coin fraction per catch streak step.");
        integer("fishing.streak-max-steps", 10, 0, 100, "Streak steps that still add a bonus; the multiplier caps here.");
        integer("fishing.streak-milestone-coins", 100, 0, 100000, "Coins awarded at a 10, 25 and 50 catch streak.");
        decimal("fishing.legendary-chance", 0.00001, 0, 1, "Chance a fish catch is the legendary Nemo or Dory (0.00001 = 0.001%).");
        decimal("fishing.night-rare-bonus", 0.05, 0, 1, "Extra species-weight factor per tier above 1 while fishing at night.");
        decimal("fishing.depth-rare-bonus", 0.005, 0, 0.1, "Extra species-weight factor per tier above 1 for each water block below the bobber, up to 20 blocks.");
        decimal("fishing.warm-rare-bonus", 0.05, 0, 1, "Extra species-weight factor per tier above 1 in warm biomes.");
        decimal("fishing.cold-size-bonus", 0.05, 0, 1, "Extra size-roll multiplier in cold biomes.");
        integer("fishing.afk-minutes", 5, 1, 60, "Minutes without moving while fishing in a spot before the AFK warning.");
        integer("fishing.afk-grace-seconds", 15, 1, 120, "Seconds a warned AFK fisher has to move before being kicked.");
        list("fishing.disabled-worlds", "Worlds where OpenFish does nothing at all.");

        decimal("sizes.luck-bonus", 0.04, 0, 1, "Extra size multiplier per Luck of the Sea level.");
        decimal("sizes.rain-bonus", 0.06, 0, 1, "Extra size while the bobber is exposed to rain.");
        decimal("sizes.kelp-bonus", 0.20, 0, 1, "Extra size when kelp or seagrass is in the column at or below the bobber.");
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
        bool("gui.beta-ui.enabled", false, "Open the beta in-world panel UI instead of chest menus.");
        choice("gui.beta-ui.resource-pack", "auto", List.of("auto", "url", "off"),
                "How the beta UI gets its resource pack: auto serves the bundled pack, url uses resource-pack-url, off renders vanilla-only.");
        optionalText("gui.beta-ui.resource-pack-url", "",
                "URL of the beta UI resource pack when resource-pack is url.");
        integer("gui.beta-ui.pack-port", 8123, 1024, 65535,
                "Port the built-in resource-pack server uses in auto mode.");
        decimal("gui.beta-ui.distance", 3.0, 2.0, 6.0,
                "Blocks in front of the player where the beta panel opens.");
        decimal("gui.beta-ui.max-distance", 8.0, 3.0, 16.0,
                "Blocks the player may move from the panel before it closes.");
        bool("gui.beta-ui.player-model", true,
                "Show the player's 3D mannequin on the pedestal in the beta UI.");
        integer("stats.leaderboard-size", 10, 1, 45, "Entries shown in leaderboards.");
        integer("stats.history-size", 30, 1, 100, "Catches kept per player for the catch-history menu.");

        integer("leaderboards.refresh-seconds", 10, 1, 300, "Seconds between automatic refreshes of the placeable leaderboards.");
        bool("sounds.enabled", true, "Play OpenFish sounds.");
        decimal("sounds.volume", 0.7, 0, 1, "Sound volume.");

        bool("contest.enabled", true, "Allow admins to run a timed /openfish contest.");
        integer("contest.default-seconds", 300, 10, 3600, "Contest length when /openfish contest start has no seconds argument.");
        integer("contest.reward-coins", 1000, 0, 10000000, "Coins paid to the contest winner.");
        integer("contest.reward-xp", 1000, 0, 1000000, "Fishing XP paid to the contest winner.");

        bool("anticheat.debug", false, "Log AutoFish cast/reel measurements while tuning thresholds.");
        integer("anticheat.min-catches", 8, 3, 20, "Consistent cast/reel cycles needed before an AutoFish check can alert.");
        integer("anticheat.sample-size", 15, 3, 30, "Rolling window of recent cast/reel cycles kept for both AutoFish checks.");
        integer("anticheat.tolerance-ticks", 3, 1, 40, "A check flags when every sampled interval lies within this many ticks.");
        integer("anticheat.alert-cooldown-seconds", 300, 10, 3600, "Minimum seconds between AutoFish alerts for one player.");
        integer("anticheat.strikes", 5, 1, 20, "Failed checks needed to fill the alert bar before the punish command runs.");
        bool("anticheat.punishments", false, "Run the punish commands. While off, the strike bar still fills but no command runs.");
        text("anticheat.punish-command", "ban %player% 3h Automated Fishing", "Console command run when the AutoFish strike bar fills; %player% is replaced.");
        integer("anticheat.afk-kicks-before-punish", 2, 1, 20, "AFK kicks needed before anticheat.afk-punish-command runs.");
        text("anticheat.afk-punish-command", "ban %player% 10m Automated Fishing", "Console command run after the AFK kick limit; %player% is replaced.");

        bool("autorod.prevent-damage", false, "Cancel ordinary damage for out-of-combat players who may receive a rod inside the autorod area.");
        integer("autorod.check-interval-ticks", 40, 10, 200, "How often the autorod area checks for players without a rod.");
        integer("autorod.max-volume", 100000, 1, 1000000, "Maximum blocks in the autorod cuboid.");

        bool("rods.claim-command", true, "Allow players to claim a custom rod with /openfish rod. Off gives rods only through autorod areas and admins.");
        bool("rods.claim-only-in-autorod", false, "Only let /openfish rod hand out a rod while the player is inside a saved autorod area.");
        bool("rods.auto-upgrade", true, "Refresh a custom rod automatically when the player levels up.");
        bool("rods.internal-xp", true, "Award fishing XP from catches. Disable when another plugin controls XP through the API.");
        integer("rods.max-level", 30, 1, 200, "Maximum custom fishing rod level; above 100 the abyssal ranks continue.");
        integer("rods.abyssal-unlock-level", 100, 1, 200, "Rod level needed to buy abyssal bait (levels 6-8) for fish tiers 11-15; set it above rods.max-level to keep abyssal bait locked.");
        decimal("rods.tier-xp-bonus", 0.2, 0, 2, "Extra XP fraction per fish tier above tier 1, so rare species are worth leveling for.");
        decimal("rods.lure-rng-per-step", 0.0025, 0, 1, "RNG tuning gained per Lure level per catch streak step; it slowly raises rare fish, catch tier and junk-reduction odds until the tuning reaches 1.0.");
        integer("rods.rank-reward-coins", 150, 0, 100000, "Coins awarded each time the rod reaches a new named rank (every fifth level by default).");
        bool("rods.broadcast-ranks", false, "Broadcast rank-ups to the whole server.");
        integer("rods.respec-cost", 250, 0, 100000, "Coins needed to reset Lure, Luck, Weight and Multi-Hook and free the whole enchant point pool.");
        integer("rods.xp-per-level", 250, 1, 100000, "XP needed to reach level 2; each later level adds this much plus the step below.");
        integer("rods.xp-step-per-level", 75, 0, 10000, "Extra XP added to the gap to the next custom rod level at each level.");
        decimal("rods.xp-per-kg", 4, 0, 100, "Bonus fishing XP per kilogram.");
        decimal("rods.catch-xp-multiplier", 0.35, 0, 10, "Multiplier on the XP a catch pays; below 1 makes every level take longer.");
        integer("rods.min-catch-xp", 2, 0, 1000, "Lowest XP one fish catch pays; Luck of the Sea raises this floor.");
        decimal("rods.luck-min-xp-per-level", 0.5, 0, 100, "Extra minimum catch XP per Luck of the Sea level; the floor is not multiplied by streak or prestige, so normal catch XP still grows faster.");
        decimal("rods.quality-bonus", 0.5, 0, 2, "Extra XP fraction at a quality 100 spot.");
        integer("rods.lore-level", 5, 1, 100, "Level required to edit the custom rod lore.");
        integer("rods.name-level", 10, 1, 100, "Level required to edit the custom rod name.");
        integer("rods.max-enchant-level", 10, 1, 50, "Base highest level Lure, Luck of the Sea, Weight or Multi-Hook can reach on a custom rod, before prestige bonuses.");
        integer("rods.enchant-point-every", 2, 1, 100, "Every N rod levels grants one fishing-enchant point; each prestige also adds rods.prestige-enchant-points.");
        integer("rods.level-cost-base", 100, 0, 100000, "Coins needed to buy the first rod level with junk money.");
        integer("rods.level-cost-per-level", 50, 0, 100000, "Extra coins added to the price of each rod level above the first.");
        integer("rods.max-prestige", 10, 0, 100, "Prestiges allowed after the level cap; 0 turns prestige off.");
        decimal("rods.prestige-xp-step", 0.10, 0, 10, "Extra XP fraction every level needs per prestige; kept below rods.prestige-xp-bonus at the defaults so each run gets faster.");
        decimal("rods.prestige-xp-bonus", 0.25, 0, 1, "Extra catch XP fraction per prestige; at the default 0.25 it outpaces the longer XP curve, so each run gets faster.");
        integer("rods.prestige-enchant-points", 5, 0, 50, "Extra enchant points added to the rod's pool per prestige; the bonus is available right away and lasts through the run.");
        integer("rods.prestige-enchant-level", 2, 0, 10, "Extra maximum level for Lure, Luck of the Sea, Weight and Multi-Hook per prestige, so the bonus enchant points have room to be spent (capped at 50).");
        integer("rods.prestige-reward-coins", 10000, 0, 10000000, "Coins awarded when a rod prestiges, after the old coin balance is reset.");
        bool("rods.broadcast-prestige", false, "Broadcast every prestige to the whole server.");
        integer("rods.multi-hook-max-level", 20, 0, 50, "Highest Multi-Hook level; 0 disables it. Multi-Hook unlocks after the first prestige.");
        decimal("rods.multi-hook-chance-per-level", 0.05, 0, 1, "Chance for a second fish per Multi-Hook level; at 1.0 every catch brings two fish.");

        bool("outfit.enabled", true, "Enable the prestige fishing outfit, its colors, trims, materials and editor.");

        bool("feedback.boss-bar", true, "Show the Hypixel-style fishing level and streak bar at the top of the screen.");
        integer("feedback.boss-bar-seconds", 8, 0, 300, "Seconds the boss bar stays after XP changes; 0 keeps it visible until logout.");
        bool("feedback.boss-bar-streak", true, "Add the current streak and its XP bonus to the boss bar.");

        bool("quests.enabled", true, "Enable the rotating daily and weekly fishing quests.");
        integer("quests.daily-count", 3, 0, 6, "Daily quests on the board; 0 disables dailies.");
        integer("quests.weekly-count", 1, 0, 3, "Weekly quests on the board; 0 disables weeklies.");
        decimal("quests.target-scale-per-level", 0.025, 0, 10, "Extra target count fraction per rod level above 1; 0 turns target scaling off (0.025 = +2.5% per level).");
        decimal("quests.reward-scale-per-level", 0.05, 0, 10, "Extra coin and XP reward fraction per rod level above 1; 0 turns reward scaling off (0.05 = +5% per level).");
        integer("quests.daily-reward-coins", 400, 0, 1000000, "Coins for one completed daily quest at level 1.");
        integer("quests.daily-reward-xp", 400, 0, 1000000, "Fishing XP for one completed daily quest at level 1.");
        integer("quests.weekly-reward-coins", 2500, 0, 10000000, "Coins for one completed weekly quest at level 1.");
        integer("quests.weekly-reward-xp", 2500, 0, 10000000, "Fishing XP for one completed weekly quest at level 1.");
        bool("quests.broadcast-completions", false, "Broadcast every quest completion to the whole server.");
        integer("quests.daily-rerolls", 1, 0, 3, "Daily quest rerolls each player gets per rotation; 0 turns rerolling off.");

        bool("collection.enabled", true, "Record every discovered species and pay first-catch, tier-completion and size-record coins.");
        integer("collection.first-catch-coins-per-tier", 5, 0, 1000, "Coins for the first catch of a species, multiplied by its fish tier.");
        integer("collection.tier-reward-coins", 200, 0, 100000, "Coins for completing every species in one fish tier.");
        integer("collection.size-milestone-coins", 30, 0, 1000000, "Base coins for a per-species size record (Large x1, Huge x2, Trophy x4).");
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

    private void text(String path, String def, String description) {
        settings.put(path, new Setting(path, "text", description, def,
                value -> {
                    String trimmed = value.trim();
                    if (trimmed.isEmpty()) {
                        throw new IllegalArgumentException("expected text");
                    }
                    return trimmed;
                },
                (config, value) -> config.set(path, value),
                config -> Objects.requireNonNullElse(config.getString(path), def)));
    }

    private void optionalText(String path, String def, String description) {
        settings.put(path, new Setting(path, "text", description, def,
                value -> value.trim(),
                (config, value) -> config.set(path, value),
                config -> Objects.requireNonNullElse(config.getString(path), def)));
    }

    private void choice(String path, String def, List<String> choices, String description) {
        settings.put(path, new Setting(path, "text", description, def,
                value -> {
                    String normalized = value.trim().toLowerCase(Locale.ROOT);
                    if (!choices.contains(normalized)) {
                        throw new IllegalArgumentException("expected one of " + String.join(", ", choices));
                    }
                    return normalized;
                },
                (config, value) -> config.set(path, value),
                config -> Objects.requireNonNullElse(config.getString(path), def)));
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
        // Plain notation matters for small chances such as 0.00001, which
        // Double.toString would show as 1.0E-5 in /openfish config.
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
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
        if (plugin.rods() != null) {
            plugin.rods().refreshCustomRodTooltips();
        }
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
        } else if (path.equals("gui.beta-ui.max-distance")) {
            double candidate = Double.parseDouble(normalized);
            if (candidate < betaUiDistance()) {
                throw new IllegalArgumentException("max-distance cannot be below distance (" + trimDouble(betaUiDistance()) + ")");
            }
        } else if (path.equals("gui.beta-ui.distance")) {
            double candidate = Double.parseDouble(normalized);
            if (candidate > betaUiMaxDistance()) {
                throw new IllegalArgumentException("distance cannot exceed max-distance (" + trimDouble(betaUiMaxDistance()) + ")");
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

    public boolean regenOnlyInAutorod() {
        return raw().getBoolean("fishing.regen-only-in-autorod", true);
    }

    public boolean keepTrophyCatches() {
        return raw().getBoolean("fishing.keep-trophy-catches", false);
    }

    public double junkChance() {
        return clamp(raw().getDouble("fishing.junk-chance", 0.15), 0, 1);
    }

    public double streakXpBonus() {
        return clamp(raw().getDouble("fishing.streak-xp-bonus", 0.05), 0, 1);
    }

    public double streakCoinBonus() {
        return clamp(raw().getDouble("fishing.streak-coin-bonus", 0.05), 0, 1);
    }

    public int streakMaxSteps() {
        return clamp(raw().getInt("fishing.streak-max-steps", 10), 0, 100);
    }

    public long streakMilestoneCoins() {
        return clamp(raw().getLong("fishing.streak-milestone-coins", 100L), 0L, 100000L);
    }

    public double legendaryChance() {
        return clamp(raw().getDouble("fishing.legendary-chance", 0.00001), 0, 1);
    }

    public double nightRareBonus() {
        return clamp(raw().getDouble("fishing.night-rare-bonus", 0.05), 0, 1);
    }

    public double depthRareBonus() {
        return clamp(raw().getDouble("fishing.depth-rare-bonus", 0.005), 0, 0.1);
    }

    public double warmRareBonus() {
        return clamp(raw().getDouble("fishing.warm-rare-bonus", 0.05), 0, 1);
    }

    public double coldSizeBonus() {
        return clamp(raw().getDouble("fishing.cold-size-bonus", 0.05), 0, 1);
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

    public double kelpBonus() {
        return clamp(raw().getDouble("sizes.kelp-bonus", 0.20), 0, 1);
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

    public boolean betaUiEnabled() {
        return raw().getBoolean("gui.beta-ui.enabled", false);
    }

    public String betaUiResourcePackMode() {
        String mode = raw().getString("gui.beta-ui.resource-pack", "auto").trim().toLowerCase(Locale.ROOT);
        return switch (mode) {
            case "url", "off" -> mode;
            default -> "auto";
        };
    }

    public String betaUiResourcePackUrl() {
        return raw().getString("gui.beta-ui.resource-pack-url", "").trim();
    }

    public int betaUiPackPort() {
        return clamp(raw().getInt("gui.beta-ui.pack-port", 8123), 1024, 65535);
    }

    public double betaUiDistance() {
        return clamp(raw().getDouble("gui.beta-ui.distance", 3.0), 2.0, 6.0);
    }

    public double betaUiMaxDistance() {
        return clamp(raw().getDouble("gui.beta-ui.max-distance", 8.0), 3.0, 16.0);
    }

    public boolean betaUiPlayerModel() {
        return raw().getBoolean("gui.beta-ui.player-model", true);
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

    public boolean contestEnabled() {
        return raw().getBoolean("contest.enabled", true);
    }

    public int contestDefaultSeconds() {
        return clamp(raw().getInt("contest.default-seconds", 300), 10, 3600);
    }

    public long contestRewardCoins() {
        return clamp(raw().getInt("contest.reward-coins", 1000), 0, 10000000);
    }

    public long contestRewardXp() {
        return clamp(raw().getInt("contest.reward-xp", 1000), 0, 1000000);
    }

    public int autoFishMinCatches() {
        return clamp(raw().getInt("anticheat.min-catches", 8), 3, 20);
    }

    public int autoFishSampleSize() {
        return clamp(raw().getInt("anticheat.sample-size", 15), 3, 30);
    }

    public boolean autoFishDebug() {
        return raw().getBoolean("anticheat.debug", false);
    }

    public int autoFishToleranceTicks() {
        return clamp(raw().getInt("anticheat.tolerance-ticks", 3), 1, 40);
    }

    public int anticheatStrikes() {
        return clamp(raw().getInt("anticheat.strikes", 5), 1, 20);
    }

    public boolean anticheatPunishments() {
        return raw().getBoolean("anticheat.punishments", false);
    }

    public String anticheatPunishCommand() {
        return raw().getString("anticheat.punish-command", "");
    }

    public int afkKicksBeforePunish() {
        return clamp(raw().getInt("anticheat.afk-kicks-before-punish", 2), 1, 20);
    }

    public String anticheatAfkPunishCommand() {
        return raw().getString("anticheat.afk-punish-command", "");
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

    public boolean rodClaimCommand() {
        return raw().getBoolean("rods.claim-command", true);
    }

    public boolean rodClaimOnlyInAutorod() {
        return raw().getBoolean("rods.claim-only-in-autorod", false);
    }

    public boolean rodsAutoUpgrade() {
        return raw().getBoolean("rods.auto-upgrade", true);
    }

    public boolean rodsInternalXp() {
        return raw().getBoolean("rods.internal-xp", true);
    }

    public int rodMaxLevel() {
        return clamp(raw().getInt("rods.max-level", 30), 1, 200);
    }

    /** Rod level needed to buy abyssal bait (bait level 6 and higher). */
    public int rodAbyssalUnlockLevel() {
        return clamp(raw().getInt("rods.abyssal-unlock-level", 100), 1, 200);
    }

    public int rodXpPerLevel() {
        return clamp(raw().getInt("rods.xp-per-level", 250), 1, 100000);
    }

    public int rodXpStepPerLevel() {
        return clamp(raw().getInt("rods.xp-step-per-level", 75), 0, 10000);
    }

    public double rodTierXpBonus() {
        return clamp(raw().getDouble("rods.tier-xp-bonus", 0.2), 0, 2);
    }

    public long rodRankRewardCoins() {
        return clamp(raw().getLong("rods.rank-reward-coins", 150L), 0L, 100000L);
    }

    public boolean rodBroadcastRanks() {
        return raw().getBoolean("rods.broadcast-ranks", false);
    }

    public long rodRespecCost() {
        return clamp(raw().getLong("rods.respec-cost", 250L), 0L, 100000L);
    }

    public double rodXpPerKg() {
        return clamp(raw().getDouble("rods.xp-per-kg", 4), 0, 100);
    }

    /** Multiplier on the XP one catch pays; below 1 slows the whole track. */
    public double rodCatchXpMultiplier() {
        return clamp(raw().getDouble("rods.catch-xp-multiplier", 0.35), 0, 10);
    }

    /** Lowest XP one fish catch pays before Luck of the Sea adds to it. */
    public int rodMinCatchXp() {
        return clamp(raw().getInt("rods.min-catch-xp", 2), 0, 1000);
    }

    /** Extra minimum catch XP per Luck of the Sea level. */
    public double rodLuckMinXpPerLevel() {
        return clamp(raw().getDouble("rods.luck-min-xp-per-level", 0.5), 0, 100);
    }

    public boolean questsEnabled() {
        return raw().getBoolean("quests.enabled", true);
    }

    public int questDailyCount() {
        return clamp(raw().getInt("quests.daily-count", 3), 0, 6);
    }

    public int questWeeklyCount() {
        return clamp(raw().getInt("quests.weekly-count", 1), 0, 3);
    }

    /** Extra target fraction per rod level above 1; 0 disables target scaling. */
    public double questTargetScalePerLevel() {
        return clamp(raw().getDouble("quests.target-scale-per-level", 0.025), 0, 10);
    }

    /** Extra coin and XP reward fraction per rod level above 1; 0 disables reward scaling. */
    public double questRewardScalePerLevel() {
        return clamp(raw().getDouble("quests.reward-scale-per-level", 0.05), 0, 10);
    }

    public long questDailyRewardCoins() {
        return clamp(raw().getLong("quests.daily-reward-coins", 400L), 0L, 1000000L);
    }

    public long questDailyRewardXp() {
        return clamp(raw().getLong("quests.daily-reward-xp", 400L), 0L, 1000000L);
    }

    public long questWeeklyRewardCoins() {
        return clamp(raw().getLong("quests.weekly-reward-coins", 2500L), 0L, 10000000L);
    }

    public long questWeeklyRewardXp() {
        return clamp(raw().getLong("quests.weekly-reward-xp", 2500L), 0L, 10000000L);
    }

    public boolean questBroadcastCompletions() {
        return raw().getBoolean("quests.broadcast-completions", false);
    }

    public int questDailyRerolls() {
        return clamp(raw().getInt("quests.daily-rerolls", 1), 0, 3);
    }

    public double rodXpQualityBonus() {
        return clamp(raw().getDouble("rods.quality-bonus", 0.5), 0, 2);
    }

    /** RNG tuning a Lure level gains for each catch streak step, up to 1.0. */
    public double rodLureRngPerStep() {
        return clamp(raw().getDouble("rods.lure-rng-per-step", 0.0025), 0, 1);
    }

    public int rodLoreLevel() {
        return clamp(raw().getInt("rods.lore-level", 5), 1, 100);
    }

    public int rodNameLevel() {
        return clamp(raw().getInt("rods.name-level", 10), 1, 100);
    }

    public int rodMaxEnchantLevel() {
        return clamp(raw().getInt("rods.max-enchant-level", 10), 1, 50);
    }

    public int rodEnchantPointEvery() {
        return clamp(raw().getInt("rods.enchant-point-every", 2), 1, 100);
    }

    public int rodPrestigeEnchantPoints() {
        return clamp(raw().getInt("rods.prestige-enchant-points", 5), 0, 50);
    }

    public int rodPrestigeEnchantLevel() {
        return clamp(raw().getInt("rods.prestige-enchant-level", 2), 0, 10);
    }

    public long rodLevelCostBase() {
        return clamp(raw().getLong("rods.level-cost-base", 100L), 0L, 100000L);
    }

    public long rodLevelCostPerLevel() {
        return clamp(raw().getLong("rods.level-cost-per-level", 50L), 0L, 100000L);
    }

    public int rodMaxPrestige() {
        return clamp(raw().getInt("rods.max-prestige", 10), 0, 100);
    }

    public double rodPrestigeXpStep() {
        return clamp(raw().getDouble("rods.prestige-xp-step", 0.10), 0, 10);
    }

    public double rodPrestigeXpBonus() {
        return clamp(raw().getDouble("rods.prestige-xp-bonus", 0.25), 0, 1);
    }

    public long rodPrestigeRewardCoins() {
        return clamp(raw().getLong("rods.prestige-reward-coins", 10000L), 0L, 10000000L);
    }

    public boolean rodBroadcastPrestige() {
        return raw().getBoolean("rods.broadcast-prestige", false);
    }

    public int rodMultiHookMaxLevel() {
        return clamp(raw().getInt("rods.multi-hook-max-level", 20), 0, 50);
    }

    public double rodMultiHookChancePerLevel() {
        return clamp(raw().getDouble("rods.multi-hook-chance-per-level", 0.05), 0, 1);
    }

    public boolean outfitEnabled() {
        return raw().getBoolean("outfit.enabled", true);
    }

    public boolean bossBarEnabled() {
        return raw().getBoolean("feedback.boss-bar", true);
    }

    public int bossBarSeconds() {
        return clamp(raw().getInt("feedback.boss-bar-seconds", 8), 0, 300);
    }

    public boolean bossBarStreak() {
        return raw().getBoolean("feedback.boss-bar-streak", true);
    }

    public boolean collectionEnabled() {
        return raw().getBoolean("collection.enabled", true);
    }

    public int collectionFirstCatchCoinsPerTier() {
        return clamp(raw().getInt("collection.first-catch-coins-per-tier", 5), 0, 1000);
    }

    public long collectionTierRewardCoins() {
        return clamp(raw().getLong("collection.tier-reward-coins", 200L), 0L, 100000L);
    }

    public long collectionSizeMilestoneCoins() {
        return clamp(raw().getLong("collection.size-milestone-coins", 30L), 0L, 1000000L);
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
