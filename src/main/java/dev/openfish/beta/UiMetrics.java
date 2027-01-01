package dev.openfish.beta;

/** Canvas-to-world constants for the beta panel. */
public final class UiMetrics {
    public static final double CANVAS_W = 1280;
    public static final double CANVAS_H = 760;
    /** Width of the panel in blocks at scale 1. */
    public static final double WORLD_WIDTH = 4.8;
    public static final double PX = WORLD_WIDTH / CANVAS_W;

    public static final double MARGIN = 32;
    public static final double HEADER_H = 72;
    public static final double PROFILE_Y = 88;
    public static final double PROFILE_H = 112;
    public static final double GAP = 14;
    public static final int CARD_COLUMNS = 4;
    public static final int CARD_ROWS = 3;
    public static final int LIST_ROWS = 6;
    public static final double CARD_MAX_H = 176;
    public static final double ROW_MAX_H = 70;
    public static final double BUTTON_Y = 664;
    public static final double BUTTON_H = 40;
    public static final double FOOTER_Y = 712;

    private UiMetrics() {
    }
}
