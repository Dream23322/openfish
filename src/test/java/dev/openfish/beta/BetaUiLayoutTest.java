package dev.openfish.beta;

import dev.openfish.beta.scene.LayoutResult;
import dev.openfish.beta.scene.Region;
import dev.openfish.beta.scene.RegionKind;
import dev.openfish.beta.scene.UiButton;
import dev.openfish.beta.scene.UiEntry;
import dev.openfish.beta.scene.UiLayout;
import dev.openfish.beta.scene.UiLayoutKind;
import dev.openfish.beta.scene.UiProfile;
import dev.openfish.beta.scene.UiScene;
import dev.openfish.beta.scene.UiTab;
import dev.openfish.beta.scene.UiTheme;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure canvas layout and raycast checks that do not need a running plugin. */
class BetaUiLayoutTest {
    private static UiScene scene(UiLayoutKind kind, int entries) {
        List<UiEntry> cards = new ArrayList<>();
        for (int index = 0; index < entries; index++) {
            cards.add(new UiEntry("card-" + index, "LABEL " + index, "Value " + index,
                    "detail", "Region detail " + index, "COD", null, "action-" + index, null));
        }
        return new UiScene(
                "OPENFISH",
                "MENU",
                List.of(new UiTab("overview", "OVERVIEW", "back", "main"),
                        new UiTab("rod", "ROD", "main-rod", null)),
                "overview",
                new UiProfile("Viewer", "ANGLER", "#5EEAD4", "LEVEL 7", 0.5, "50%", "1 ONLINE", "Rod"),
                cards,
                kind,
                List.of(new UiButton("help", "HELP", "main-help", null)),
                "Look at a card for more",
                true,
                UiTheme.OPENFISH);
    }

    @Test
    void gridCardsFitWithoutOverlappingAndEveryRegionIsHittable() {
        UiScene scene = scene(UiLayoutKind.GRID, 8);
        LayoutResult layout = UiLayout.layout(scene);

        assertEquals(8, layout.entries().size());
        for (int i = 0; i < layout.entries().size(); i++) {
            var a = layout.entries().get(i).rect();
            for (int j = i + 1; j < layout.entries().size(); j++) {
                var b = layout.entries().get(j).rect();
                boolean overlap = a.x() < b.right() && a.right() > b.x()
                        && a.y() < b.bottom() && a.bottom() > b.y();
                assertFalse(overlap, "cards " + i + " and " + j + " overlap");
            }
        }
        for (int i = 0; i < layout.entries().size(); i++) {
            var placed = layout.entries().get(i);
            var rect = placed.rect();
            Region hit = layout.regionAt(rect.centerX(), rect.centerY());
            assertNotNull(hit);
            assertEquals(RegionKind.ENTRY, hit.kind());
            assertEquals(placed.entry().id(), hit.id());
            assertEquals("action-" + i, hit.action());
            assertEquals("Region detail " + i, hit.detail());
        }
        assertNull(layout.regionAt(-10, -10));
    }

    @Test
    void tabsCloseAndButtonsResolveToTheirActions() {
        UiScene scene = scene(UiLayoutKind.GRID, 4);
        LayoutResult layout = UiLayout.layout(scene);

        var tab = layout.tabs().get(1);
        Region tabHit = layout.regionAt(tab.rect().centerX(), tab.rect().centerY());
        assertNotNull(tabHit);
        assertEquals(RegionKind.TAB, tabHit.kind());
        assertEquals("main-rod", tabHit.action());

        Region close = layout.close();
        Region closeHit = layout.regionAt(close.rect().centerX(), close.rect().centerY());
        assertNotNull(closeHit);
        assertEquals(RegionKind.CLOSE, closeHit.kind());
        assertEquals("close", closeHit.action());

        var button = layout.buttons().get(0);
        Region buttonHit = layout.regionAt(button.rect().centerX(), button.rect().centerY());
        assertNotNull(buttonHit);
        assertEquals(RegionKind.BUTTON, buttonHit.kind());
        assertEquals("main-help", buttonHit.action());
    }

    @Test
    void listLayoutPlacesRowsAndHonoursVisibleLimit() {
        UiScene scene = scene(UiLayoutKind.LIST, 10);
        LayoutResult layout = UiLayout.layout(scene);

        assertEquals(6, layout.entries().size(), "list layout shows at most six rows");
        for (int i = 1; i < layout.entries().size(); i++) {
            assertTrue(layout.entries().get(i).rect().y() > layout.entries().get(i - 1).rect().bottom());
        }
    }

    @Test
    void rayThroughPanelCentreMapsToCanvasCentre() {
        ServerMock server = MockBukkit.mock();
        try {
            WorldMock world = server.addSimpleWorld("world");
            Location eye = new Location(world, 0.5, 65.0, 0.5, 0f, 0f);
            PanelFrame frame = frameFor(world, eye);
            Vector direction = frame.center().clone().subtract(eye.toVector()).normalize();

            double[] canvas = frame.rayToCanvas(eye.toVector(), direction, 8.0);

            assertNotNull(canvas);
            assertEquals(UiMetrics.CANVAS_W / 2.0, canvas[0], 1e-4);
            assertEquals(UiMetrics.CANVAS_H / 2.0, canvas[1], 1e-4);
        } finally {
            MockBukkit.unmock();
        }
    }

    private static PanelFrame frameFor(World world, Location eye) {
        Vector forward = eye.getDirection().clone().setY(0).normalize();
        Vector normal = forward.clone().multiply(-1);
        Vector right = new Vector(-forward.getZ(), 0, forward.getX()).normalize();
        Vector up = new Vector(0, 1, 0);
        Vector center = eye.toVector().add(forward.clone().multiply(3.0))
                .subtract(new Vector(0, 0.1, 0));
        double width = UiMetrics.WORLD_WIDTH;
        double height = width * UiMetrics.CANVAS_H / UiMetrics.CANVAS_W;
        return new PanelFrame(world, center, normal, right, up, width, height,
                width / UiMetrics.CANVAS_W, eye.getYaw() + 180f, 3.0);
    }

    @Test
    void lookingAwayOrBeyondReachReturnsNull() {
        ServerMock server = MockBukkit.mock();
        try {
            WorldMock world = server.addSimpleWorld("world");
            Location eye = new Location(world, 0.5, 65.0, 0.5, 0f, 0f);
            PanelFrame frame = frameFor(world, eye);
            Vector toward = frame.center().clone().subtract(eye.toVector()).normalize();

            assertNull(frame.rayToCanvas(eye.toVector(), toward.clone().multiply(-1), 8.0),
                    "looking away from the panel must not hit");
            assertNull(frame.rayToCanvas(eye.toVector(), toward, 1.0),
                    "a panel beyond max distance must not hit");
        } finally {
            MockBukkit.unmock();
        }
    }
}
