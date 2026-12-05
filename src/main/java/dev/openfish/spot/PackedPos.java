package dev.openfish.spot;

/**
 * Packs x/z into 26 bits and y into 12 bits. OpenFish only stores cells it has
 * already walked, so the standard Minecraft world limits fit comfortably.
 */
public final class PackedPos {
    private PackedPos() {
    }

    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38)
                | ((long) (z & 0x3FFFFFF) << 12)
                | (y & 0xFFF);
    }

    public static int x(long packed) {
        return signExtend26((int) (packed >> 38));
    }

    public static int z(long packed) {
        return signExtend26((int) ((packed >> 12) & 0x3FFFFFF));
    }

    private static int signExtend26(int value) {
        int masked = value & 0x3FFFFFF;
        return (masked & 0x2000000) != 0 ? masked - 0x4000000 : masked;
    }

    public static int y(long packed) {
        int value = (int) (packed & 0xFFF);
        return value >= 2048 ? value - 4096 : value;
    }
}
