package dev.openfish.beta.scene;

/** Progress values are 0..1, or negative when the scene has no meter. */
public record UiProfile(
        String name,
        String badge,
        String badgeColor,
        String levelLine,
        double progress,
        String progressLabel,
        String metaLine,
        String modelLine
) {
}
