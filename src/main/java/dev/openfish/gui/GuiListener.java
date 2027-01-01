package dev.openfish.gui;

import dev.openfish.OpenFishPlugin;
import dev.openfish.spot.Spot;
import dev.openfish.spot.SpotException;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.UiSound;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class GuiListener implements Listener {
    private final OpenFishPlugin plugin;
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
    private final Set<UUID> pendingRenames = ConcurrentHashMap.newKeySet();
    /** How long a spot level or quality chat prompt waits for a reply. */
    private static final long SPOT_INPUT_TIMEOUT_MS = 60_000L;
    /** Players who clicked a spot level or quality button and owe a chat value. */
    private final Map<UUID, SpotInput> pendingSpotInputs = new ConcurrentHashMap<>();
    /** Players who clicked the respec button once and may confirm within 5s. */
    private final Map<UUID, Long> respecArmed = new ConcurrentHashMap<>();

    public GuiListener(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof GuiHolder)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        // Clicking in any OpenFish menu moves the player on from an old spot
        // chat prompt, so the next chat line must go back to normal chat.
        pendingSpotInputs.remove(player.getUniqueId());
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(top)) {
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        ItemMeta meta = clicked.getItemMeta();
        if (meta == null) {
            return;
        }
        String action = meta.getPersistentDataContainer().get(plugin.gui().actionKey(), PersistentDataType.STRING);
        if (action == null) {
            return;
        }
        String arg = meta.getPersistentDataContainer().get(plugin.gui().argKey(), PersistentDataType.STRING);

        long now = System.currentTimeMillis();
        long cooldown = plugin.config().clickCooldownMs();
        long previous = cooldowns.getOrDefault(player.getUniqueId(), 0L);
        if (now - previous < cooldown) {
            return;
        }
        cooldowns.put(player.getUniqueId(), now);

        plugin.sounds().play(player, UiSound.CLICK);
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
            case "main-collection" -> plugin.gui().openCollection(player, 1);
            case "collection-page" -> plugin.gui().openCollection(player, parse(arg, 1));
            case "rod-respec" -> handleRespec(player);
            case "main-achievements" -> plugin.gui().openAchievements(player);
            case "main-quests" -> plugin.gui().openQuests(player);
            case "main-history", "stats-history" -> plugin.gui().openHistory(player, parse(arg, 1));
            case "page-history" -> plugin.gui().openHistory(player, parse(arg, 1));
            case "main-config" -> plugin.gui().openConfig(player, 1);
            case "main-help" -> {
                player.closeInventory();
                plugin.gui().sendHelp(player);
            }
            case "page-spots" -> plugin.gui().openSpots(player, parse(arg, 1));
            case "spot" -> handleSpotClick(player, event, arg);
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
            case "close" -> player.closeInventory();
            default -> {
            }
        }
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
     * the menu and the next chat line is consumed by {@link #onChat}.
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
        player.closeInventory();
        plugin.messages().send(player, "rod-rename-prompt", Map.of());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        SpotInput pendingSpot = pendingSpotInputs.remove(player.getUniqueId());
        // Let a late reply go through as normal chat instead of silently
        // changing the spot long after the prompt was forgotten.
        SpotInput spotInput = pendingSpot != null
                && System.currentTimeMillis() <= pendingSpot.expiresAt() ? pendingSpot : null;
        boolean rename = spotInput == null && pendingRenames.remove(player.getUniqueId());
        if (spotInput == null && !rename) {
            return;
        }
        event.setCancelled(true);
        event.viewers().clear();
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        if (spotInput != null) {
            // Inventory and chat state are not thread-safe: apply the spot
            // value on the main thread after this async event is cancelled.
            Bukkit.getScheduler().runTask(plugin, () -> applySpotInput(player, spotInput, text));
            return;
        }
        // Inventory and chat state are not thread-safe: apply the rename on
        // the main thread, after this async chat event has been cancelled.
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
        player.closeInventory();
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

    private void handleSpotClick(Player player, InventoryClickEvent event, String id) {
        if (!requireAdmin(player)) {
            return;
        }
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(player, "spot-not-found", Map.of("spot", String.valueOf(id)));
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        if (event.isShiftClick() && event.isRightClick()) {
            plugin.gui().openConfirmDelete(player, spot.id());
        } else if (event.isRightClick()) {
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
            player.closeInventory();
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
        player.closeInventory();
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

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof GuiHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cooldowns.remove(event.getPlayer().getUniqueId());
        pendingRenames.remove(event.getPlayer().getUniqueId());
        pendingSpotInputs.remove(event.getPlayer().getUniqueId());
        respecArmed.remove(event.getPlayer().getUniqueId());
    }

    private enum SpotInputKind {
        LEVEL,
        QUALITY
    }

    private record SpotInput(String spotId, SpotInputKind kind, long expiresAt) {
    }
}
