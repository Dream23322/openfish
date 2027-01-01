package dev.openfish.beta.scene;

public record UiRect(double x, double y, double w, double h) {
    public double right() {
        return x + w;
    }

    public double bottom() {
        return y + h;
    }

    public double centerX() {
        return x + w / 2.0;
    }

    public double centerY() {
        return y + h / 2.0;
    }

    public boolean contains(double px, double py) {
        return px >= x && py >= y && px <= right() && py <= bottom();
    }

    public UiRect inset(double dx, double dy) {
        return new UiRect(x + dx, y + dy, Math.max(1, w - dx * 2), Math.max(1, h - dy * 2));
    }
}
