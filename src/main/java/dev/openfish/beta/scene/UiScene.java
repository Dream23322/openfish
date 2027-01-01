package dev.openfish.beta.scene;

/** One beta UI screen, kept as plain data so layout and hit-testing are testable. */
public record UiScene(
        String title,
        String section,
        java.util.List<UiTab> tabs,
        String activeTab,
        UiProfile profile,
        java.util.List<UiEntry> entries,
        UiLayoutKind layout,
        java.util.List<UiButton> buttons,
        String footer,
        boolean showModel,
        UiTheme theme
) {
    public boolean hasProfile() {
        return profile != null;
    }
}
