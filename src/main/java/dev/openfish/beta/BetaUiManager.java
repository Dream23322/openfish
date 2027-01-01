package dev.openfish.beta;

import dev.openfish.OpenFishPlugin;
import dev.openfish.util.UiSound;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Owns the beta in-world UI: routing from GuiManager, per-player sessions,
 * resource pack delivery and the animation/hover tick task.
 */
public final class BetaUiManager {
    /** Package-private seam for unit tests; production uses PaperUiSurface. */
    interface SurfaceFactory {
        UiSurface create(OpenFishPlugin plugin, Player player);
    }

    private static final String PACK_FILE = "openfish-beta-ui.zip";

    private final OpenFishPlugin plugin;
    private final Map<UUID, BetaUiSession> sessions = new HashMap<>();
    private final Map<UUID, PendingOpen> pendingOpens = new HashMap<>();
    private final Set<UUID> packReady = new HashSet<>();
    private final Set<UUID> packRefused = new HashSet<>();
    private BetaUiPack pack;
    private BetaUiPackServer packServer;
    private int taskId = -1;
    private long ticks;
    private SurfaceFactory surfaceFactory = PaperUiSurface::new;
    private BooleanSupplier supportedCheck = this::serverSupportsUi;

    public BetaUiManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (!plugin.config().betaUiEnabled()) {
            return;
        }
        if (!supportedCheck.getAsBoolean()) {
            plugin.getLogger().warning("gui.beta-ui.enabled needs Paper 1.21.9+; using chest menus.");
            return;
        }
        ensurePack();
        startTask();
    }

    public void reload() {
        closeAll();
        pendingOpens.clear();
        packReady.clear();
        packRefused.clear();
        stopPack();
        stopTask();
        if (plugin.config().betaUiEnabled() && supportedCheck.getAsBoolean()) {
            ensurePack();
            startTask();
        }
    }

    public void shutdown() {
        stopTask();
        closeAll();
        pendingOpens.clear();
        packReady.clear();
        packRefused.clear();
        stopPack();
    }

    public boolean enabled() {
        return plugin.config().betaUiEnabled() && supportedCheck.getAsBoolean();
    }

    public boolean isOpen(Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    /**
     * Called by GuiManager for every screen. Returns true when the beta UI has
     * taken over the request (including waiting for the pack); false means the
     * chest menu should open instead.
     */
    public boolean tryOpen(Player player, BetaScreen screen, String arg) {
        if (!plugin.config().betaUiEnabled()) {
            return false;
        }
        if (!supportedCheck.getAsBoolean()) {
            plugin.messages().actionBar(player, "beta-ui-unsupported", Map.of());
            return false;
        }
        if (packRefused.contains(player.getUniqueId())) {
            return false;
        }
        String mode = plugin.config().betaUiResourcePackMode();
        if (!mode.equals("off")) {
            ensurePack();
        }
        if (!mode.equals("off") && !packReady.contains(player.getUniqueId())) {
            if (!requestPack(player)) {
                return false;
            }
            pendingOpens.put(player.getUniqueId(), new PendingOpen(screen, arg));
            plugin.messages().actionBar(player, "beta-ui-pack-loading", Map.of());
            return true;
        }
        openNow(player, screen, arg);
        return true;
    }

    void openNow(Player player, BetaScreen screen, String arg) {
        startTask();
        BetaUiSession existing = sessions.get(player.getUniqueId());
        if (existing != null && !existing.closed()) {
            existing.show(screen, arg);
            return;
        }
        UiSurface surface = surfaceFactory.create(plugin, player);
        BetaUiSession session = new BetaUiSession(plugin, player, surface);
        sessions.put(player.getUniqueId(), session);
        session.show(screen, arg);
    }

    public void close(Player player) {
        BetaUiSession session = sessions.remove(player.getUniqueId());
        if (session != null) {
            session.close();
        }
    }

    private void closeAll() {
        for (BetaUiSession session : new ArrayList<>(sessions.values())) {
            session.close();
        }
        sessions.clear();
    }

    public boolean packActive(Player player) {
        if (plugin.config().betaUiResourcePackMode().equals("off")) {
            return false;
        }
        return packReady.contains(player.getUniqueId());
    }

    private boolean requestPack(Player player) {
        String url = packUrl(player);
        if (url == null || url.isBlank()) {
            plugin.getLogger().warning("Beta UI resource pack URL is unavailable; using chest menus.");
            packRefused.add(player.getUniqueId());
            return false;
        }
        UUID id = UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8));
        Component prompt = plugin.messages().component("beta-ui-pack-prompt", Map.of());
        byte[] hash = pack != null ? pack.sha1() : null;
        player.setResourcePack(id, url, hash, prompt, false);
        return true;
    }

    void handlePackStatus(Player player, PlayerResourcePackStatusEvent.Status status) {
        switch (status) {
            case SUCCESSFULLY_LOADED -> {
                packReady.add(player.getUniqueId());
                PendingOpen pending = pendingOpens.remove(player.getUniqueId());
                if (pending != null) {
                    openNow(player, pending.screen(), pending.arg());
                }
            }
            case DECLINED, FAILED_DOWNLOAD, FAILED_RELOAD, DISCARDED -> {
                packRefused.add(player.getUniqueId());
                PendingOpen pending = pendingOpens.remove(player.getUniqueId());
                plugin.messages().actionBar(player, "beta-ui-pack-declined", Map.of());
                if (pending != null) {
                    plugin.gui().openChest(player, pending.screen(), pending.arg());
                }
            }
            default -> {
            }
        }
    }

    public void forget(Player player) {
        close(player);
        pendingOpens.remove(player.getUniqueId());
        packReady.remove(player.getUniqueId());
        packRefused.remove(player.getUniqueId());
    }

    private String packUrl(Player player) {
        String mode = plugin.config().betaUiResourcePackMode();
        if (mode.equals("off")) {
            return "";
        }
        if (mode.equals("url")) {
            return plugin.config().betaUiResourcePackUrl();
        }
        if (packServer == null || !packServer.running()) {
            return "";
        }
        InetSocketAddress virtual = player.getVirtualHost();
        String host = virtual != null ? virtual.getHostString() : "127.0.0.1";
        if (host.contains(":") && !host.startsWith("[")) {
            host = "[" + host + "]";
        }
        return "http://" + host + ":" + packServer.port() + "/" + packServer.fileName();
    }

    private void ensurePack() {
        String mode = plugin.config().betaUiResourcePackMode();
        if (mode.equals("off")) {
            return;
        }
        if (mode.equals("auto")) {
            try {
                if (pack == null) {
                    pack = BetaUiPackBuilder.build(plugin, dev.openfish.beta.scene.UiTheme.OPENFISH);
                }
                if (packServer == null) {
                    packServer = new BetaUiPackServer(PACK_FILE);
                }
                if (!packServer.running()) {
                    int port = plugin.config().betaUiPackPort();
                    if (!packServer.start(port, pack.bytes())) {
                        plugin.getLogger().warning("Could not start beta UI pack server on port " + port
                                + "; set gui.beta-ui.resource-pack to off or url, or free the port.");
                    }
                }
            } catch (Exception exception) {
                plugin.getLogger().warning("Could not build beta UI resource pack: " + exception);
            }
        }
    }

    private void stopPack() {
        if (packServer != null) {
            packServer.stop();
            packServer = null;
        }
        pack = null;
    }

    private void startTask() {
        if (taskId != -1) {
            return;
        }
        taskId = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L).getTaskId();
    }

    private void stopTask() {
        if (taskId != -1) {
            Bukkit.getScheduler().cancelTask(taskId);
            taskId = -1;
        }
    }

    private void tick() {
        ticks++;
        for (Map.Entry<UUID, BetaUiSession> entry : new ArrayList<>(sessions.entrySet())) {
            BetaUiSession session = entry.getValue();
            try {
                session.tick(ticks);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Beta UI tick failed for " + entry.getKey() + ": " + exception);
                Player online = Bukkit.getPlayer(entry.getKey());
                if (online != null) {
                    close(online);
                } else {
                    sessions.remove(entry.getKey());
                    session.close();
                }
            }
            if (session.closed()) {
                sessions.remove(entry.getKey());
            }
        }
        if (sessions.isEmpty() && taskId != -1) {
            stopTask();
        }
    }

    private boolean serverSupportsUi() {
        String version = Bukkit.getMinecraftVersion();
        if (version == null) {
            return false;
        }
        String[] parts = version.split("[.\\-]");
        try {
            int major = Integer.parseInt(parts[0]);
            int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            int patch = parts.length > 2 ? Integer.parseInt(parts[2]) : 0;
            return major > 1 || (major == 1 && (minor > 21 || (minor == 21 && patch >= 9)));
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    // Test seams.
    void setSurfaceFactory(SurfaceFactory factory) {
        this.surfaceFactory = factory;
    }

    void setSupportedCheck(BooleanSupplier check) {
        this.supportedCheck = check;
    }

    BetaUiSession session(Player player) {
        return sessions.get(player.getUniqueId());
    }

    BetaUiSession sessionOf(Player player) {
        BetaUiSession session = sessions.get(player.getUniqueId());
        return session == null || session.closed() ? null : session;
    }

    private record PendingOpen(BetaScreen screen, String arg) {
    }
}
