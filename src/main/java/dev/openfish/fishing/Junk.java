package dev.openfish.fishing;

/** A rolled piece of junk: what it is, what it is worth and when it was fished up. */
public record Junk(
        JunkType type,
        int value,
        String spotName,
        long caughtAt
) {
}
