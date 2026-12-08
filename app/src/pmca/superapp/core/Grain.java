package pmca.superapp.core;

/**
 * Mono film grain from the pixel's position (docs/specs/develop.md §3): integer-only, so the camera
 * (tile by tile) and Darkroom[01] Remote (many threads) produce the same picture. Plain JVM, unit-tested.
 */
public final class Grain {
    private Grain() {}

    /** MurmurHash3 fmix32; Java int multiplication wraps like uint32. */
    static int fmix32(int h) {
        h ^= h >>> 16;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        h *= 0xC2B2AE35;
        h ^= h >>> 16;
        return h;
    }

    /** 0xRRGGBB (alpha kept) at (x, y) of the whole picture, amount 0…100, seed as uint32 bits. */
    public static int apply(int rgb, int x, int y, int amount, int seed) {
        if (amount <= 0) return rgb;
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int luma = (54 * r + 183 * g + 19 * b) >> 8;
        int w = 255 - Math.abs(2 * luma - 255);
        int h = fmix32((x * 0x9E3779B1) ^ (y * 0x85EBCA77) ^ (seed * 0xC2B2AE3D));
        int n = (h & 0xFFFF) - 32768;
        long delta = ((long) n * amount * w * 16) / 835584000L; // Java long division truncates toward zero
        int d = (int) delta;
        return (rgb & 0xFF000000) | (clamp(r + d) << 16) | (clamp(g + d) << 8) | clamp(b + d);
    }

    private static int clamp(int v) { return v < 0 ? 0 : v > 255 ? 255 : v; }
}
