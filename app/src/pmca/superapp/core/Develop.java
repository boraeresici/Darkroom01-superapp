package pmca.superapp.core;

import java.util.Map;

/**
 * Develop settings and the per-row work (docs/specs/develop.md; prd/07 G4 option A). The platform side
 * decodes a band of rows (BitmapRegionDecoder, API 10), passes them here and writes a copy; the original
 * is never changed. Rows carry their y in the whole picture, so grain does not depend on the band size.
 * Plain JVM, unit-tested. ⚠ Speed on a6500 (24 MP < 5 s/frame) is the G4 decision gate, measured on the body.
 */
public final class Develop {
    public static final String K_LUT = "develop.lut", K_STRENGTH = "develop.strength", K_GRAIN = "develop.grain", K_SEED = "develop.seed";
    /** LUT files live here on the card (user's own; the app ships none). */
    public static final String LUT_DIR = "DARKROOM/LUTS";

    public static final class Settings {
        /** File name under LUT_DIR, null = no LUT. */
        public final String lut;
        public final int strength, grain, seed;

        public Settings(String lut, int strength, int grain, int seed) {
            this.lut = lut == null || lut.trim().length() == 0 ? null : lut.trim();
            this.strength = clamp(strength, 0, 100);
            this.grain = clamp(grain, 0, 100);
            this.seed = seed;
        }

        /** Nothing to do: no LUT (or strength 0) and no grain. */
        public boolean isNoop() { return (lut == null || strength == 0) && grain == 0; }

        /** From develop.* keys; defaults strength 100, grain 0, seed 1. A LUT name with a path part is refused (null). */
        public static Settings from(Map<String, String> m) {
            String lut = m.get(K_LUT);
            if (lut != null && (lut.indexOf('/') >= 0 || lut.indexOf('\\') >= 0 || lut.startsWith("."))) lut = null;
            return new Settings(lut, num(m.get(K_STRENGTH), 100), num(m.get(K_GRAIN), 0), (int) numL(m.get(K_SEED), 1));
        }
    }

    private Develop() {}

    /**
     * One row in place: pixels {@code px[off .. off+width)} are row y of the picture. lut may be null.
     */
    public static void row(int[] px, int off, int width, int y, Lut3D lut, Settings s) {
        boolean useLut = lut != null && s.strength > 0;
        for (int x = 0; x < width; x++) {
            int p = px[off + x];
            if (useLut) p = lut.apply(p, s.strength);
            if (s.grain > 0) p = Grain.apply(p, x, y, s.grain, s.seed);
            px[off + x] = p;
        }
    }

    /** Rows per band so that one band of ARGB ints stays under maxBytes (at least 1). */
    public static int bandRows(int width, long maxBytes) {
        if (width <= 0) return 1;
        long rows = maxBytes / (4L * width);
        return (int) Math.max(1, Math.min(Integer.MAX_VALUE, rows));
    }

    /** "DSC01234.JPG" → "DSC01234_D.JPG": the developed copy next to the original, never over it. */
    public static String copyName(String original) {
        int dot = original.lastIndexOf('.');
        return dot > 0 ? original.substring(0, dot) + "_D" + original.substring(dot) : original + "_D";
    }

    private static int clamp(int v, int lo, int hi) { return v < lo ? lo : v > hi ? hi : v; }

    private static int num(String s, int def) {
        if (s == null) return def;
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return def; }
    }

    private static long numL(String s, long def) {
        if (s == null) return def;
        try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return def; }
    }
}
