package dev.openfish.gui;

import dev.openfish.OpenFishPlugin;
import dev.openfish.beta.BetaScreen;
import dev.openfish.spot.Spot;
import dev.openfish.spot.SpotException;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.UiSound;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Set;

/**
 * The single click/action router shared by the chest menus and the beta
 * in-world panel. Keeping one switch means both front-ends trigger the same
 * manager calls and the same chat prompts.
 */
public final class GuiActions {
    /** How long a spot level or quality chat prompt waits for a reply. */
    private static final long SPOT_INPUT_TIMEOUT_MS = 60_000L;

    private final OpenFishPlugin plugin;
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
    private final Set<UUID> pendingRenames = ConcurrentHashMap.newKeySet();
    private final Map<UUID, SpotInput> pendingSpotInputs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> respecArmed = new ConcurrentHashMap<>();

    public GuiActions(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    /** Shared click cooldown for chest clicks and beta panel regions. */
    public boolean allowed(Player player) {
        long now = System.currentTimeMillis();
        long cooldown = plugin.config().clickCooldownMs();
        long previous = cooldowns.getOrDefault(player.getUniqueId(), 0L);
        if (now - previous < cooldown) {
            return false;
        }
        cooldowns.put(player.getUniqueId(), now);
        return true;
    }

    public void clearPendingInput(Player player) {
        pendingSpotInputs.remove(player.getUniqueId());
    }

    /** Entry point for both inventory items and beta UI regions. */
    public void click(Player player, String action, String arg, ClickKind kind) {
        clearPendingInput(player);
        if (action == null || action.isBlank()) {
            return;
        }
        if (!allowed(player)) {
            return;
        }
        plugin.sounds().play(player, UiSound.CLICK);
        perform(player, action, arg, kind);
    }

    public void perform(Player player, String action, String arg, ClickKind kind) {
        switch (action) {
            case "main-spots" -> plugin.gui().openSpots(player, 1);
            case "main-rod" -> plugin.gui().openRod(player);
            case "main-progression" -> plugin.gui().openProgression(player);
            case "main-outfit" -> plugin.gui().openOutfit(player);
            case "outfit-colors" -> plugin.gui().openOutfitColors(player);
            case "outfit-trims" -> plugin.gui().openOutfitTrims(player);
            case "outfit-materials" -> plugin.gui().openOutfitMaterials(player);
            case "outfit-store" -> plugin.gui().openOutfitStore(player);
            case "outfit-get" -> {
                plugin.outfits().giveOutfit(player);
                plugin.gui().openOutfit(player);
            }
            case "outfit-color" -> {
                plugin.outfits().setColor(player, parse(arg, 0));
                plugin.gui().openOutfitColors(player);
            }
            case "outfit-trim" -> {
                plugin.outfits().setTrim(player, arg);
                plugin.gui().openOutfitTrims(player);
            }
            case "outfit-material" -> {
                plugin.outfits().setMaterial(player, arg);
                plugin.gui().openOutfitMaterials(player);
            }
            case "outfit-buy-trim" -> {
                plugin.outfits().buyTrim(player, arg);
                plugin.gui().openOutfitStore(player);
            }
            case "outfit-buy-material" -> {
                plugin.outfits().buyMaterial(player, arg);
                plugin.gui().openOutfitStore(player);
            }
            case "rod-enchant" -> handleRodEnchant(player, arg);
            case "rod-bait" -> handleBaitUpgrade(player);
            case "rod-rename" -> beginRename(player);
            case "rod-buy-level" -> handleBuyLevel(player);
            case "rod-sell-junk" -> handleSellJunk(player);
            case "main-stats" -> {
                PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
                plugin.gui().openStats(player, stats);
            }
            case "main-top" -> plugin.gui().openTop(player, GuiManager.TopMode.BIGGEST, 1);
            case "main-collection" -> plugin.gui().openCollection(player, parse(arg, 1));
            case "collection-page" -> plugin.gui().openCollection(player, parse(arg, 1));
            case "rod-respec" -> handleRespec(player);
            case "main-achievements" -> plugin.gui().openAchievements(player);
            case "main-quests" -> plugin.gui().openQuests(player);
            case "main-history", "stats-history" -> plugin.gui().openHistory(player, parse(arg, 1));
            case "page-history" -> plugin.gui().openHistory(player, parse(arg, 1));
            case "main-config" -> plugin.gui().openConfig(player, parse(arg, 1));
            case "main-help" -> {
                plugin.gui().closeSurface(player);
                plugin.gui().sendHelp(player);
            }
            case "page-spots" -> plugin.gui().openSpots(player, parse(arg, 1));
            case "spot" -> handleSpotClick(player, kind, arg);
            case "spot-tp" -> handleTeleport(player, arg);
            case "spot-toggle" -> handleToggle(player, arg);
            case "spot-level-down" -> adjustSpot(player, arg, true, -1);
            case "spot-level-up" -> adjustSpot(player, arg, true, 1);
            case "spot-quality-down" -> adjustSpot(player, arg, false, -GuiManager.QUALITY_STEP);
            case "spot-quality-up" -> adjustSpot(player, arg, false, GuiManager.QUALITY_STEP);
            case "spot-set-level" -> beginSpotInput(player, arg, SpotInputKind.LEVEL);
            case "spot-set-quality" -> beginSpotInput(player, arg, SpotInputKind.QUALITY);
            case "spot-delete" -> handleDeleteFromMenu(player, arg);
            case "confirm-delete" -> handleDelete(player, arg);
            case "cancel-delete" -> plugin.gui().openSpot(player, arg);
            case "page-top" -> handleTopPage(player, arg);
            case "top-mode" -> plugin.gui().openTop(player, GuiManager.parseTopMode(arg), 1);
            case "config-page" -> plugin.gui().openConfig(player, parse(arg, 1));
            case "config-copy" -> copyConfig(player, arg);
            case "back" -> handleBack(player, arg);
            case "close" -> plugin.gui().closeSurface(player);
            case "beta-page" -> {
                String raw = String.valueOf(arg);
                int split = raw.indexOf('|');
                String name = split < 0 ? raw : raw.substring(0, split);
                String nextArg = split < 0 ? "" : raw.substring(split + 1);
                BetaScreen screen;
                try {
                    screen = BetaScreen.valueOf(name);
                } catch (IllegalArgumentException exception) {
                    return;
                }
                if (!plugin.betaUi().tryOpen(player, screen, nextArg)) {
                    plugin.gui().openChest(player, screen, nextArg);
                }
            }
            default -> {
            }
        }
    }

    /**
     * Consumes the next chat line for a pending rename or spot value prompt.
     * Returns true when the line was claimed; the caller cancels the chat event.
     */
    public boolean handleChat(Player player, String text) {
        SpotInput pendingSpot = pendingSpotInputs.remove(player.getUniqueId());
        // Let a late reply go through as normal chat instead of silently
        // changing the spot long after the prompt was forgotten.
        SpotInput spotInput = pendingSpot != null
                && System.currentTimeMillis() <= pendingSpot.expiresAt() ? pendingSpot : null;
        boolean rename = spotInput == null && pendingRenames.remove(player.getUniqueId());
        if (spotInput == null && !rename) {
            return false;
        }
        if (spotInput != null) {
            // Inventory and chat state are not thread-safe: apply the spot
            // value on the main thread after this async event is cancelled.
            Bukkit.getScheduler().runTask(plugin, () -> applySpotInput(player, spotInput, text));
            return true;
        }
        // Apply the rename on the main thread, after the async event is cancelled.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (text.equalsIgnoreCase("cancel")) {
                plugin.messages().send(player, "rod-rename-cancelled", Map.of());
            } else {
                String value = text.equalsIgnoreCase("reset") ? "" : text;
                plugin.rods().setCustomName(player, value);
            }
            if (player.isOnline()) {
                plugin.gui().openRod(player);
            }
        });
        return true;
    }

    public void forget(UUID playerId) {
        cooldowns.remove(playerId);
        pendingRenames.remove(playerId);
        pendingSpotInputs.remove(playerId);
        respecArmed.remove(playerId);
    }

    private void handleRodEnchant(Player player, String type) {
        if (plugin.rods().addRodEnchant(player, type)) {
            plugin.gui().openRod(player);
        }
    }

    private void handleBuyLevel(Player player) {
        plugin.rods().buyRodLevel(player);
        plugin.gui().openRod(player);
    }

    private void handleBaitUpgrade(Player player) {
        plugin.rods().upgradeBait(player);
        plugin.gui().openRod(player);
    }

    /**
     * A respec spends coins and clears the whole enchant budget, so it takes a
     * deliberate second click. The window is short enough that a later visit
     * cannot complete a forgotten confirmation.
     */
    private void handleRespec(Player player) {
        long now = System.currentTimeMillis();
        Long armed = respecArmed.remove(player.getUniqueId());
        if (armed == null || now - armed > 5_000L) {
            respecArmed.put(player.getUniqueId(), now);
            plugin.messages().actionBar(player, "rod-respec-confirm", Map.of());
            plugin.sounds().play(player, UiSound.TOGGLE);
            return;
        }
        plugin.rods().respecEnchants(player);
        plugin.gui().openRod(player);
    }

    private void handleSellJunk(Player player) {
        int sold = plugin.fishExpiry().sellAll(player);
        if (sold <= 0) {
            plugin.messages().send(player, "junk-none", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
        }
        plugin.gui().openRod(player);
    }

    /**
     * Inventory screens cannot take typed text, so the rename button closes
     * the menu and the next chat line is consumed by {@link #handleChat}.
     */
    private void beginRename(Player player) {
        if (!plugin.rods().hasRodAccess(player)) {
            plugin.messages().send(player, "rod-nofish-denied", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        if (!plugin.rods().hasFeature(player, "name")) {
            plugin.messages().send(player, "rod-feature-permission", Map.of("feature", "custom name"));
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        int level = plugin.rods().getRodLevel(player);
        if (level < plugin.config().rodNameLevel()) {
            plugin.messages().send(player, "rod-name-locked", Map.of(
                    "level", Integer.toString(plugin.config().rodNameLevel())));
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        pendingSpotInputs.remove(player.getUniqueId());
        pendingRenames.add(player.getUniqueId());
        plugin.gui().closeSurface(player);
        plugin.messages().send(player, "rod-rename-prompt", Map.of());
    }

    private boolean requireAdmin(Player player) {
        if (player.hasPermission("openfish.admin")) {
            return true;
        }
        plugin.messages().send(player, "no-permission", Map.of());
        plugin.sounds().play(player, UiSound.ERROR);
        return false;
    }

    private void adjustSpot(Player player, String id, boolean level, int delta) {
        if (!requireAdmin(player)) {
            return;
        }
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(player, "spot-not-found", Map.of("spot", String.valueOf(id)));
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        try {
            if (level) {
                plugin.spots().adjustLevel(spot, delta);
            } else {
                plugin.spots().adjustQuality(spot, delta);
            }
        } catch (SpotException exception) {
            plugin.messages().send(player, exception.messageKey(), exception.placeholders());
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        plugin.gui().openSpot(player, spot.id());
    }

    private void beginSpotInput(Player player, String id, SpotInputKind kind) {
        if (!requireAdmin(player)) {
            return;
        }
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(player, "spot-not-found", Map.of("spot", String.valueOf(id)));
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        if (plugin.spots().isReadOnly()) {
            plugin.messages().send(player, "storage-readonly", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        pendingRenames.remove(player.getUniqueId());
        pendingSpotInputs.put(player.getUniqueId(),
                new SpotInput(spot.id(), kind, System.currentTimeMillis() + SPOT_INPUT_TIMEOUT_MS));
        plugin.gui().closeSurface(player);
        Map<String, String> placeholders = Map.of(
                "id", spot.id(),
                "max", Integer.toString(Spot.MAX_LEVEL),
                "level", Integer.toString(spot.level()),
                "quality", Integer.toString(spot.quality())
        );
        plugin.messages().send(player, kind == SpotInputKind.LEVEL
                ? "spot-level-prompt" : "spot-quality-prompt", placeholders);
    }

    private void applySpotInput(Player player, SpotInput input, String text) {
        if (!player.isOnline()) {
            return;
        }
        if (!player.hasPermission("openfish.admin")) {
            plugin.messages().send(player, "no-permission", Map.of());
            return;
        }
        Spot spot = plugin.spots().find(input.spotId());
        if (spot == null) {
            plugin.messages().send(player, "spot-not-found", Map.of("spot", input.spotId()));
            plugin.gui().openSpots(player, 1);
            return;
        }
        if (text.equalsIgnoreCase("cancel")) {
            plugin.messages().send(player, "spot-edit-cancelled", Map.of());
        } else {
            Integer value = parseWholeNumber(text);
            if (value == null) {
                plugin.messages().send(player, input.kind() == SpotInputKind.LEVEL
                        ? "spot-level-invalid" : "spot-quality-invalid",
                        Map.of("max", Integer.toString(Spot.MAX_LEVEL)));
            } else {
                try {
                    if (input.kind() == SpotInputKind.LEVEL) {
                        plugin.spots().setLevel(spot, value);
                        plugin.messages().send(player, "spot-level-set", Map.of(
                                "id", spot.id(),
                                "level", Integer.toString(spot.level()),
                                "max", Integer.toString(Spot.MAX_LEVEL)
                        ));
                    } else {
                        plugin.spots().setQuality(spot, value);
                        plugin.messages().send(player, "spot-quality-set", Map.of(
                                "id", spot.id(),
                                "quality", Integer.toString(spot.quality()),
                                "quality-label", Spot.qualityLabel(spot.quality()),
                                "quality-color", Spot.qualityColor(spot.quality())
                        ));
                    }
                } catch (SpotException exception) {
                    plugin.messages().send(player, exception.messageKey(), exception.placeholders());
                    plugin.sounds().play(player, UiSound.ERROR);
                }
            }
        }
        if (player.isOnline()) {
            plugin.gui().openSpot(player, spot.id());
        }
    }

    private static Integer parseWholeNumber(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private void handleSpotClick(Player player, ClickKind kind, String id) {
        if (!requireAdmin(player)) {
            return;
        }
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(player, "spot-not-found", Map.of("spot", String.valueOf(id)));
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        if (kind == ClickKind.SHIFT_SECONDARY) {
            plugin.gui().openConfirmDelete(player, spot.id());
        } else if (kind == ClickKind.SECONDARY) {
            plugin.gui().openSpot(player, spot.id());
        } else {
            handleTeleport(player, spot.id());
        }
    }

    private void handleTeleport(Player player, String id) {
        if (!requireAdmin(player)) {
            return;
        }
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(player, "spot-not-found", Map.of("spot", String.valueOf(id)));
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        try {
            plugin.gui().closeSurface(player);
            plugin.spots().teleport(player, spot);
            plugin.messages().send(player, "teleported", Map.of("id", spot.id()));
            plugin.sounds().play(player, UiSound.TELEPORT);
        } catch (SpotException exception) {
            plugin.messages().send(player, exception.messageKey(), exception.placeholders());
            plugin.sounds().play(player, UiSound.ERROR);
        }
    }

    private void handleToggle(Player player, String id) {
        if (!requireAdmin(player)) {
            return;
        }
        if (plugin.spots().isReadOnly()) {
            plugin.messages().send(player, "storage-readonly", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(player, "spot-not-found", Map.of("spot", String.valueOf(id)));
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        plugin.spots().toggle(spot);
        plugin.messages().send(player, "toggled", Map.of(
                "id", spot.id(),
                "state", spot.enabled() ? "enabled" : "disabled"
        ));
        plugin.sounds().play(player, UiSound.TOGGLE);
        plugin.gui().openSpot(player, spot.id());
    }

    private void handleDeleteFromMenu(Player player, String id) {
        if (!requireAdmin(player)) {
            return;
        }
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(player, "spot-not-found", Map.of("spot", String.valueOf(id)));
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        plugin.gui().openConfirmDelete(player, spot.id());
    }

    private void handleDelete(Player player, String id) {
        if (!requireAdmin(player)) {
            return;
        }
        if (plugin.spots().isReadOnly()) {
            plugin.messages().send(player, "storage-readonly", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(player, "spot-not-found", Map.of("spot", String.valueOf(id)));
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        plugin.spots().delete(spot);
        plugin.messages().send(player, "deleted", Map.of("id", spot.id()));
        plugin.sounds().play(player, UiSound.DELETE);
        plugin.gui().openSpots(player, 1);
    }

    private void handleTopPage(Player player, String arg) {
        String[] parts = String.valueOf(arg).split("\\|", 2);
        GuiManager.TopMode mode = GuiManager.parseTopMode(parts.length > 0 ? parts[0] : "BIGGEST");
        int page = parts.length > 1 ? parse(parts[1], 1) : 1;
        plugin.gui().openTop(player, mode, page);
    }

    private void copyConfig(Player player, String path) {
        plugin.gui().closeSurface(player);
        plugin.messages().sendRaw(player, "<yellow>Click the command below to copy it:");
        plugin.messages().sendRaw(player, "<click:copy_to_clipboard:'/openfish config " + path + " '>"
                + "<aqua>/openfish config " + path + "</aqua></click>");
        plugin.messages().sendRaw(player, "<gray>Then add the new value after the key.");
    }

    private void handleBack(Player player, String arg) {
        if (arg != null && arg.startsWith("spot:")) {
            plugin.gui().openSpot(player, arg.substring("spot:".length()));
        } else if ("spots".equals(arg)) {
            plugin.gui().openSpots(player, 1);
        } else if ("stats".equals(arg)) {
            PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
            plugin.gui().openStats(player, stats);
        } else if ("outfit".equals(arg)) {
            plugin.gui().openOutfit(player);
        } else {
            plugin.gui().openMain(player);
        }
    }

    private int parse(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private enum SpotInputKind {
        LEVEL,
        QUALITY
    }

    private record SpotInput(String spotId, SpotInputKind kind, long expiresAt) {
    }
}
