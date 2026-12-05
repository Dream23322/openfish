package dev.openfish.spot;

import java.util.Locale;

public enum SpotShape {
    FLOOD("Flood"),
    CIRCLE("Circle"),
    SQUARE("Square");

    private final String displayName;

    SpotShape(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static SpotShape parse(String input) {
        String value = input.toLowerCase(Locale.ROOT);
        return switch (value) {
            case "flood", "connected", "water" -> FLOOD;
            case "circle", "round", "cylinder", "sphere" -> CIRCLE;
            case "square", "cube", "box", "cuboid" -> SQUARE;
            default -> throw new IllegalArgumentException("shape must be circle, sphere, square, or cube");
        };
    }
}
