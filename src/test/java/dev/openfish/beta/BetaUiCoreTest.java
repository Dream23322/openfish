package dev.openfish.beta;

import dev.openfish.PluginTestBase;
import dev.openfish.beta.scene.LayoutResult;
import dev.openfish.beta.scene.Region;
import dev.openfish.beta.scene.UiScene;
import dev.openfish.gui.ClickKind;
import dev.openfish.gui.GuiHolder;
import dev.openfish.gui.GuiType;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Routing and lifecycle tests for the opt-in beta in-world interface. */
class BetaUiCoreTest extends PluginTestBase {
    private static final class RecordingSurface implements UiSurface {
        UiScene scene;
        LayoutResult layout;
        Region hover;
        String footer;
        int renders;
        int ticks;
        boolean modelShown;
        boolean cleared;

        @Override
        public void render(UiScene scene, LayoutResult layout, PanelFrame frame, boolean packActive) {
            this.scene = scene;
            this.layout = layout;
            this.renders++;
            this.cleared = false;
        }

        @Override
        public void setHover(Region region, LayoutResult layout) {
            this.hover = region;
        }

        @Override
        public void setFooter(String footer) {
            this.footer = footer;
        }

        @Override
        public void showMannequin(Player viewer, PanelFrame frame, UiScene scene) {
            this.modelShown = true;
        }

        @Override
        public void tick(long ticks) {
            this.ticks++;
        }

        @Override
        public void clear() {
            this.cleared = true;
        }
    }

    private PlayerMock player() {
        plugin.getConfig().set("gui.click-cooldown", 0);
        return server.addPlayer("Viewer");
    }

    private RecordingSurface enableBeta() {
        plugin.getConfig().set("gui.beta-ui.enabled", true);
        plugin.getConfig().set("gui.beta-ui.resource-pack", "off");
        plugin.betaUi().setSupportedCheck(() -> true);
        RecordingSurface surface = new RecordingSurface();
        plugin.betaUi().setSurfaceFactory((openFish, viewer) -> surface);
        return surface;
    }

    @Test
    void defaultConfigStillOpensTheClassicChestMenu() {
        PlayerMock player = player();
        assertFalse(plugin.config().betaUiEnabled());

        plugin.gui().openMain(player);

        assertFalse(plugin.betaUi().isOpen(player));
        assertTrue(player.getOpenInventory().getTopInventory().getHolder() instanceof GuiHolder);
        GuiHolder holder = (GuiHolder) player.getOpenInventory().getTopInventory().getHolder();
        assertEquals(GuiType.MAIN, holder.type());
    }

    @Test
    void enabledBetaUiReplacesChestsAndRoutesSharedActions() {
        PlayerMock player = player();
        RecordingSurface surface = enableBeta();

        plugin.gui().openMain(player);

        assertTrue(plugin.betaUi().isOpen(player));
        var top = player.getOpenInventory().getTopInventory();
        assertTrue(top == null || !(top.getHolder() instanceof GuiHolder),
                "beta UI must not open a chest inventory");
        assertEquals(1, surface.renders);
        assertNotNull(surface.scene);
        assertEquals("MENU", surface.scene.section());
        assertTrue(surface.scene.hasProfile());
        assertFalse(surface.scene.entries().isEmpty());
        assertTrue(surface.modelShown);

        plugin.guiActions().click(player, "main-rod", null, ClickKind.PRIMARY);

        assertEquals(2, surface.renders, "shared action router must rebuild the existing session");
        assertEquals("CUSTOM ROD", surface.scene.section());

        plugin.gui().closeSurface(player);

        assertFalse(plugin.betaUi().isOpen(player));
        assertTrue(surface.cleared);
    }

    @Test
    void openChestBypassesBetaEvenWhenEnabled() {
        PlayerMock player = player();
        enableBeta();

        plugin.gui().openChest(player, BetaScreen.MAIN, "");

        assertFalse(plugin.betaUi().isOpen(player));
        assertTrue(player.getOpenInventory().getTopInventory().getHolder() instanceof GuiHolder);
        assertEquals(GuiType.MAIN,
                ((GuiHolder) player.getOpenInventory().getTopInventory().getHolder()).type());
    }

    @Test
    void emptyActionDoesNotRebuildOrThrow() {
        PlayerMock player = player();
        RecordingSurface surface = enableBeta();
        plugin.gui().openMain(player);

        plugin.guiActions().click(player, null, null, ClickKind.PRIMARY);

        assertEquals(1, surface.renders);
        assertTrue(plugin.betaUi().isOpen(player));
    }
}
