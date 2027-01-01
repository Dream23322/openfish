package dev.openfish.beta.scene;

import dev.openfish.beta.TextMetrics;
import dev.openfish.beta.UiMetrics;

import java.util.ArrayList;
import java.util.List;

/** Turns a scene into canvas rectangles shared by the renderer and the raycast hit test. */
public final class UiLayout {
    private UiLayout() {
    }

    public static LayoutResult layout(UiScene scene) {
        UiRect panel = new UiRect(0, 0, UiMetrics.CANVAS_W, UiMetrics.CANVAS_H);
        double margin = UiMetrics.MARGIN;
        double contentLeft = margin;
        double contentRight = UiMetrics.CANVAS_W - margin;
        double contentWidth = contentRight - contentLeft;

        // Close button sits flush right in the header.
        double closeSize = 38;
        Region close = new Region(RegionKind.CLOSE, "close",
                new UiRect(contentRight - closeSize, 17, closeSize, closeSize),
                "close", null, "Close", 0);

        // Tabs are right-aligned before the close button, like the site nav.
        List<UiTab> tabs = scene.tabs();
        List<Double> tabWidths = new ArrayList<>();
        double tabsTotal = 0;
        for (UiTab tab : tabs) {
            double width = Math.max(74, TextMetrics.width(tab.label(), 12.5, true) + 30);
            tabWidths.add(width);
            tabsTotal += width;
        }
        tabsTotal += Math.max(0, tabs.size() - 1) * 6.0;
        double tabStart = close.rect().x() - 14 - tabsTotal;
        List<PlacedTab> placedTabs = new ArrayList<>();
        double cursor = tabStart;
        for (int i = 0; i < tabs.size(); i++) {
            UiTab tab = tabs.get(i);
            double width = tabWidths.get(i);
            placedTabs.add(new PlacedTab(tab, new UiRect(cursor, 18, width, 34),
                    tab.id().equals(scene.activeTab())));
            cursor += width + 6;
        }

        // Profile banner.
        UiRect profile = scene.hasProfile()
                ? new UiRect(contentLeft, UiMetrics.PROFILE_Y, contentWidth, UiMetrics.PROFILE_H)
                : null;
        UiRect footer = new UiRect(contentLeft, UiMetrics.FOOTER_Y, contentWidth, 30);

        double contentTop = scene.hasProfile()
                ? UiMetrics.PROFILE_Y + UiMetrics.PROFILE_H + UiMetrics.GAP
                : UiMetrics.HEADER_H + 18;
        double contentBottom = UiMetrics.BUTTON_Y - 14;
        double usableH = Math.max(80, contentBottom - contentTop);
        double gap = UiMetrics.GAP;

        List<PlacedEntry> placedEntries = new ArrayList<>();
        if (scene.layout() == UiLayoutKind.GRID) {
            int cols = UiMetrics.CARD_COLUMNS;
            double cardW = (contentWidth - gap * (cols - 1)) / cols;
            int count = scene.entries().size();
            int rows = Math.min(UiMetrics.CARD_ROWS, Math.max(1, (count + cols - 1) / cols));
            double cardH = Math.min(UiMetrics.CARD_MAX_H, (usableH - gap * (rows - 1)) / rows);
            double totalH = rows * cardH + gap * (rows - 1);
            double top = contentTop + Math.max(0, (usableH - totalH) / 2.0);
            int limit = cols * UiMetrics.CARD_ROWS;
            for (int index = 0; index < Math.min(limit, count); index++) {
                int col = index % cols;
                int row = index / cols;
                double x = contentLeft + col * (cardW + gap);
                double y = top + row * (cardH + gap);
                placedEntries.add(new PlacedEntry(scene.entries().get(index),
                        new UiRect(x, y, cardW, cardH), index));
            }
        } else {
            int count = scene.entries().size();
            int visible = Math.min(UiMetrics.LIST_ROWS, count);
            int rows = Math.max(1, visible);
            double rowGap = 10;
            double rowH = Math.min(UiMetrics.ROW_MAX_H, (usableH - rowGap * (rows - 1)) / rows);
            double totalH = rows * rowH + rowGap * (rows - 1);
            double top = contentTop + Math.max(0, (usableH - totalH) / 2.0);
            for (int index = 0; index < visible; index++) {
                placedEntries.add(new PlacedEntry(scene.entries().get(index),
                        new UiRect(contentLeft, top + index * (rowH + rowGap),
                                contentWidth, rowH), index));
            }
        }

        // Footer buttons along the bottom-left; measured so labels never collide.
        List<PlacedButton> buttons = new ArrayList<>();
        double buttonCursor = contentLeft;
        for (UiButton button : scene.buttons()) {
            double width = Math.max(108, TextMetrics.width(button.label(), 13.0, true) + 36);
            if (buttonCursor + width > contentRight) {
                width = Math.max(60, contentRight - buttonCursor);
            }
            buttons.add(new PlacedButton(button,
                    new UiRect(buttonCursor, UiMetrics.BUTTON_Y, width, UiMetrics.BUTTON_H)));
            buttonCursor += width + 10;
        }

        return new LayoutResult(List.copyOf(placedEntries), List.copyOf(placedTabs),
                List.copyOf(buttons), panel, profile, footer, close, scene.layout());
    }

    /** Canvas x at which the scene section title starts after the brand mark. */
    public static double sectionStart() {
        return brandStart() + TextMetrics.width("OPENFISH", 18.0, true) + 34;
    }

    public static double brandStart() {
        return UiMetrics.MARGIN + 40;
    }

    /** Available width for the section title before the tabs begin. */
    public static double sectionMaxWidth(LayoutResult layout) {
        double right = layout.tabs().isEmpty()
                ? layout.close().rect().x() - 22
                : layout.tabs().get(0).rect().x() - 22;
        return Math.max(120, right - sectionStart());
    }
}
