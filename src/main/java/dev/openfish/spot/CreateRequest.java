package dev.openfish.spot;

import java.util.Locale;
import java.util.regex.Pattern;

public record CreateRequest(Integer radius, SpotShape shape, String name) {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,24}");

    /**
     * Accepts both radius=5 and --radius=5, plus the spaced form --radius 5.
     */
    public static CreateRequest parse(String input, int maxRadius) {
        Integer radius = null;
        SpotShape shape = null;
        String name = null;

        if (input != null && !input.isBlank()) {
            String[] tokens = input.trim().split("\\s+");
            for (int index = 0; index < tokens.length; index++) {
                String token = tokens[index];
                if (token.startsWith("--")) {
                    token = token.substring(2);
                }
                String key;
                String value;
                int equals = token.indexOf('=');
                if (equals >= 0) {
                    key = token.substring(0, equals);
                    value = token.substring(equals + 1);
                } else {
                    key = token;
                    if (index + 1 >= tokens.length) {
                        throw new IllegalArgumentException("missing value for " + key);
                    }
                    value = tokens[++index];
                }
                if (key.isBlank()) {
                    throw new IllegalArgumentException("empty option name");
                }
                switch (key.toLowerCase(Locale.ROOT)) {
                    case "radius", "r" -> {
                        try {
                            radius = Integer.parseInt(value);
                        } catch (NumberFormatException exception) {
                            throw new IllegalArgumentException("radius must be a whole number");
                        }
                        if (radius < 1 || radius > maxRadius) {
                            throw new IllegalArgumentException("radius must be between 1 and " + maxRadius);
                        }
                    }
                    case "shape", "s" -> {
                try {
                    shape = SpotShape.parse(value);
                } catch (IllegalArgumentException exception) {
                    throw new IllegalArgumentException("shape must be circle, sphere, square, or cube");
                }
            }
                    case "name", "n" -> {
                        if (!NAME.matcher(value).matches()) {
                            throw new IllegalArgumentException("names may only use letters, numbers, underscores, and dashes (1-24 characters)");
                        }
                        name = value;
                    }
                    default -> throw new IllegalArgumentException("unknown option: " + key);
                }
            }
        }

        if (radius == null) {
            if (shape != null && shape != SpotShape.FLOOD) {
                throw new IllegalArgumentException("radius is required when shape is " + shape.displayName().toLowerCase(Locale.ROOT));
            }
            shape = SpotShape.FLOOD;
        } else if (shape == null) {
            shape = SpotShape.CIRCLE;
        } else if (shape == SpotShape.FLOOD) {
            throw new IllegalArgumentException("omit radius to flood-fill connected water");
        }

        return new CreateRequest(radius, shape, name);
    }
}
