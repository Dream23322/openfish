package dev.openfish.beta.scene;

import java.util.ArrayList;
import java.util.List;

/** Canvas rectangles for one scene plus hit testing. */
public record LayoutResult(
        List<PlacedEntry> entries,
        List<PlacedTab> tabs,
        List<PlacedButton> buttons,
        UiRect panelRect,
        UiRect profileRect,
        UiRect footerRect,
        Region close,
        UiLayoutKind layoutKind
) {
    public List<Region> regions() {
        List<Region> regions = new ArrayList<>();
        regions.add(close);
        for (PlacedTab tab : tabs) {
            regions.add(new Region(RegionKind.TAB, tab.tab().id(), tab.rect(),
                    tab.tab().action(), tab.tab().arg(), tab.tab().label(), 0));
        }
        for (PlacedButton button : buttons) {
            regions.add(new Region(RegionKind.BUTTON, button.button().id(), button.rect(),
                    button.button().action(), button.button().arg(), button.button().label(), 0));
        }
        for (PlacedEntry entry : entries) {
            UiEntry e = entry.entry();
            regions.add(new Region(RegionKind.ENTRY, e.id(), entry.rect(),
                    e.action(), e.arg(), e.detail(), entry.index()));
        }
        return regions;
    }

    public Region regionAt(double px, double py) {
        Region found = null;
        for (Region region : regions()) {
            if (region.rect().contains(px, py)) {
                found = region;
            }
        }
        return found;
    }
}
