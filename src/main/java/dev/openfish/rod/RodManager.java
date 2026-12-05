package dev.openfish.rod;

import dev.openfish.OpenFishPlugin;
import dev.openfish.api.CustomRodView;
import dev.openfish.api.OpenFishApi;
import dev.openfish.api.event.OpenFishRodUpgradeEvent;
import dev.openfish.api.event.OpenFishXpGainEvent;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import dev.openfish.util.Perms;
import dev.openfish.util.UiSound;
import org.bukkit.Bukkit;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public final class RodManager implements OpenFishApi {
    public static final String NAME_PERMISSION = "openfish.rod.name";
    public static final String LORE_PERMISSION = "openfish.rod.lore";
    public static final String ENCHANT_PERMISSION = "openfish.rod.enchant";

    private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9 _-]{1,24}");
    private static final Pattern LORE_PATTERN = Pattern.compile("[A-Za-z0-9 _.,!?'\"()&:+\\-]{1,80}");
    private static final long COMPACT_LEVELUP_DELAY_TICKS = 20L;
    /**
     * Lure III plus Luck of the Sea III costs six points, so more points than
     * that can never be spent.
     */
    private static final int MAX_ENCHANT_POINTS = 6;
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
                + ", " + plugin.config().rodXpPerLevel() + " XP per level");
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
                normalizeCustomRodEnchantments(player);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Could not normalize custom rod for "
                        + player.getName() + ": " + exception.getMessage());
            }
        }
    }

    /**
     * Removes enchantments that did not come from OpenFish while preserving the
     * item's level and display. This is deliberately not a canonical re-render:
     * with {@code rods.auto-upgrade: false}, external progression owns the
     * stored level and the item must not silently follow it.
     */
    public boolean normalizeCustomRodEnchantments(Player player) {
        return normalizeCustomRodEnchantments(player, player.getInventory());
    }

    /**
     * Also used when a container is opened, so a command that wrote an
     * enchantment into a stored custom rod is repaired before it can be used.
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
        boolean changed = false;
        for (ItemStack item : inventory.getContents()) {
            if (!items.isCustomRod(item) || !player.getUniqueId().equals(items.owner(item))) {
                continue;
            }
            if (item.getEnchantments().equals(expected)) {
                continue;
            }
            if (item.getItemMeta() != null) {
                var meta = item.getItemMeta();
                for (Enchantment enchantment : new ArrayList<>(meta.getEnchants().keySet())) {
                    meta.removeEnchant(enchantment);
                }
                expected.forEach((enchantment, level) -> meta.addEnchant(enchantment, level, true));
                item.setItemMeta(meta);
                changed = true;
            }
        }
        return changed;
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
        return levelForXp(plugin.stats().xp(playerId));
    }

    @Override
    public CustomRodView getCustomRod(Player player) {
        return view(player);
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
     * Re-renders names, lore and enchant levels without adopting the stored XP
     * level. This keeps {@code rods.auto-upgrade: false} external progression
     * intact when an admin command changes a cosmetic field.
     */
    private boolean refreshCustomRodPreservingLevel(Player player) {
        CustomRodView view = view(player);
        Inventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        boolean changed = false;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (!items.isCustomRod(item) || !player.getUniqueId().equals(items.owner(item))) {
                continue;
            }
            int itemLevel = items.level(item);
            if (itemLevel <= 0) {
                itemLevel = view.level();
            }
            itemLevel = Math.max(1, Math.min(maxLevel(), itemLevel));
            inventory.setItem(slot, items.create(new CustomRodView(
                    view.owner(), view.xp(), itemLevel, view.maxLevel(),
                    xpForLevel(Math.min(maxLevel(), itemLevel + 1)),
                    view.customName(), view.customLore(), view.lureLevel(), view.luckLevel(),
                    enchantPointsFor(itemLevel), view.enchantPointsUsed())));
            changed = true;
        }
        return changed;
    }

    @Override
    public long addFishingXp(Player player, long amount) {
        XpAward award = applyXp(player, amount);
        notifyLevelAward(player, award);
        return award.newXp();
    }

    private XpAward applyXp(Player player, long amount) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        long current = stats.xp();
        OpenFishXpGainEvent event = new OpenFishXpGainEvent(player, Math.max(0, amount));
        Bukkit.getPluginManager().callEvent(event);
        int currentLevel = levelForXp(current);
        if (event.isCancelled() || event.getAmount() <= 0) {
            return new XpAward(current, current, currentLevel, currentLevel, false);
        }
        int oldLevel = levelForXp(stats.xp());
        int prospectiveLevel = levelForXp(stats.xp() + event.getAmount());
        if (!confirmUpgrade(player, oldLevel, prospectiveLevel)) {
            return new XpAward(current, current, oldLevel, oldLevel, false);
        }
        stats.addXp(event.getAmount());
        plugin.stats().markDirty();
        int newLevel = levelForXp(stats.xp());
        boolean upgraded = newLevel > oldLevel
                && plugin.config().rodsAutoUpgrade()
                && applyRodUpgrade(player, oldLevel, false);
        return new XpAward(current, stats.xp(), oldLevel, newLevel, upgraded);
    }

    private void notifyLevelAward(Player player, XpAward award) {
        notifyAward(player, award.oldLevel(), award.newLevel(), award.newXp(), award.rodUpgraded());
    }

    private void notifyAward(Player player, int oldLevel, int newLevel, long xp, boolean rodUpgraded) {
        if (newLevel <= oldLevel) {
            return;
        }
        announceLevelUp(player, newLevel, xp);
        if (rodUpgraded && !plugin.config().compactCatches()) {
            announceRodUpgrade(player, oldLevel, xp);
        }
    }

    private void announceLevelUp(Player player, int level, long xp) {
        if (plugin.config().compactCatches()) {
            scheduleCompactLevelUp(player, level);
        } else {
            plugin.messages().actionBar(player, "rod-level-up", Map.of(
                    "level", Integer.toString(level),
                    "xp", Long.toString(xp)
            ));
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
        int oldLevel = levelForXp(stats.xp());
        int newLevel = levelForXp(Math.max(0, xp));
        if (!confirmUpgrade(player, oldLevel, newLevel)) {
            return stats.xp();
        }
        stats.setXp(xp);
        plugin.stats().markDirty();
        if (plugin.config().rodsAutoUpgrade()) {
            if (newLevel > oldLevel) {
                applyRodUpgrade(player, oldLevel);
            } else {
                refreshCustomRod(player);
            }
        }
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
        return applyRodUpgrade(player, oldLevel);
    }

    private void rollbackToItemLevel(Player player, int itemLevel) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        long cap = xpForLevel(itemLevel);
        if (stats.xp() > cap) {
            stats.setXp(cap);
            plugin.stats().markDirty();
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
        if (!type.equals("lure") && !type.equals("luck")) {
            plugin.messages().send(player, "rod-enchant-invalid", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (!hasFeature(player, "enchant")) {
            plugin.messages().send(player, "rod-feature-permission", Map.of("feature", "enchant points"));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        int level = getRodLevel(player);
        int points = enchantPointsFor(level);
        if (points <= 0) {
            plugin.messages().send(player, "rod-enchant-locked", Map.of(
                    "level", Integer.toString(plugin.config().rodEnchantPointEvery())));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int used = stats.lureLevel() + stats.luckLevel();
        if (used >= points) {
            plugin.messages().send(player, "rod-enchant-no-points", Map.of(
                    "points", Integer.toString(points)));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (type.equals("lure")) {
            if (stats.lureLevel() >= 3) {
                plugin.messages().send(player, "rod-enchant-maxed", Map.of("enchant", "Lure"));
                plugin.sounds().play(player, UiSound.ERROR);
                return false;
            }
            stats.setLureLevel(stats.lureLevel() + 1);
        } else {
            if (stats.luckLevel() >= 3) {
                plugin.messages().send(player, "rod-enchant-maxed", Map.of("enchant", "Luck of the Sea"));
                plugin.sounds().play(player, UiSound.ERROR);
                return false;
            }
            stats.setLuckLevel(stats.luckLevel() + 1);
        }
        plugin.stats().markDirty();
        refreshCustomRodPreservingLevel(player);
        plugin.messages().send(player, "rod-enchant-added", Map.of(
                "enchant", type.equals("lure") ? "Lure" : "Luck of the Sea",
                "level", Integer.toString(type.equals("lure") ? stats.lureLevel() : stats.luckLevel())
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
        int level = levelForXp(stats.xp());
        return new CustomRodView(
                player.getUniqueId(),
                stats.xp(),
                level,
                maxLevel(),
                xpForLevel(Math.min(maxLevel(), level + 1)),
                stats.rodName(),
                stats.rodLore(),
                stats.lureLevel(),
                stats.luckLevel(),
                enchantPointsFor(level),
                stats.lureLevel() + stats.luckLevel()
        );
    }

    public int levelForXp(long xp) {
        long perLevel = Math.max(1, plugin.config().rodXpPerLevel());
        int level = 1 + (int) Math.min(Integer.MAX_VALUE, Math.max(0, xp) / perLevel);
        return Math.min(maxLevel(), Math.max(1, level));
    }

    public long xpForLevel(int level) {
        if (level <= 1) {
            return 0;
        }
        return (long) (Math.min(maxLevel(), level) - 1) * Math.max(1, plugin.config().rodXpPerLevel());
    }

    public int maxLevel() {
        return Math.max(1, plugin.config().rodMaxLevel());
    }

    /**
     * One point per configured level interval, starting at that level: with
     * the default of 2 the rod earns a point at levels 2, 4, 6 and so on.
     */
    public int enchantPointsFor(int level) {
        int every = Math.max(1, plugin.config().rodEnchantPointEvery());
        return Math.min(MAX_ENCHANT_POINTS, Math.max(0, level) / every);
    }

    public long xpFor(Catch caught) {
        // Weight XP is logarithmic: without the curve a 150-tonne whale would
        // grant hundreds of thousands of XP and jump the rod straight to max.
        double weightXp = plugin.config().rodXpPerKg()
                * Math.log10(1.0 + Math.max(0, caught.weightKg())) * 10.0;
        double amount = caught.species().baseXp() + weightXp;
        double quality = 1.0 + (caught.spotQuality() / 100.0) * plugin.config().rodXpQualityBonus();
        amount *= quality;
        if (caught.catchTier() == CatchTier.GREAT) {
            amount *= 1.5;
        } else if (caught.catchTier() == CatchTier.OUTSTANDING) {
            amount *= 2.5;
        }
        return Math.max(1, Math.round(amount));
    }

    public CatchReward awardCatch(Player player, Catch caught) {
        cancelCompactLevelTask(player);
        int level = getRodLevel(player);
        if (!plugin.config().rodsInternalXp()) {
            return new CatchReward(0, level, level, false);
        }
        XpAward award = applyXp(player, xpFor(caught));
        return new CatchReward(award.gained(), award.oldLevel(), award.newLevel(), award.rodUpgraded());
    }

    /**
     * Called by the fishing listener after the catch line is visible. This keeps
     * the level-up feedback after the fish, including the compact two-line flow.
     */
    public void notifyCatchReward(Player player, CatchReward reward) {
        if (plugin.config().compactCatches()) {
            if (reward.levelUp()) {
                pendingCompactLevels.merge(player.getUniqueId(), reward.newLevel(), Math::max);
                plugin.sounds().play(player, UiSound.SUCCESS);
            }
            Integer pendingLevel = pendingCompactLevels.get(player.getUniqueId());
            if (pendingLevel != null) {
                scheduleCompactLevelUp(player, pendingLevel);
            }
            return;
        }
        notifyAward(player, reward.oldLevel(), reward.newLevel(),
                getFishingXp(player), reward.rodUpgraded());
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
        XpAward award = applyXp(player, Math.max(1, plugin.config().rodXpPerLevel()));
        if (award.gained() <= 0) {
            // A listener cancelled the XP event: put the coins back.
            refundLevel(stats, charge.cost());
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
        return award.levelUp();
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
