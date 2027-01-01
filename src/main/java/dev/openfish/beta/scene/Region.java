package dev.openfish.beta.scene;

/** A clickable canvas rectangle resolved to a menu action. */
public record Region(RegionKind kind, String id, UiRect rect, String action, String arg, String detail, int slot) {
}
