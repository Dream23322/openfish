package dev.openfish.beta;

import dev.openfish.OpenFishPlugin;
import dev.openfish.gui.ClickKind;
import dev.openfish.beta.scene.LayoutResult;
import dev.openfish.beta.scene.Region;
import dev.openfish.beta.scene.UiScene;
import dev.openfish.util.UiSound;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Objects;

/** One player's open panel: scene, hit testing and cleanup. */
final class BetaUiSession {
    private final OpenFishPlugin plugin;
    private final Player player;
    private final UiSurface surface;
    private final PanelFrame frame;
    private UiScene scene;
    private LayoutResult layout;
    private Region hover;
    private boolean closed;

    BetaUiSession(OpenFishPlugin plugin, Player player, UiSurface surface) {
        this.plugin = plugin;
        this.player = player;
        this.surface = surface;
        this.frame = PanelFrame.inFrontOf(player, plugin.config().betaUiDistance());
    }

    void show(BetaScreen screen, String arg) {
        if (closed) {
            return;
        }
        UiScene next;
        try {
            next = dev.openfish.beta.scene.BetaScenes.build(plugin, player, screen, arg);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Could not build beta screen " + screen + ": " + exception);
            plugin.betaUi().close(player);
            plugin.gui().openChest(player, screen, arg);
            return;
        }
        if (next == null) {
            plugin.betaUi().close(player);
            plugin.gui().openChest(player, screen, arg);
            return;
        }
        this.scene = next;
        this.layout = dev.openfish.beta.scene.UiLayout.layout(next);
        this.hover = null;
        try {
            surface.render(next, layout, frame, plugin.betaUi().packActive(player));
            if (next.showModel()) {
                surface.showMannequin(player, frame, next);
            }
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Could not render beta screen " + screen + ": " + exception);
            plugin.betaUi().close(player);
            plugin.gui().openChest(player, screen, arg);
        }
    }

    void tick(long ticks) {
        if (closed) {
            return;
        }
        if (!player.isOnline() || !plugin.config().betaUiEnabled()) {
            plugin.betaUi().close(player);
            return;
        }
        Location eye = player.getEyeLocation();
        if (eye.getWorld() == null || !eye.getWorld().equals(frame.world())
                || eye.toVector().distance(frame.center()) > plugin.config().betaUiMaxDistance()) {
            plugin.betaUi().close(player);
            return;
        }
        surface.tick(ticks);
        Region now = regionInSight();
        if (!Objects.equals(now, hover)) {
            hover = now;
            surface.setHover(now, layout);
            String footer = now == null || now.detail() == null || now.detail().isBlank()
                    ? scene.footer() : now.detail();
            surface.setFooter(footer);
            if (now != null) {
                plugin.sounds().play(player, UiSound.TOGGLE);
            }
        }
    }

    void click(ClickKind kind) {
        if (closed) {
            return;
        }
        Region region = regionInSight();
        if (region == null) {
            return;
        }
        plugin.guiActions().click(player, region.action(), region.arg(), kind);
    }

    Region regionInSight() {
        if (layout == null) {
            return null;
        }
        Location eye = player.getEyeLocation();
        double[] canvas = frame.rayToCanvas(eye.toVector(), eye.getDirection().normalize(),
                plugin.config().betaUiMaxDistance());
        return canvas == null ? null : layout.regionAt(canvas[0], canvas[1]);
    }

    void close() {
        if (closed) {
            return;
        }
        closed = true;
        surface.clear();
    }

    boolean closed() {
        return closed;
    }
}
