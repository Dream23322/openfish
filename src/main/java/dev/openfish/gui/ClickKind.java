package dev.openfish.gui;

import org.bukkit.event.inventory.InventoryClickEvent;

/** Which mouse button (plus shift) activated an OpenFish menu region. */
public enum ClickKind {
    PRIMARY,
    SECONDARY,
    SHIFT_SECONDARY;

    public static ClickKind from(InventoryClickEvent event) {
        if (event.isRightClick() && event.isShiftClick()) {
            return SHIFT_SECONDARY;
        }
        return event.isRightClick() ? SECONDARY : PRIMARY;
    }
}
