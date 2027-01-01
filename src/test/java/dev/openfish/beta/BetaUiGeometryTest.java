package dev.openfish.beta;

import dev.openfish.PluginTestBase;
import dev.openfish.beta.scene.LayoutResult;
import dev.openfish.beta.scene.PlacedEntry;
import dev.openfish.beta.scene.PlacedTab;
import dev.openfish.beta.scene.UiButton;
import dev.openfish.beta.scene.UiEntry;
import dev.openfish.beta.scene.UiLayout;
import dev.openfish.beta.scene.UiLayoutKind;
import dev.openfish.beta.scene.UiProfile;
import dev.openfish.beta.scene.UiRect;
import dev.openfish.beta.scene.UiScene;
import dev.openfish.beta.scene.UiTab;
import dev.openfish.beta.scene.UiTheme;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression checks for the beta panel's screen basis, layout and generated pack. */
class BetaUiGeometryTest extends PluginTestBase {
    @Test
    void panelRightVectorPointsToTheViewersRightWhenFacingSouth() {
        PlayerMock player = server.addPlayer("Viewer");
        player.teleport(new Location(player.getWorld(), 0, 64, 0, 0f, 0f));

        PanelFrame frame = PanelFrame.inFrontOf(player, 3.0);

        assertEquals(-1.0, frame.right().getX(), 1e-6,
                "facing south (+Z), screen right is west (-X)");
        assertEquals(0.0, frame.right().getZ(), 1e-6);
        assertEquals(0.0, frame.right().getY(), 1e-6);
    }

    @Test
    void generatedPackStoresUiTexturesInTheItemAtlasFolder() throws Exception {
        BetaUiPack pack = BetaUiPackBuilder.build(plugin, UiTheme.OPENFISH);
        Map<String, String> textEntries = new HashMap<>();
        try (ZipFile zip = new ZipFile(pack.file().toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.getName().endsWith(".json")) {
                    try (InputStream in = zip.getInputStream(entry)) {
                        textEntries.put(entry.getName(),
                                new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    }
                } else if (entry.getName().endsWith(".png")) {
                    textEntries.put(entry.getName(), "<png>");
                }
            }
        }
        assertTrue(textEntries.containsKey("assets/openfish/textures/item/ui/panel.png"),
                "panel texture must live under textures/item so the items atlas loads it");
        assertTrue(textEntries.containsKey("assets/openfish/textures/item/ui/pedestal.png"));
        for (String texture : List.of("profile", "row", "row_hover", "bar_track", "bar_fill",
                "pill", "slot", "logo", "icon_close")) {
            assertTrue(textEntries.containsKey("assets/openfish/textures/item/ui/" + texture + ".png"),
                    "missing pack texture " + texture);
            assertNotNull(textEntries.get("assets/openfish/models/ui/" + texture + ".json"),
                    "missing model for " + texture);
        }
        String model = textEntries.get("assets/openfish/models/ui/panel.json");
        assertNotNull(model);
        assertTrue(model.contains("openfish:item/ui/panel"),
                "model texture id must match the item-atlas texture path: " + model);
        String item = textEntries.get("assets/openfish/items/panel.json");
        assertNotNull(item);
        assertTrue(item.contains("\"model\": \"openfish:ui/panel\""), item);
        String font = textEntries.get("assets/openfish/font/ui.json");
        assertNotNull(font);
        assertTrue(font.contains("\"size\": 40.0"), "font atlas should be high resolution: " + font);
    }

    @Test
    void gridCardsDoNotOverlapTheProfileBannerOrEachOther() {
        UiProfile profile = new UiProfile("Dev", "Deckhand", "#5EEAD4", "LEVEL 1",
                0.42, "42% XP", "1 ONLINE \u00b7 50 COINS", "NO ROD NAME");
        List<UiEntry> entries = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            entries.add(new UiEntry("e" + i, "CARD " + i, "Value " + i, "sublabel",
                    "detail", "COD", "#5EEAD4", null, null));
        }
        UiScene scene = new UiScene("OPENFISH", "MENU",
                List.of(new UiTab("overview", "OVERVIEW", "back", "main"),
                        new UiTab("rod", "ROD", "main-rod", null),
                        new UiTab("log", "LOG", "main-collection", "1"),
                        new UiTab("quests", "QUESTS", "main-quests", null)),
                "overview", profile, entries, UiLayoutKind.GRID,
                List.of(new UiButton("help", "COMMAND HELP", "main-help", null)),
                "Look at a card for more", true, UiTheme.OPENFISH);

        LayoutResult layout = UiLayout.layout(scene);
        UiRect panel = layout.panelRect();
        assertNotNull(layout.profileRect());
        assertInside(panel, layout.profileRect());

        List<PlacedEntry> placed = layout.entries();
        assertEquals(12, placed.size());
        for (int i = 0; i < placed.size(); i++) {
            UiRect rect = placed.get(i).rect();
            assertInside(panel, rect);
            assertFalse(overlaps(rect, layout.profileRect()),
                    "card " + i + " overlaps the profile banner");
            for (int j = i + 1; j < placed.size(); j++) {
                assertFalse(overlaps(rect, placed.get(j).rect()),
                        "cards " + i + " and " + j + " overlap");
            }
        }

        UiRect close = layout.close().rect();
        assertInside(panel, close);
        for (PlacedTab tab : layout.tabs()) {
            assertInside(panel, tab.rect());
            assertFalse(overlaps(tab.rect(), close), "tab overlaps the close button");
            assertTrue(tab.rect().x() >= UiLayout.sectionStart(),
                    "tabs must start after the section title");
        }
        assertTrue(UiLayout.sectionMaxWidth(layout) > 120);
    }

    @Test
    void listProgressRowsFitInsideTheContentArea() {
        UiProfile profile = new UiProfile("Dev", "Deckhand", "#5EEAD4", "LEVEL 1",
                0.0, "0% XP", "1 ONLINE", "NO ROD NAME");
        List<UiEntry> entries = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            entries.add(new UiEntry("q" + i, "Catch 17 fish", "0/17", "Daily contract",
                    "Reward", "CLOCK", "#F2B544", null, null, 0.35));
        }
        UiScene scene = new UiScene("OPENFISH", "QUESTS",
                List.of(new UiTab("quests", "QUESTS", "main-quests", null)),
                "quests", profile, entries, UiLayoutKind.LIST,
                List.of(new UiButton("back", "BACK", "back", "main")),
                "Completed 0/4", true, UiTheme.OPENFISH);
        LayoutResult layout = UiLayout.layout(scene);
        for (PlacedEntry placed : layout.entries()) {
            assertInside(layout.panelRect(), placed.rect());
            assertFalse(overlaps(placed.rect(), layout.profileRect()));
        }
        assertTrue(TextMetrics.width("OPENFISH", 18.0, true) > 0);
        assertTrue(TextMetrics.fittedHeight("A very long label that must shrink", 13.0, 80, true) < 13.0);
    }

    private static void assertInside(UiRect outer, UiRect inner) {
        assertTrue(inner.x() >= outer.x() - 1e-6 && inner.right() <= outer.right() + 1e-6
                        && inner.y() >= outer.y() - 1e-6 && inner.bottom() <= outer.bottom() + 1e-6,
                "rect " + inner + " escapes " + outer);
    }

    private static boolean overlaps(UiRect a, UiRect b) {
        return a.x() < b.right() - 1e-6 && a.right() > b.x() + 1e-6
                && a.y() < b.bottom() - 1e-6 && a.bottom() > b.y() + 1e-6;
    }
}
