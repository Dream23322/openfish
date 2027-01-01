package dev.openfish.rod;

import dev.openfish.OpenFishPlugin;
import dev.openfish.api.CustomRodView;
import dev.openfish.api.OpenFishApi;
import dev.openfish.api.event.OpenFishRodUpgradeEvent;
import dev.openfish.api.event.OpenFishXpGainEvent;
import dev.openfish.fishing.Bait;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import dev.openfish.util.Perms;
import dev.openfish.util.UiSound;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/**
 * Internal implementation of {@link OpenFishApi}.
 *
 * <p>Plugins must obtain the API through {@code OpenFishPlugin#api()} and code
 * against the interface. Public methods declared here but not on the interface
 * are implementation details used by the rest of the plugin and may change
 * without notice.</p>
 */
public final class RodManager implements OpenFishApi {
    public static final String NAME_PERMISSION = "openfish.rod.name";
    public static final String LORE_PERMISSION = "openfish.rod.lore";
    public static final String ENCHANT_PERMISSION = "openfish.rod.enchant";

    private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9 _-]{1,24}");
    private static final Pattern LORE_PATTERN = Pattern.compile("[A-Za-z0-9 _.,!?'\"()&:+\\-]{1,80}");
    private static final long COMPACT_LEVELUP_DELAY_TICKS = 20L;
    /** XP kept by the one-time move from the old flat curve to the widening one. */
    private static final double XP_KEPT_ON_CURVE_MIGRATION = 0.75;
    /**
     * The old flat curve shipped with stats.yml version 1. The cut is scoped
     * to exactly that version, so a later stats format bump (version 3, ...)
     * can never run it again.
     */
    private static final int XP_CURVE_MIGRATION_FROM_VERSION = 1;
    private static final List<String> EXPENSIVE_WORDS = List.of(
            "netherite", "diamond", "emerald", "elytra", "trident", "mace", "shulker",
            "sword", "pickaxe", "helmet", "chestplate", "leggings", "boots", "totem",
            "beacon", "conduit", "dragon", "star", "golden apple", "enchanted",
            "legendary", "mythic", "god", "admin", "server", "mending",
            "unbreaking", "fortune", "silk touch", "looting", "sharpness",
            "efficiency", "protection", "infinity", "frost walker", "respiration",
            "aqua affinity", "quick charge", "multishot", "piercing", "flame",
            "impaling", "loyalty", "channeling", "riptide", "sweeping",
            "knockback", "fire aspect", "thorns", "depth strider", "soul speed",
            "swift sneak", "feather falling"
    );

    private final OpenFishPlugin plugin;
    private final CustomRodItemFactory items;
    private final Map<UUID, BukkitTask> pendingCompactLevelUps = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> pendingCompactLevels = new ConcurrentHashMap<>();

    public record CatchReward(long xpGained, int oldLevel, int newLevel, boolean rodUpgraded) {
        public boolean levelUp() {
            return newLevel > oldLevel;
        }
    }

    /**
     * What an over-budget enchant repair found: the level it judged by, the
     * points the rod had spent, the points that level and prestige allow, and
     * whether any enchantments were reset.
     */
    public record EnchantRefund(int level, int spent, int allowed, boolean repaired) {
        public EnchantRefund(int level, int spent, int allowed) {
            this(level, spent, allowed, spent > allowed);
        }
    }

    private record XpAward(long oldXp, long newXp, int oldLevel, int newLevel, boolean rodUpgraded) {
        public boolean levelUp() {
            return newLevel > oldLevel;
        }

        public long gained() {
            return newXp - oldXp;
        }
    }

    public RodManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.items = new CustomRodItemFactory(plugin);
    }

    public void load() {
        plugin.getLogger().info("Custom rods ready: level 1-" + maxLevel()
                + ", " + plugin.config().rodXpPerLevel() + " XP for level 2, +"
                + plugin.config().rodXpStepPerLevel() + " XP per level after that, catch XP x"
                + plugin.config().rodCatchXpMultiplier());
        migrateXpCurve();
        // Vanilla command paths that do not fire EnchantItemEvent (console
        // /enchant, /execute as ..., /item modify) can still write enchantments
        // into a custom rod. Re-rendering owned rods from the OpenFish view
        // makes those writes transient and keeps the item boundary true.
        Bukkit.getScheduler().runTaskTimer(plugin, this::normalizeOnlineRods, 40L, 40L);
    }

    private void normalizeOnlineRods() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!hasCustomRod(player)) {
                continue;
            }
            try {
                reconcileCustomRod(player);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Could not normalize custom rod for "
                        + player.getName() + ": " + exception.getMessage());
            }
        }
    }

    /**
     * Removes enchantments that did not come from OpenFish and rebuilds the
     * tooltip when a stored rod no longer matches the stats. The item's own
     * level is preserved: with {@code rods.auto-upgrade: false}, external
     * progression owns it and the item must not silently follow the XP level.
     *
     * <p>This method does not judge the point budget; call
     * {@link #repairExcessEnchants(Player)} first when it may be over-spent.</p>
     */
    public boolean normalizeCustomRodEnchantments(Player player) {
        return normalizeCustomRodEnchantments(player, player.getInventory());
    }

    /**
     * Re-renders every online player's owned rods after a config change, so
     * config-dependent tooltip lines (prestige bonuses, enchant caps and point
     * totals) do not stay stale. Repairs an over-budget rod first, and keeps
     * an external item level when {@code rods.auto-upgrade} is off.
     */
    public void refreshCustomRodTooltips() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!hasCustomRod(player)) {
                continue;
            }
            try {
                repairExcessEnchants(player);
                refreshCustomRodPreservingLevel(player);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Could not refresh the custom rod tooltip for "
                        + player.getName() + ": " + exception.getMessage());
            }
        }
    }

    /**
     * Brings an online player's owned rods back in line with their stored
     * stats: repairs an over-spent point budget, normalizes enchantment data
     * and tooltips, and follows a stale item level. Safe to call from any
     * player-facing entry point, including one where the only rod is still in
     * a container (the container itself is normalized separately).
     */
    public void reconcileCustomRod(Player player) {
        repairExcessEnchants(player);
        normalizeCustomRodEnchantments(player);
        reconcileRodLevel(player);
    }

    /**
     * Also used when a container is opened, so a command that wrote an
     * enchantment into a stored custom rod is repaired before it can be used.
     * A stale tooltip is rebuilt too, not just the item's enchantment data.
     */
    public boolean normalizeCustomRodEnchantments(Player player, Inventory inventory) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        Map<Enchantment, Integer> expected = new HashMap<>();
        if (stats.lureLevel() > 0) {
            expected.put(Enchantment.LURE, stats.lureLevel());
        }
        if (stats.luckLevel() > 0) {
            expected.put(Enchantment.LUCK_OF_THE_SEA, stats.luckLevel());
        }
        ItemStack[] contents = inventory.getContents();
        boolean changed = false;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (!items.isCustomRod(item) || !player.getUniqueId().equals(items.owner(item))) {
                continue;
            }
            // Weight is stored in the item data as well as in stats. Comparing
            // both catches a rod pulled from a container after its owner's
            // points were reset: its old Lure, Luck, Weight and Multi-Hook (and the lore
            // that advertises them) have to disappear together.
            boolean enchantsMatch = item.getEnchantments().equals(expected);
            boolean weightMatches = items.weightLevel(item) == stats.weightLevel();
            boolean multiHookMatches = items.multiHookLevel(item) == stats.multiHookLevel();
            if (enchantsMatch && weightMatches && multiHookMatches) {
                continue;
            }
            inventory.setItem(slot, renderRodPreservingLevel(item, stats));
            changed = true;
        }
        return changed;
    }

    /**
     * One-time move from the old flat curve to the widening one. The old curve
     * granted a level every {@code rods.xp-per-level} XP, so the same stored
     * total now buys far fewer levels; keep 75% of every player's XP and let
     * each rod re-render from the new level instead of resetting progression.
     * The stored stats version records the migration, so a restart or a future
     * format bump cannot take another 25%. The stats are exported first; without
     * that backup the migration is skipped and retried on the next boot.
     */
    private void migrateXpCurve() {
        if (plugin.stats().isReadOnly()
                || plugin.stats().loadedVersion() != XP_CURVE_MIGRATION_FROM_VERSION) {
            return;
        }
        if (!plugin.config().rodsInternalXp()) {
            plugin.getLogger().info("Skipping the XP curve migration: rods.internal-xp is disabled, "
                    + "so another plugin owns XP");
            return;
        }
        Path backup = plugin.stats().backupBeforeXpCurveMigration();
        if (backup == null) {
            plugin.getLogger().severe("Skipping the XP curve migration: the stats could not be backed up");
            return;
        }
        long perLevel = Math.max(1, plugin.config().rodXpPerLevel());
        int changed = 0;
        int highestOldLevel = 0;
        int highestNewLevel = 0;
        for (PlayerStats stats : plugin.stats().snapshot()) {
            if (stats.xp() <= 0) {
                continue;
            }
            int oldLevel = (int) Math.min(maxLevel(), stats.xp() / perLevel + 1);
            stats.setXp(Math.round(stats.xp() * XP_KEPT_ON_CURVE_MIGRATION));
            int newLevel = levelForXp(stats.xp());
            if (oldLevel > highestOldLevel) {
                highestOldLevel = oldLevel;
                highestNewLevel = newLevel;
            }
            changed++;
        }
        plugin.stats().markDirty();
        // The new version and the scaled XP are written together, so the cut
        // is applied exactly once even if the server stops right after this.
        plugin.stats().markXpCurveMigrated();
        boolean persisted = plugin.stats().saveNow();
        plugin.getLogger().info("Backed up the stats to " + backup.getFileName()
                + " before the XP curve migration");
        plugin.getLogger().info("XP curve migration: kept 75% of the XP of "
                + changed + " player(s); highest level " + highestOldLevel + " -> " + highestNewLevel
                + (persisted ? "" : " (kept in memory; the next save retries writing openfish.db)"));
        if (!plugin.config().rodsAutoUpgrade()) {
            plugin.getLogger().info("Rod item levels are left to external progression "
                    + "(rods.auto-upgrade: false); the migration only rescales stored XP");
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            repairExcessEnchants(player);
            reconcileRodLevel(player);
        }
    }

    /**
     * Re-renders a player's rod when its stored level no longer matches the
     * level the stored XP grants, so an item follows a curve change in either
     * direction. With {@code rods.auto-upgrade: false} the item owns
     * progression and is left alone.
     */
    public void reconcileRodLevel(Player player) {
        if (!plugin.config().rodsAutoUpgrade() || !hasCustomRod(player)) {
            return;
        }
        int level = getRodLevel(player);
        for (ItemStack stack : player.getInventory().getContents()) {
            if (items.isCustomRod(stack) && player.getUniqueId().equals(items.owner(stack))
                    && items.level(stack) != level) {
                refreshCustomRod(player);
                return;
            }
        }
    }

    @Override
    public long getFishingXp(Player player) {
        return getFishingXp(player.getUniqueId());
    }

    @Override
    public long getFishingXp(UUID playerId) {
        return plugin.stats().xp(playerId);
    }

    @Override
    public int getRodLevel(Player player) {
        return getRodLevel(player.getUniqueId());
    }

    @Override
    public int getRodLevel(UUID playerId) {
        PlayerStats stats = plugin.stats().get(playerId);
        return stats == null ? 1 : levelForXp(stats.xp(), stats.prestige());
    }

    @Override
    public CustomRodView getCustomRod(Player player) {
        PlayerStats stats = plugin.stats().get(player.getUniqueId());
        return stats == null ? emptyView(player.getUniqueId())
                : view(stats, levelForXp(stats.xp(), stats.prestige()));
    }

    @Override
    public CustomRodView getCustomRod(UUID playerId) {
        PlayerStats stats = plugin.stats().get(playerId);
        return stats == null ? emptyView(playerId)
                : view(stats, levelForXp(stats.xp(), stats.prestige()));
    }

    /** The level-1 snapshot returned for a player who has no record yet. */
    private CustomRodView emptyView(UUID playerId) {
        return new CustomRodView(playerId, 0, 1, maxLevel(), xpForLevel(2),
                "", "", 0, 0, 0, enchantPointsFor(1), 0);
    }

    @Override
    public boolean hasCustomRod(Player player) {
        for (ItemStack stack : player.getInventory().getContents()) {
            if (items.isCustomRod(stack) && player.getUniqueId().equals(items.owner(stack))) {
                return true;
            }
        }
        // A rod lifted onto the cursor is not in getContents(); without this
        // check the autorod area would hand out a second rod while the player
        // is dragging the first one around.
        ItemStack cursor = player.getItemOnCursor();
        return items.isCustomRod(cursor) && player.getUniqueId().equals(items.owner(cursor));
    }

    @Override
    public boolean giveCustomRod(Player player) {
        if (!hasRodAccess(player) || hasCustomRod(player)) {
            return false;
        }
        ItemStack item = items.create(view(player));
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
        // Never spill a rod into the world here. The autorod check runs every
        // few seconds; dropping the leftovers made a full inventory produce a
        // stream of item entities that could be used to lag the server.
        return leftovers.isEmpty();
    }

    @Override
    public boolean refreshCustomRod(Player player) {
        CustomRodView view = view(player);
        Inventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        boolean changed = false;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (!items.isCustomRod(item) || !player.getUniqueId().equals(items.owner(item))) {
                continue;
            }
            inventory.setItem(slot, items.create(view));
            changed = true;
        }
        return changed;
    }

    /**
     * Re-renders owned rods without adopting the stored-XP level when the
     * player has Lure, so the streak-dependent tuning line in the rod tooltip
     * follows a catch or a broken streak. Does nothing without Lure.
     */
    public boolean refreshLureTooltip(Player player) {
        PlayerStats stats = plugin.stats().get(player.getUniqueId());
        if (stats == null || stats.lureLevel() <= 0) {
            return false;
        }
        return refreshCustomRodPreservingLevel(player);
    }

    /**
     * Re-renders names, lore and enchant levels without adopting the stored XP
     * level. This keeps {@code rods.auto-upgrade: false} external progression
     * intact when an admin command changes a cosmetic field.
     */
    private boolean refreshCustomRodPreservingLevel(Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        Inventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        boolean changed = false;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (!items.isCustomRod(item) || !player.getUniqueId().equals(items.owner(item))) {
                continue;
            }
            inventory.setItem(slot, renderRodPreservingLevel(item, stats));
            changed = true;
        }
        return changed;
    }

    /**
     * Rebuilds one owned custom rod from the stored stats while keeping the
     * level already on the item. Points always follow the stored-XP level,
     * which is the pool {@link #addRodEnchant(Player, String)} spends, even
     * when an external plugin owns the item's level.
     */
    private ItemStack renderRodPreservingLevel(ItemStack item, PlayerStats stats) {
        int itemLevel = items.level(item);
        if (itemLevel <= 0) {
            itemLevel = levelForXp(stats.xp(), stats.prestige());
        }
        itemLevel = Math.max(1, Math.min(maxLevel(), itemLevel));
        return items.create(view(stats, itemLevel));
    }

    @Override
    public long addFishingXp(Player player, long amount) {
        XpAward award = applyXp(player, amount);
        notifyLevelAward(player, award);
        plugin.achievements().check(player);
        return award.newXp();
    }

    private static long saturatedAdd(long left, long right) {
        if (right <= 0) {
            return left;
        }
        return left > Long.MAX_VALUE - right ? Long.MAX_VALUE : left + right;
    }

    private XpAward applyXp(Player player, long amount) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        long current = stats.xp();
        OpenFishXpGainEvent event = new OpenFishXpGainEvent(player, Math.max(0, amount));
        Bukkit.getPluginManager().callEvent(event);
        int prestige = stats.prestige();
        int currentLevel = levelForXp(current, prestige);
        if (event.isCancelled() || event.getAmount() <= 0) {
            return new XpAward(current, current, currentLevel, currentLevel, false);
        }
        int oldLevel = levelForXp(stats.xp(), prestige);
        int prospectiveLevel = levelForXp(saturatedAdd(stats.xp(), event.getAmount()), prestige);
        if (!confirmUpgrade(player, oldLevel, prospectiveLevel)) {
            return new XpAward(current, current, oldLevel, oldLevel, false);
        }
        stats.addXp(event.getAmount());
        plugin.stats().markDirty();
        int newLevel = levelForXp(stats.xp(), prestige);
        boolean upgraded = newLevel > oldLevel
                && plugin.config().rodsAutoUpgrade()
                && applyRodUpgrade(player, oldLevel, false);
        if (!upgraded) {
            // The XP line on the rod follows every gain, not just a level-up.
            // Preserving the item's level keeps rods.auto-upgrade: false from
            // silently adopting progression the item has not been given.
            refreshCustomRodPreservingLevel(player);
        }
        return new XpAward(current, stats.xp(), oldLevel, newLevel, upgraded);
    }

    private void notifyLevelAward(Player player, XpAward award) {
        notifyAward(player, award.oldLevel(), award.newLevel(), award.newXp(), award.rodUpgraded(), true);
    }

    private void notifyAward(Player player, int oldLevel, int newLevel, long xp,
                             boolean rodUpgraded, boolean allowTitle) {
        plugin.progressionBars().update(player);
        if (newLevel <= oldLevel) {
            return;
        }
        announceLevelUp(player, newLevel, xp);
        announceAbyssalUnlock(player, oldLevel, newLevel);
        if (rodUpgraded && !plugin.config().compactCatches()) {
            announceRodUpgrade(player, oldLevel, xp);
        }
        handleRankUp(player, oldLevel, newLevel, allowTitle);
        plugin.progressionBars().levelUp(player, oldLevel, newLevel);
    }

    /**
     * Awards the coins and feedback for every rank band crossed by one level
     * gain. A huge API XP grant can cross several bands at once, so the reward
     * is multiplied by the number of ranks crossed.
     */
    private void handleRankUp(Player player, int oldLevel, int newLevel, boolean allowTitle) {
        int max = maxLevel();
        RodRank oldRank = RodRank.forLevel(oldLevel, max);
        RodRank newRank = RodRank.forLevel(newLevel, max);
        if (newRank == oldRank) {
            return;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        long reward = Math.max(0L, plugin.config().rodRankRewardCoins())
                * Math.max(1, newRank.ordinal() - oldRank.ordinal());
        if (reward > 0) {
            stats.addCoins(reward);
            plugin.stats().markDirty();
        }
        Map<String, String> placeholders = Map.of(
                "player", player.getName(),
                "rank", newRank.displayName(),
                "level", Integer.toString(newLevel),
                "coins", Fmt.coins(reward)
        );
        plugin.messages().send(player, "rank-up", placeholders);
        if (allowTitle) {
            player.showTitle(Title.title(
                    plugin.messages().component("title-rank-up", placeholders),
                    plugin.messages().component("subtitle-rank-up", placeholders),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(400))
            ));
        }
        if (plugin.config().rodBroadcastRanks()) {
            Bukkit.broadcast(plugin.messages().prefixed(
                    plugin.messages().component("rank-broadcast", placeholders)));
        }
        plugin.sounds().play(player, UiSound.OUTSTANDING);
    }

    /** What a level actually unlocked, for the boss-bar flash. */
    public String levelUpReward(int oldLevel, int newLevel) {
        return levelUpReward(oldLevel, newLevel, 0);
    }

    /** What a level actually unlocked for a rod at the given prestige. */
    public String levelUpReward(int oldLevel, int newLevel, int prestige) {
        List<String> rewards = new ArrayList<>();
        int points = enchantPointsFor(newLevel, prestige) - enchantPointsFor(oldLevel, prestige);
        if (points > 0) {
            rewards.add("+" + points + " enchant point" + (points == 1 ? "" : "s"));
        }
        int lore = plugin.config().rodLoreLevel();
        if (oldLevel < lore && newLevel >= lore) {
            rewards.add("custom lore unlocked");
        }
        int name = plugin.config().rodNameLevel();
        if (oldLevel < name && newLevel >= name) {
            rewards.add("custom name unlocked");
        }
        int abyssal = abyssalUnlockLevel();
        if (abyssal <= maxLevel() && oldLevel < abyssal && newLevel >= abyssal) {
            rewards.add("abyssal bait unlocked");
        }
        return rewards.isEmpty() ? "keep fishing" : String.join(", ", rewards);
    }

    /**
     * Clears Lure, Luck, Weight and Multi-Hook and frees the whole point pool. This is the
     * respec: the level still grants the same points, so the player can spend
     * them on a different build instead of being locked into an early choice.
     */
    public boolean respecEnchants(Player player) {
        if (!hasRodAccess(player)) {
            plugin.messages().send(player, "rod-nofish-denied", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (!hasFeature(player, "enchant")) {
            plugin.messages().send(player, "rod-feature-permission", Map.of("feature", "enchant points"));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (!hasCustomRod(player)) {
            plugin.messages().send(player, "rod-info-not-owned", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int spent = stats.lureLevel() + stats.luckLevel() + stats.weightLevel()
                + stats.multiHookLevel();
        if (spent <= 0) {
            plugin.messages().send(player, "rod-respec-none", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        long cost = Math.max(0L, plugin.config().rodRespecCost());
        if (!stats.spendCoins(cost)) {
            plugin.messages().send(player, "rod-respec-no-coins", Map.of(
                    "cost", Fmt.coins(cost),
                    "balance", Fmt.coins(stats.coins())
            ));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        stats.setLureLevel(0);
        stats.setLuckLevel(0);
        stats.setWeightLevel(0);
        stats.setMultiHookLevel(0);
        plugin.stats().markDirty();
        refreshCustomRodPreservingLevel(player);
        plugin.messages().send(player, "rod-respec-done", Map.of(
                "points", Integer.toString(spent),
                "cost", Fmt.coins(cost),
                "balance", Fmt.coins(stats.coins())
        ));
        plugin.sounds().play(player, UiSound.SUCCESS);
        return true;
    }

    /** Outcome of a prestige attempt; a failure has already sent its message. */
    public enum PrestigeResult { DONE, NOT_AT_MAX, MAX_PRESTIGE, NO_ROD, DENIED }

    /**
     * Starts the next prestige run: XP, the four enchants and the coin balance
     * go back to zero, the prestige count rises, and the player is then paid
     * the prestige coins. A prestige raises the XP every level needs, but pays
     * a bigger catch XP bonus; at the defaults the bonus outpaces the curve, so
     * each run is faster and stronger than the one before. It also adds bonus
     * enchant points to the rod's pool and raises the effective enchant level
     * cap, so the player can add more points on the new run. The level cap never
     * rises; the stars mark the new track.
     */
    public PrestigeResult prestige(Player player) {
        if (!hasRodAccess(player)) {
            plugin.messages().send(player, "rod-nofish-denied", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return PrestigeResult.DENIED;
        }
        if (!hasCustomRod(player)) {
            plugin.messages().send(player, "rod-info-not-owned", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return PrestigeResult.NO_ROD;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int level = getRodLevel(player);
        if (level < maxLevel()) {
            plugin.messages().send(player, "prestige-not-max", Map.of(
                    "level", Integer.toString(level),
                    "max", Integer.toString(maxLevel())
            ));
            plugin.sounds().play(player, UiSound.ERROR);
            return PrestigeResult.NOT_AT_MAX;
        }
        int next = stats.prestige() + 1;
        int maxPrestige = maxPrestige();
        if (maxPrestige <= 0) {
            plugin.messages().send(player, "prestige-disabled", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return PrestigeResult.MAX_PRESTIGE;
        }
        if (next > maxPrestige) {
            plugin.messages().send(player, "prestige-max", Map.of(
                    "prestige", Integer.toString(maxPrestige)
            ));
            plugin.sounds().play(player, UiSound.ERROR);
            return PrestigeResult.MAX_PRESTIGE;
        }

        stats.setPrestige(next);
        stats.setXp(0);
        stats.setLureLevel(0);
        stats.setLuckLevel(0);
        stats.setWeightLevel(0);
        stats.setMultiHookLevel(0);
        // Start every run from the same balance instead of banking old junk
        // coins through prestige, then pay the configured reward.
        stats.clearCoins();
        long reward = Math.max(0L, plugin.config().rodPrestigeRewardCoins());
        if (reward > 0) {
            stats.addCoins(reward);
        }
        plugin.stats().markDirty();
        // The rod is level 1 again on the longer track, with the new stars.
        refreshCustomRod(player);

        int bonusPercent = (int) Math.round(plugin.config().rodPrestigeXpBonus() * 100);
        Map<String, String> placeholders = Map.of(
                "player", player.getName(),
                "prestige", Integer.toString(next),
                "stars", prestigeStars(next),
                "coins", Fmt.coins(reward),
                "bonus", Integer.toString(bonusPercent),
                "step", Integer.toString((int) Math.round(
                        plugin.config().rodPrestigeXpStep() * 100 * next)),
                "enchant-points", Integer.toString(prestigeEnchantPointBonus(next)),
                "max-enchant", Integer.toString(maxEnchantLevel(next))
        );
        plugin.messages().send(player, "prestige-done", placeholders);
        if (next == 1) {
            plugin.messages().send(player, "prestige-unlocks", Map.of());
        }
        plugin.outfits().onPrestige(player, next);
        player.showTitle(Title.title(
                plugin.messages().component("title-prestige", placeholders),
                plugin.messages().component("subtitle-prestige", placeholders),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(500))
        ));
        plugin.sounds().play(player, UiSound.OUTSTANDING);
        if (plugin.config().rodBroadcastPrestige()) {
            Bukkit.broadcast(plugin.messages().prefixed(
                    plugin.messages().component("prestige-broadcast", placeholders)));
        }
        plugin.achievements().check(player);
        return PrestigeResult.DONE;
    }

    private void announceLevelUp(Player player, int level, long xp) {
        // The boss bar owns the ambient level-up moment. Keep the action-bar
        // fallback for servers that disabled the HUD or cannot render it, so
        // the level is never silent either way.
        if (!plugin.config().bossBarEnabled() || !plugin.progressionBars().isAvailable()) {
            if (plugin.config().compactCatches()) {
                scheduleCompactLevelUp(player, level);
            } else {
                plugin.messages().actionBar(player, "rod-level-up", Map.of(
                        "level", Integer.toString(level),
                        "xp", Long.toString(xp)
                ));
            }
        }
        plugin.sounds().play(player, UiSound.SUCCESS);
    }

    private void announceRodUpgrade(Player player, int oldLevel, long xp) {
        int level = getRodLevel(player);
        plugin.messages().send(player, "rod-upgraded", Map.of(
                "old", Integer.toString(oldLevel),
                "level", Integer.toString(level),
                "xp", Long.toString(xp)
        ));
    }

    private void scheduleCompactLevelUp(Player player, int level) {
        UUID playerId = player.getUniqueId();
        pendingCompactLevels.put(playerId, level);
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pendingCompactLevelUps.remove(playerId);
            Integer pendingLevel = pendingCompactLevels.remove(playerId);
            if (player.isOnline() && pendingLevel != null) {
                plugin.messages().actionBar(player, "rod-level-up-compact", Map.of(
                        "level", Integer.toString(pendingLevel)
                ));
            }
        }, COMPACT_LEVELUP_DELAY_TICKS);
        BukkitTask previous = pendingCompactLevelUps.put(playerId, task);
        if (previous != null) {
            previous.cancel();
        }
    }

    private void cancelCompactLevelTask(Player player) {
        BukkitTask pending = pendingCompactLevelUps.remove(player.getUniqueId());
        if (pending != null) {
            pending.cancel();
        }
    }

    public void cancelPendingCompactLevelUp(Player player) {
        cancelCompactLevelTask(player);
        pendingCompactLevels.remove(player.getUniqueId());
    }

    @Override
    public long setFishingXp(Player player, long xp) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int oldLevel = levelForXp(stats.xp(), stats.prestige());
        int newLevel = levelForXp(Math.max(0, xp), stats.prestige());
        if (!confirmUpgrade(player, oldLevel, newLevel)) {
            return stats.xp();
        }
        stats.setXp(xp);
        plugin.stats().markDirty();
        // Lowering XP can take away the points that paid for the rod's
        // enchantments; refund the smaller real pool instead of leaving the
        // old allocation in place.
        repairExcessEnchants(player);
        if (plugin.config().rodsAutoUpgrade()) {
            if (newLevel > oldLevel) {
                applyRodUpgrade(player, oldLevel);
            } else {
                refreshCustomRod(player);
            }
        }
        // An absolute admin/API set is an override, not an earned level-up:
        // show the new position but do not pay rank coins, which a caller
        // could otherwise mint by lowering and raising XP repeatedly.
        plugin.progressionBars().update(player);
        plugin.achievements().check(player);
        return stats.xp();
    }

    /**
     * How strongly Lure tunes the RNG at this catch streak, from 0 to 1.
     * Each Lure level builds slowly as the streak grows:
     * {@code level * streak * rods.lure-rng-per-step}, capped at 1.0.
     */
    public double lureTuning(int lureLevel, int streak) {
        if (lureLevel <= 0 || streak <= 0) {
            return 0;
        }
        double perStep = plugin.config().rodLureRngPerStep();
        if (perStep <= 0) {
            return 0;
        }
        return Math.min(1.0, (double) Math.max(0, lureLevel) * Math.max(0, streak) * perStep);
    }

    /** Lure tuning as a whole percentage for menus and tooltips. */
    public int lureTuningPercent(int lureLevel, int streak) {
        return (int) Math.round(lureTuning(lureLevel, streak) * 100);
    }

    /**
     * Sets stored fishing XP for an offline player. Enchantments the new
     * level no longer pays for are cleared right away, and the owned rod item
     * catches up from the stored stats the next time its owner joins.
     */
    public long setStoredFishingXp(PlayerStats stats, long xp) {
        stats.setXp(xp);
        plugin.stats().markDirty();
        repairExcessEnchants(stats);
        plugin.stats().saveAsync();
        return stats.xp();
    }

    @Override
    public boolean upgradeRod(Player player) {
        if (!hasCustomRod(player)) {
            plugin.messages().send(player, "rod-info-not-owned", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        CustomRodView view = view(player);
        int oldLevel = staleRodLevel(player, view.level());
        if (oldLevel == Integer.MAX_VALUE) {
            return false;
        }
        oldLevel = Math.max(1, oldLevel);
        OpenFishRodUpgradeEvent event = new OpenFishRodUpgradeEvent(player, oldLevel, view.level());
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            rollbackToItemLevel(player, oldLevel);
            return false;
        }
        boolean upgraded = applyRodUpgrade(player, oldLevel);
        if (upgraded) {
            plugin.achievements().check(player);
        }
        return upgraded;
    }

    private void rollbackToItemLevel(Player player, int itemLevel) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        long cap = xpForLevel(itemLevel, stats.prestige());
        if (stats.xp() > cap) {
            stats.setXp(cap);
            plugin.stats().markDirty();
            repairExcessEnchants(player);
        }
        refreshCustomRod(player);
    }

    /**
     * Fires the cancellable upgrade event before XP is committed. A cancelled
     * event therefore leaves both the item and the stored level untouched,
     * instead of accepting XP and silently skipping the item refresh.
     */
    private boolean confirmUpgrade(Player player, int oldLevel, int newLevel) {
        if (!plugin.config().rodsAutoUpgrade() || newLevel <= oldLevel || !hasCustomRod(player)) {
            return true;
        }
        OpenFishRodUpgradeEvent event = new OpenFishRodUpgradeEvent(player, oldLevel, newLevel);
        Bukkit.getPluginManager().callEvent(event);
        return !event.isCancelled();
    }

    private int staleRodLevel(Player player, int currentLevel) {
        int oldest = Integer.MAX_VALUE;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (!items.isCustomRod(stack) || !player.getUniqueId().equals(items.owner(stack))) {
                continue;
            }
            int itemLevel = items.level(stack);
            if (itemLevel < currentLevel) {
                oldest = Math.min(oldest, itemLevel);
            }
        }
        return oldest;
    }

    private boolean applyRodUpgrade(Player player, int oldLevel) {
        return applyRodUpgrade(player, oldLevel, true);
    }

    private boolean applyRodUpgrade(Player player, int oldLevel, boolean announce) {
        CustomRodView view = view(player);
        int staleLevel = staleRodLevel(player, view.level());
        if (staleLevel == Integer.MAX_VALUE) {
            return false;
        }
        oldLevel = Math.max(1, Math.min(oldLevel, staleLevel));
        refreshCustomRod(player);
        if (announce) {
            plugin.messages().send(player, "rod-upgraded", Map.of(
                    "old", Integer.toString(oldLevel),
                    "level", Integer.toString(view.level()),
                    "xp", Long.toString(view.xp())
            ));
        }
        plugin.sounds().play(player, UiSound.OUTSTANDING);
        return true;
    }

    @Override
    public boolean setCustomName(Player player, String name) {
        if (!applyAnvilName(player, name)) {
            return false;
        }
        String value = name == null ? "" : name.trim();
        refreshCustomRodPreservingLevel(player);
        if (value.isEmpty()) {
            plugin.messages().send(player, "rod-name-reset", Map.of());
        } else {
            plugin.messages().send(player, "rod-name-set", Map.of("name", value));
        }
        plugin.sounds().play(player, UiSound.SUCCESS);
        return true;
    }

    /**
     * Applies a name from the anvil path without re-rendering the item (the
     * anvil result is already the item the player is about to take). The same
     * access, level, permission and safe-name policy as the command/API path
     * is enforced here.
     */
    public boolean applyAnvilName(Player player, String name) {
        if (!hasRodAccess(player)) {
            plugin.messages().send(player, "rod-nofish-denied", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        int level = getRodLevel(player);
        if (!hasFeature(player, "name")) {
            plugin.messages().send(player, "rod-feature-permission", Map.of("feature", "custom name"));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (level < plugin.config().rodNameLevel()) {
            plugin.messages().send(player, "rod-name-locked", Map.of(
                    "level", Integer.toString(plugin.config().rodNameLevel())));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        String value = name == null ? "" : name.trim();
        if (!value.isEmpty()) {
            String error = validateCustomName(value);
            if (error != null) {
                plugin.messages().send(player, error, Map.of());
                plugin.sounds().play(player, UiSound.ERROR);
                return false;
            }
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        stats.setRodName(value);
        plugin.stats().markDirty();
        return true;
    }

    @Override
    public boolean setCustomLore(Player player, String lore) {
        if (!hasRodAccess(player)) {
            plugin.messages().send(player, "rod-nofish-denied", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        int level = getRodLevel(player);
        if (!hasFeature(player, "lore")) {
            plugin.messages().send(player, "rod-feature-permission", Map.of("feature", "custom lore"));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (level < plugin.config().rodLoreLevel()) {
            plugin.messages().send(player, "rod-lore-locked", Map.of(
                    "level", Integer.toString(plugin.config().rodLoreLevel())));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        String value = lore == null ? "" : lore.trim();
        if (!value.isEmpty() && !LORE_PATTERN.matcher(value).matches()) {
            plugin.messages().send(player, "rod-lore-invalid", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        stats.setRodLore(value);
        plugin.stats().markDirty();
        refreshCustomRodPreservingLevel(player);
        if (value.isEmpty()) {
            plugin.messages().send(player, "rod-lore-reset", Map.of());
        } else {
            plugin.messages().send(player, "rod-lore-set", Map.of("lore", value));
        }
        plugin.sounds().play(player, UiSound.SUCCESS);
        return true;
    }

    @Override
    public boolean addRodEnchant(Player player, String enchant) {
        if (!hasRodAccess(player)) {
            plugin.messages().send(player, "rod-nofish-denied", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        String type = enchant == null ? "" : enchant.toLowerCase(Locale.ROOT);
        boolean multi = type.equals("multi") || type.equals("multi-hook")
                || type.equals("multihook");
        if (!type.equals("lure") && !type.equals("luck") && !type.equals("weight") && !multi) {
            plugin.messages().send(player, "rod-enchant-invalid", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (!hasFeature(player, "enchant")) {
            plugin.messages().send(player, "rod-feature-permission", Map.of("feature", "enchant points"));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        // A command can arrive between periodic sweeps; refund an over-spent
        // rod before this checks whether any points are left.
        repairExcessEnchants(player);
        int level = getRodLevel(player);
        int points = enchantPointsFor(level, stats.prestige());
        if (points <= 0) {
            plugin.messages().send(player, "rod-enchant-locked", Map.of(
                    "level", Integer.toString(plugin.config().rodEnchantPointEvery())));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        int used = stats.lureLevel() + stats.luckLevel() + stats.weightLevel()
                + stats.multiHookLevel();
        if (used >= points) {
            plugin.messages().send(player, "rod-enchant-no-points", Map.of(
                    "points", Integer.toString(points)));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        int maxEnchant = maxEnchantLevel(stats.prestige());
        if (multi) {
            if (!multiHookUnlocked(stats.prestige())) {
                plugin.messages().send(player, "multi-hook-locked", Map.of());
                plugin.sounds().play(player, UiSound.ERROR);
                return false;
            }
            int maxMulti = multiHookMaxLevel(stats.prestige());
            if (stats.multiHookLevel() >= maxMulti) {
                plugin.messages().send(player, "rod-enchant-maxed", Map.of(
                        "enchant", "Multi-Hook", "max", Integer.toString(maxMulti)));
                plugin.sounds().play(player, UiSound.ERROR);
                return false;
            }
            stats.setMultiHookLevel(stats.multiHookLevel() + 1);
        } else if (type.equals("lure")) {
            if (stats.lureLevel() >= maxEnchant) {
                plugin.messages().send(player, "rod-enchant-maxed", Map.of(
                        "enchant", "Lure", "max", Integer.toString(maxEnchant)));
                plugin.sounds().play(player, UiSound.ERROR);
                return false;
            }
            stats.setLureLevel(stats.lureLevel() + 1);
        } else if (type.equals("luck")) {
            if (stats.luckLevel() >= maxEnchant) {
                plugin.messages().send(player, "rod-enchant-maxed", Map.of(
                        "enchant", "Luck of the Sea", "max", Integer.toString(maxEnchant)));
                plugin.sounds().play(player, UiSound.ERROR);
                return false;
            }
            stats.setLuckLevel(stats.luckLevel() + 1);
        } else {
            if (stats.weightLevel() >= maxEnchant) {
                plugin.messages().send(player, "rod-enchant-maxed", Map.of(
                        "enchant", "Weight", "max", Integer.toString(maxEnchant)));
                plugin.sounds().play(player, UiSound.ERROR);
                return false;
            }
            stats.setWeightLevel(stats.weightLevel() + 1);
        }
        plugin.stats().markDirty();
        refreshCustomRodPreservingLevel(player);
        String enchantName = multi ? "Multi-Hook" : switch (type) {
            case "lure" -> "Lure";
            case "luck" -> "Luck of the Sea";
            default -> "Weight";
        };
        int newLevel = multi ? stats.multiHookLevel() : switch (type) {
            case "lure" -> stats.lureLevel();
            case "luck" -> stats.luckLevel();
            default -> stats.weightLevel();
        };
        plugin.messages().send(player, "rod-enchant-added", Map.of(
                "enchant", enchantName,
                "level", Integer.toString(newLevel)
        ));
        plugin.sounds().play(player, UiSound.SUCCESS);
        return true;
    }

    @Override
    public String featurePermission(String feature) {
        return switch (feature == null ? "" : feature.toLowerCase(Locale.ROOT)) {
            case "name" -> NAME_PERMISSION;
            case "lore" -> LORE_PERMISSION;
            case "enchant" -> ENCHANT_PERMISSION;
            default -> throw new IllegalArgumentException("unknown rod feature: " + feature);
        };
    }

    @Override
    public boolean isInternalXpEnabled() {
        return plugin.config().rodsInternalXp();
    }

    /**
     * Custom rods follow the same restrictive node as fishing itself, so a
     * blocked player can neither receive a rod nor use the one they own.
     */
    @Override
    public boolean hasRodAccess(Player player) {
        return !Perms.fishingBlocked(player);
    }

    public boolean hasFeature(Player player, String feature) {
        return player.hasPermission(featurePermission(feature));
    }

    public CustomRodView view(Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return view(stats, levelForXp(stats.xp(), stats.prestige()));
    }

    /**
     * The canonical view for one stats record at the given displayed level.
     * Points always come from the stored XP level, which is the pool
     * {@link #addRodEnchant(Player, String)} spends, even when the displayed
     * item level is owned by an external plugin.
     */
    private CustomRodView view(PlayerStats stats, int level) {
        return new CustomRodView(
                stats.uuid(),
                stats.xp(),
                level,
                maxLevel(),
                xpForLevel(Math.min(maxLevel(), level + 1), stats.prestige()),
                stats.rodName(),
                stats.rodLore(),
                stats.lureLevel(),
                stats.luckLevel(),
                stats.weightLevel(),
                enchantPointsFor(levelForXp(stats.xp(), stats.prestige()), stats.prestige()),
                stats.lureLevel() + stats.luckLevel() + stats.weightLevel()
                        + stats.multiHookLevel(),
                stats.prestige()
        );
    }

    /**
     * The gap to the next level starts at {@code rods.xp-per-level} and grows
     * by {@code rods.xp-step-per-level} per level, so the XP needed for level
     * L is the sum of 250, 325, 400, ... up to L - 1.
     */
    public int levelForXp(long xp) {
        return levelForXp(xp, 0);
    }

    /** Level for stored XP when the player has completed the given prestiges. */
    public int levelForXp(long xp, int prestige) {
        if (prestige <= 0) {
            return levelForXpBase(xp);
        }
        long value = Math.max(0, xp);
        int max = maxLevel();
        if (value >= xpForLevel(max, prestige)) {
            return max;
        }
        // The prestige track is the base curve scaled by one factor, so
        // dividing by it gives the base level; the exact thresholds settle
        // the rounding at a level boundary.
        int level = levelForXpBase(Math.round(value / prestigeLevelMultiplier(prestige)));
        while (level < max && xpForLevel(level + 1, prestige) <= value) {
            level++;
        }
        while (level > 1 && xpForLevel(level, prestige) > value) {
            level--;
        }
        return level;
    }

    private int levelForXpBase(long xp) {
        long perLevel = Math.max(1, plugin.config().rodXpPerLevel());
        long step = Math.max(0, plugin.config().rodXpStepPerLevel());
        long value = Math.max(0, xp);
        int max = maxLevel();
        if (value >= xpForLevel(max)) {
            return max;
        }
        double levels;
        if (step == 0) {
            levels = (double) value / perLevel;
        } else {
            double half = step / 2.0;
            levels = (Math.sqrt((perLevel - half) * (perLevel - half) + 2.0 * step * value)
                    - (perLevel - half)) / step;
        }
        int level = 1 + (int) Math.max(0, Math.min(max, Math.floor(levels)));
        // The curve is quadratic, so the closed form can land one level off;
        // settle it against the exact thresholds instead of trusting rounding.
        while (level < max && xpForLevel(level + 1) <= value) {
            level++;
        }
        while (level > 1 && xpForLevel(level) > value) {
            level--;
        }
        return level;
    }

    public long xpForLevel(int level) {
        return baseXpForLevel(level);
    }

    /**
     * XP threshold for a level when the player has completed the given
     * prestiges. A prestige raises every gap by {@code rods.prestige-xp-step},
     * so the same level takes longer on every run.
     */
    public long xpForLevel(int level, int prestige) {
        long base = baseXpForLevel(level);
        if (prestige <= 0 || base <= 0) {
            return base;
        }
        return Math.round(base * prestigeLevelMultiplier(prestige));
    }

    private long baseXpForLevel(int level) {
        if (level <= 1) {
            return 0;
        }
        long levels = Math.min(maxLevel(), level) - 1L;
        long perLevel = Math.max(1, plugin.config().rodXpPerLevel());
        long step = Math.max(0, plugin.config().rodXpStepPerLevel());
        return levels * perLevel + step * levels * (levels - 1L) / 2L;
    }

    /** XP still needed for the next level from the start of the given level. */
    public long xpForNextLevel(int level) {
        return xpForNextLevel(level, 0);
    }

    public long xpForNextLevel(int level, int prestige) {
        int start = Math.max(1, level);
        return xpForLevel(Math.min(maxLevel(), start + 1), prestige)
                - xpForLevel(start, prestige);
    }

    /** Extra XP fraction every level needs at this prestige. */
    public double prestigeLevelMultiplier(int prestige) {
        return 1.0 + Math.max(0, prestige) * plugin.config().rodPrestigeXpStep();
    }

    /** Extra catch XP fraction this prestige grants. */
    public double prestigeXpMultiplier(int prestige) {
        return 1.0 + Math.max(0, prestige) * plugin.config().rodPrestigeXpBonus();
    }

    /** Applies the prestige catch bonus to an XP amount. */
    public long withPrestigeBonus(long xp, int prestige) {
        if (xp <= 0) {
            return 0;
        }
        if (prestige <= 0) {
            return xp;
        }
        return Math.max(1, Math.round(xp * prestigeXpMultiplier(prestige)));
    }

    public int maxPrestige() {
        return Math.max(0, plugin.config().rodMaxPrestige());
    }

    /**
     * Bonus enchant points from completed prestiges, capped by the effective
     * enchant total for that prestige. The points are available immediately
     * after a prestige and stay in the pool for the rest of the run.
     */
    public int prestigeEnchantPointBonus(int prestige) {
        long bonus = (long) Math.max(0, prestige) * plugin.config().rodPrestigeEnchantPoints();
        return (int) Math.min(maxEnchantPoints(prestige), bonus);
    }

    /** What the next prestige would add to a rod's enchant pool. */
    public record PrestigeEnchantGain(int points, int maxEnchantLevel, boolean raisesCap) {
        public boolean grantsAnything() {
            return points > 0 || raisesCap;
        }
    }

    /**
     * The enchant reward the next prestige would grant a rod at the given
     * prestige. Returns no reward when prestige is off or already maxed, and
     * accounts for the storage cap and the point cap so UI hints never promise
     * a bonus that cannot be applied.
     */
    public PrestigeEnchantGain nextPrestigeEnchantGain(int prestige) {
        int safe = Math.max(0, prestige);
        int currentCap = maxEnchantLevel(safe);
        if (safe >= maxPrestige()) {
            return new PrestigeEnchantGain(0, currentCap, false);
        }
        int points = Math.max(0, prestigeEnchantPointBonus(safe + 1) - prestigeEnchantPointBonus(safe));
        int nextCap = maxEnchantLevel(safe + 1);
        return new PrestigeEnchantGain(points, nextCap, nextCap > currentCap);
    }

    /** Star display for a prestige count, capped so the tooltip stays short. */
    public String prestigeStars(int prestige) {
        return "★".repeat(Math.max(0, Math.min(10, prestige)));
    }

    public int maxLevel() {
        return Math.max(1, plugin.config().rodMaxLevel());
    }

    /** Rod level that unlocks abyssal bait (tiers 11-15). */
    public int abyssalUnlockLevel() {
        return Math.max(1, plugin.config().rodAbyssalUnlockLevel());
    }

    /** True when the configured level track reaches the abyssal unlock level. */
    public boolean abyssalAvailable() {
        return abyssalUnlockLevel() <= maxLevel();
    }

    /**
     * Tells a player who just reached the abyssal unlock level that deep-sea
     * bait is now available. Crossing the level in one jump still counts.
     */
    private void announceAbyssalUnlock(Player player, int oldLevel, int newLevel) {
        int unlock = abyssalUnlockLevel();
        if (!abyssalAvailable() || newLevel <= oldLevel) {
            return;
        }
        if (oldLevel < unlock && newLevel >= unlock) {
            plugin.messages().send(player, "abyssal-unlocked", Map.of(
                    "level", Integer.toString(unlock)
            ));
            plugin.sounds().play(player, UiSound.RECORD);
        }
    }

    /** The next level that unlocks something, or null at the level cap. */
    public record Unlock(int level, String label) {
    }

    public Unlock nextUnlock(int level) {
        return nextUnlock(level, 0);
    }

    /** The next level that unlocks something for a rod at the given prestige. */
    public Unlock nextUnlock(int level, int prestige) {
        int max = maxLevel();
        if (level >= max) {
            return null;
        }
        int target = Integer.MAX_VALUE;
        String label = "";
        int lore = Math.min(max, plugin.config().rodLoreLevel());
        if (level < lore && lore < target) {
            target = lore;
            label = "custom lore";
        }
        int name = Math.min(max, plugin.config().rodNameLevel());
        if (level < name && name < target) {
            target = name;
            label = "custom name";
        }
        int points = enchantPointsFor(level, prestige);
        for (int next = level + 1; next <= max; next++) {
            if (enchantPointsFor(next, prestige) > points) {
                if (next < target) {
                    target = next;
                    label = "enchant point";
                }
                break;
            }
        }
        int abyssal = abyssalUnlockLevel();
        if (level < abyssal && abyssal <= max && abyssal < target) {
            target = abyssal;
            label = "abyssal bait";
        }
        int rankLevel = RodRank.nextLevel(level, max);
        if (rankLevel > 0 && rankLevel <= target) {
            // A rank is the named milestone; when it shares a level with an
            // enchant point, show the rank rather than the ordinary point.
            target = rankLevel;
            label = RodRank.forLevel(rankLevel, max).displayName() + " rank";
        }
        return target == Integer.MAX_VALUE ? null : new Unlock(target, label);
    }

    @Override
    public int getMaxRodLevel() {
        return maxLevel();
    }

    /**
     * One point per configured level interval, starting at that level: with
     * the default of 2 the rod earns a point at levels 2, 4, 6 and so on.
     */
    public int enchantPointsFor(int level) {
        return enchantPointsFor(level, 0);
    }

    /**
     * The point pool for a level on the given prestige run. Every prestige
     * adds its bonus points to the pool, and the whole pool is capped by the
     * effective enchant cap. The bonus does not require a level, so a player
     * gets it as soon as the prestige resets the run.
     */
    public int enchantPointsFor(int level, int prestige) {
        int every = Math.max(1, plugin.config().rodEnchantPointEvery());
        int base = Math.max(0, level) / every;
        long pool = (long) base + prestigeEnchantPointBonus(prestige);
        return (int) Math.min(maxEnchantPoints(prestige), pool);
    }

    /**
     * Clears Lure, Luck of the Sea, Weight and Multi-Hook when the rod spent more points
     * than the player's XP level and prestiges pay for, or when one enchant
     * is above the current per-enchant cap. The rod's whole point pool is
     * left available so the player can choose a valid combination again.
     *
     * <p>This happens after the one-time XP curve cut, after an API call that
     * lowers XP, or after a config change lowers the pool or cap. A rod within
     * its budget is left untouched. The stored XP is used even when
     * {@code rods.internal-xp: false}, because the API's external progression
     * drives that same stored XP and {@code addRodEnchant} spends from it.</p>
     */
    public EnchantRefund repairExcessEnchants(PlayerStats stats) {
        if (stats == null) {
            return new EnchantRefund(0, 0, 0, false);
        }
        int level = levelForXp(stats.xp(), stats.prestige());
        int allowed = enchantPointsFor(level, stats.prestige());
        int maxPerEnchant = maxEnchantLevel(stats.prestige());
        int spent = stats.lureLevel() + stats.luckLevel() + stats.weightLevel()
                + stats.multiHookLevel();
        int multiMax = multiHookMaxLevel(stats.prestige());
        boolean overPerEnchant = stats.lureLevel() > maxPerEnchant
                || stats.luckLevel() > maxPerEnchant
                || stats.weightLevel() > maxPerEnchant
                || stats.multiHookLevel() > multiMax;
        if (spent <= allowed && !overPerEnchant) {
            return new EnchantRefund(level, spent, allowed, false);
        }
        stats.setLureLevel(0);
        stats.setLuckLevel(0);
        stats.setWeightLevel(0);
        stats.setMultiHookLevel(0);
        plugin.stats().markDirty();
        plugin.getLogger().info("Reset rod enchants for " + stats.name() + " (" + stats.uuid()
                + "): " + spent + " point(s) were spent but level " + level + " at prestige "
                + stats.prestige() + " allows " + allowed + " point(s), max " + maxPerEnchant
                + " per enchant; all " + allowed + " point(s) are available again");
        return new EnchantRefund(level, spent, allowed, true);
    }

    /**
     * Repairs an online player's over-budget enchantments, re-renders the rod
     * so the stale Lure, Luck, Weight and Multi-Hook disappear, and tells the player how
     * many points their level actually gives them back.
     */
    public EnchantRefund repairExcessEnchants(Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        EnchantRefund refund = repairExcessEnchants(stats);
        if (!refund.repaired()) {
            return refund;
        }
        refreshCustomRodPreservingLevel(player);
        plugin.messages().send(player, "rod-enchant-refunded", Map.of(
                "used", Integer.toString(refund.spent()),
                "points", Integer.toString(refund.allowed()),
                "level", Integer.toString(refund.level()),
                "max", Integer.toString(maxEnchantLevel(stats.prestige()))
        ));
        return refund;
    }

    /** Base highest Lure or Luck of the Sea level before prestige bonuses. */
    public int maxEnchantLevel() {
        return maxEnchantLevel(0);
    }

    /**
     * Highest Lure, Luck of the Sea, Weight or Multi-Hook level a rod at the
     * given prestige can reach. Each prestige raises the configured base cap by
     * {@code rods.prestige-enchant-level}, up to the storage ceiling.
     */
    public int maxEnchantLevel(int prestige) {
        int base = Math.max(1, plugin.config().rodMaxEnchantLevel());
        long bonus = (long) Math.max(0, prestige) * plugin.config().rodPrestigeEnchantLevel();
        long effective = Math.min(PlayerStats.MAX_ENCHANT_LEVEL, base + bonus);
        return (int) Math.max(1, effective);
    }

    /** Points needed to raise every unlocked fishing enchantment to its cap. */
    public int maxEnchantPoints() {
        return maxEnchantPoints(0);
    }

    /** Points needed to raise every unlocked enchantment to the cap at this prestige. */
    public int maxEnchantPoints(int prestige) {
        return enchantCount(prestige) * maxEnchantLevel(prestige);
    }

    /** Three enchants before the first prestige, four after Multi-Hook unlocks. */
    public int enchantCount(int prestige) {
        return multiHookUnlocked(prestige) ? 4 : 3;
    }

    /** Multi-Hook is the fourth enchant and unlocks after the first prestige. */
    public boolean multiHookUnlocked(int prestige) {
        return prestige >= 1 && plugin.config().rodMultiHookMaxLevel() > 0;
    }

    /** Effective Multi-Hook cap: its own maximum, limited by the enchant cap. */
    public int multiHookMaxLevel(int prestige) {
        if (!multiHookUnlocked(prestige)) {
            return 0;
        }
        return Math.min(plugin.config().rodMultiHookMaxLevel(), maxEnchantLevel(prestige));
    }

    /** Chance for a second fish at one Multi-Hook level. */
    public double multiHookChance(int level) {
        return Math.min(1.0, Math.max(0, level) * plugin.config().rodMultiHookChancePerLevel());
    }

    public double multiHookChance(PlayerStats stats) {
        return stats == null ? 0 : multiHookChance(stats.multiHookLevel());
    }

    /** Rolls the Multi-Hook chance for one fish catch. */
    public boolean multiHookProc(PlayerStats stats) {
        double chance = multiHookChance(stats);
        return chance > 0 && ThreadLocalRandom.current().nextDouble() < chance;
    }

    public long xpFor(Catch caught) {
        return xpFor(caught, 0);
    }

    /**
     * Lowest XP one fish catch pays. Luck of the Sea raises this floor
     * linearly, and the floor is not multiplied by streak or prestige, so
     * normal catch XP still grows faster and high levels keep taking longer.
     */
    public long minimumCatchXp(int luckLevel) {
        double base = Math.max(0, plugin.config().rodMinCatchXp());
        double perLevel = Math.max(0, plugin.config().rodLuckMinXpPerLevel());
        double floor = base + Math.max(0, luckLevel) * perLevel;
        return Math.max(1L, Math.round(floor));
    }

    /**
     * XP one catch really pays, after {@code rods.catch-xp-multiplier}. The
     * multiplier is the slow lever: the curve below stays readable, while a
     * value below 1 makes every level take proportionally more catches.
     */
    public long catchXp(Catch caught, int streakSteps) {
        long base = xpFor(caught, streakSteps);
        return Math.max(1, Math.round(base * plugin.config().rodCatchXpMultiplier()));
    }

    /**
     * Final XP one catch pays with the prestige bonus and the Luck of the Sea
     * minimum floor applied. Only normal catch XP takes the prestige bonus;
     * the floor scales slower than the catch XP gain.
     */
    public long catchXp(Catch caught, int streakSteps, int luckLevel, int prestige) {
        long paid = withPrestigeBonus(catchXp(caught, streakSteps), prestige);
        return Math.max(paid, minimumCatchXp(luckLevel));
    }

    /**
     * XP for one catch. The species tier multiplier makes bait a leveling
     * upgrade instead of a side grade: a tier-10 catch is 2.8x a tier-1 catch
     * at the default 0.2 bonus. The streak multiplier is the other lever, so a
     * clean run is worth keeping even after the base fish is ordinary.
     */
    public long xpFor(Catch caught, int streakSteps) {
        // Weight XP is logarithmic: without the curve a 150-tonne whale would
        // grant hundreds of thousands of XP and jump the rod straight to max.
        double weightXp = plugin.config().rodXpPerKg()
                * Math.log10(1.0 + Math.max(0, caught.weightKg())) * 10.0;
        double amount = caught.species().baseXp() + weightXp;
        amount *= 1.0 + plugin.config().rodTierXpBonus()
                * Math.max(0, caught.species().tier() - 1);
        double quality = 1.0 + (caught.spotQuality() / 100.0) * plugin.config().rodXpQualityBonus();
        amount *= quality;
        if (caught.catchTier() == CatchTier.GREAT) {
            amount *= 1.5;
        } else if (caught.catchTier() == CatchTier.OUTSTANDING) {
            amount *= 2.5;
        }
        int steps = Math.max(0, Math.min(streakSteps, plugin.config().streakMaxSteps()));
        amount *= 1.0 + plugin.config().streakXpBonus() * steps;
        return Math.max(1, Math.round(amount));
    }

    /**
     * Awards one catch. {@code luckLevel} comes from the active custom rod, or
     * 0 for a normal rod, so stored custom-rod Luck never leaks to a normal
     * fishing rod.
     */
    public CatchReward awardCatch(Player player, Catch caught, int luckLevel) {
        cancelCompactLevelTask(player);
        int level = getRodLevel(player);
        if (!plugin.config().rodsInternalXp()) {
            return new CatchReward(0, level, level, false);
        }
        // StatsManager.record ran first, so the current streak already counts
        // this catch; the multiplier is earned by the catch that continues it.
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int streak = stats.currentStreak();
        long paid = catchXp(caught, streak, luckLevel, stats.prestige());
        XpAward award = applyXp(player, paid);
        return new CatchReward(award.gained(), award.oldLevel(), award.newLevel(), award.rodUpgraded());
    }

    /**
     * Called by the fishing listener after the catch line is visible. This keeps
     * the level-up feedback after the fish, including the compact two-line flow.
     */
    public void notifyCatchReward(Player player, CatchReward reward) {
        notifyCatchReward(player, reward, false);
    }

    /**
     * @param titleShown true when the catch already showed a title, in which
     *                   case the rank-up title is skipped so one catch never
     *                   stacks two titles. The rank chat line and coins still
     *                   happen.
     */
    public void notifyCatchReward(Player player, CatchReward reward, boolean titleShown) {
        if (plugin.config().compactCatches()) {
            if (reward.levelUp()) {
                pendingCompactLevels.merge(player.getUniqueId(), reward.newLevel(), Math::max);
                plugin.sounds().play(player, UiSound.SUCCESS);
            }
            // Render first: the first unsupported boss-bar call flips
            // isAvailable(), and the action-bar fallback has to see that.
            plugin.progressionBars().update(player);
            Integer pendingLevel = pendingCompactLevels.remove(player.getUniqueId());
            if (pendingLevel != null
                    && (!plugin.config().bossBarEnabled() || !plugin.progressionBars().isAvailable())) {
                scheduleCompactLevelUp(player, pendingLevel);
            }
            if (reward.levelUp()) {
                announceAbyssalUnlock(player, reward.oldLevel(), reward.newLevel());
                handleRankUp(player, reward.oldLevel(), reward.newLevel(),
                        rankUpTitleAllowed(titleShown));
                plugin.progressionBars().levelUp(player, reward.oldLevel(), reward.newLevel());
            }
            return;
        }
        notifyAward(player, reward.oldLevel(), reward.newLevel(),
                getFishingXp(player), reward.rodUpgraded(), rankUpTitleAllowed(titleShown));
    }

    /** The rank title is available only when the catch did not already use one. */
    static boolean rankUpTitleAllowed(boolean catchTitleShown) {
        return !catchTitleShown;
    }

    public CustomRodItemFactory items() {
        return items;
    }

    /** Coins needed to buy the next rod level outright with junk money. */
    public long levelCost(int level) {
        int target = Math.max(1, level);
        return plugin.config().rodLevelCostBase()
                + plugin.config().rodLevelCostPerLevel() * (target - 1L);
    }

    @Override
    public long getNextRodLevelCost(Player player) {
        int level = getRodLevel(player);
        return level >= maxLevel() ? 0 : levelCost(level);
    }

    /** Outcome of taking coins for one rod level. */
    public record LevelCharge(boolean bought, long cost, long balance, int level) {
    }

    /**
     * Takes the coins for one level. The XP is applied by the caller so the
     * event pipeline still runs; if that pipeline vetoes the level, the caller
     * puts the coins back with {@link #refundLevel}.
     */
    public LevelCharge chargeLevel(PlayerStats stats, int level) {
        if (stats == null) {
            return new LevelCharge(false, 0, 0, level);
        }
        if (level >= maxLevel()) {
            return new LevelCharge(false, 0, stats.coins(), level);
        }
        long cost = levelCost(level);
        if (!stats.spendCoins(cost)) {
            return new LevelCharge(false, cost, stats.coins(), level);
        }
        plugin.stats().markDirty();
        return new LevelCharge(true, cost, stats.coins(), level);
    }

    /** Returns coins taken by {@link #chargeLevel} when the level was not granted. */
    public void refundLevel(PlayerStats stats, long cost) {
        if (stats == null || cost <= 0) {
            return;
        }
        stats.addCoins(cost);
        plugin.stats().markDirty();
    }

    /**
     * Buys one rod level with junk coins. The level is granted as regular XP so
     * the XP event, the level-up announcement and the item refresh all use the
     * same path as a catch.
     */
    @Override
    public boolean buyRodLevel(Player player) {
        if (!hasRodAccess(player)) {
            plugin.messages().send(player, "rod-nofish-denied", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (!hasCustomRod(player)) {
            plugin.messages().send(player, "rod-info-not-owned", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        int level = getRodLevel(player);
        if (level >= maxLevel()) {
            plugin.messages().send(player, "rod-buy-max", Map.of(
                    "level", Integer.toString(level),
                    "max", Integer.toString(maxLevel())));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        LevelCharge charge = chargeLevel(stats, level);
        if (!charge.bought()) {
            plugin.messages().send(player, "rod-buy-no-coins", Map.of(
                    "cost", Fmt.coins(charge.cost()),
                    "balance", Fmt.coins(stats.coins())));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        XpAward award = applyXp(player, Math.max(1, xpForNextLevel(level, stats.prestige())));
        if (!award.levelUp()) {
            // A listener cancelled the XP event or reduced it below a level.
            // Roll back both sides so a blocked purchase costs nothing.
            refundLevel(stats, charge.cost());
            if (award.gained() > 0) {
                stats.setXp(Math.max(0, stats.xp() - award.gained()));
                plugin.stats().markDirty();
                refreshCustomRodPreservingLevel(player);
            }
            plugin.messages().send(player, "rod-buy-cancelled", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        notifyLevelAward(player, award);
        plugin.messages().send(player, "rod-buy-done", Map.of(
                "cost", Fmt.coins(charge.cost()),
                "level", Integer.toString(award.newLevel()),
                "balance", Fmt.coins(stats.coins())));
        plugin.sounds().play(player, UiSound.OUTSTANDING);
        plugin.achievements().check(player);
        return award.levelUp();
    }

    /** Bait level that gates the fish tiers this player can hook. */
    public int baitLevel(Player player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName()).baitLevel();
    }

    @Override
    public int getBaitLevel(Player player) {
        return plugin.stats().baitLevel(player.getUniqueId());
    }

    @Override
    public int getBaitLevel(UUID playerId) {
        return plugin.stats().baitLevel(playerId);
    }

    /** Coins needed for the next bait level, or 0 at the maximum. */
    public long baitUpgradeCost(int level) {
        return Bait.upgradeCost(level);
    }

    @Override
    public long getBaitUpgradeCost(Player player) {
        return Bait.upgradeCost(getBaitLevel(player));
    }

    /**
     * Spends junk coins on the next bait level. Each level unlocks two more
     * fish tiers, up to tier 15. Bait levels 6-8 need the rod to reach
     * {@code rods.abyssal-unlock-level}.
     */
    @Override
    public boolean upgradeBait(Player player) {
        if (!hasRodAccess(player)) {
            plugin.messages().send(player, "rod-nofish-denied", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int level = stats.baitLevel();
        if (level >= Bait.MAX_LEVEL) {
            plugin.messages().send(player, "bait-maxed", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (Bait.needsAbyssalUnlock(level) && getRodLevel(player) < abyssalUnlockLevel()) {
            plugin.messages().send(player, "bait-abyssal-locked", Map.of(
                    "level", Integer.toString(abyssalUnlockLevel()),
                    "current", Integer.toString(getRodLevel(player))
            ));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        long cost = Bait.upgradeCost(level);
        if (!stats.spendCoins(cost)) {
            plugin.messages().send(player, "bait-no-coins", Map.of(
                    "cost", Fmt.coins(cost),
                    "balance", Fmt.coins(stats.coins())));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        stats.setBaitLevel(level + 1);
        plugin.stats().markDirty();
        plugin.messages().send(player, "bait-upgraded", Map.of(
                "level", Integer.toString(level + 1),
                "tier", Integer.toString(Bait.maxFishTier(level + 1))));
        plugin.sounds().play(player, UiSound.SUCCESS);
        plugin.achievements().check(player);
        return true;
    }

    @Override
    public long getCoins(Player player) {
        return plugin.stats().coins(player.getUniqueId());
    }

    @Override
    public long getCoins(UUID playerId) {
        return plugin.stats().coins(playerId);
    }

    @Override
    public long addCoins(Player player, long amount) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        stats.addCoins(amount);
        plugin.stats().markDirty();
        return stats.coins();
    }

    @Override
    public boolean spendCoins(Player player, long amount) {
        if (amount < 0) {
            return false;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        boolean spent = stats.spendCoins(amount);
        if (spent) {
            plugin.stats().markDirty();
        }
        return spent;
    }

    /**
     * A normal fishing rod is always usable. A custom rod is only usable by
     * its owner, and only while openfish.nofish does not block the player.
     */
    @Override
    public boolean canUseRod(Player player, ItemStack stack) {
        if (!items.isCustomRod(stack)) {
            return true;
        }
        return player.getUniqueId().equals(items.owner(stack)) && hasRodAccess(player);
    }

    public String validateCustomName(String value) {
        if (!NAME_PATTERN.matcher(value).matches()) {
            return "rod-name-invalid";
        }
        String lower = value.toLowerCase(Locale.ROOT);
        String compact = lower.replaceAll("[^a-z0-9]", "")
                .replace('0', 'o')
                .replace('1', 'i')
                .replace('3', 'e')
                .replace('4', 'a')
                .replace('5', 's')
                .replace('7', 't');
        for (String word : EXPENSIVE_WORDS) {
            if (lower.contains(word) || compact.contains(word.replace(" ", ""))) {
                return "rod-name-expensive";
            }
        }
        return null;
    }

}
