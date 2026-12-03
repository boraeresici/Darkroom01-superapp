/*
 * Zebra and focus peaking adapted from OM-Kamera LiveAnalysis.analyse / luma
 * (https://github.com/rony-x2/OM-Kamera @ c059200).
 * Copyright (c) 2026 Dennis Deutschkämer. MIT License, see app/licenses/om-kamera.txt.
 * Changes: luma computed once per pixel, false colour added, settings tables, no Android types.
 */
package pmca.superapp.core;

/**
 * Exposure and focus aids computed from a decoded live-view frame (ARGB pixels). Pure Java: the
 * Android side decodes the JPEG and turns {@code out} into a bitmap the HUD stretches over the view.
 *
 * Layers, bottom to top: false colour (opaque, replaces the picture), zebra stripes, peaking.
 * Pixels without a mark are transparent (0).
 */
public final class LiveAnalysis {
    private LiveAnalysis() {}

    /** Zebra choices in IRE (percent of white); 0 = off. */
    public static final int[] ZEBRA_IRE = {0, 70, 80, 90, 95, 100};
    /** Peaking choices as edge thresholds (|dx| + |dy| of luma, 0..1020); 0 = off. ⚠ tune on the body. */
    public static final int[] PEAK_THRESHOLD = {0, 120, 80, 50};
    private static final String[] PEAK_LABELS_EN = {"Off", "Low", "Mid", "High"};
    private static final String[] PEAK_LABELS_TR = {"Kapalı", "Az", "Orta", "Çok"};
    public static final int[] PEAK_COLORS = {0xFFFF2020, 0xFFFFE000, 0xFFFFFFFF, 0xFF20A0FF};
    private static final String[] PEAK_COLOR_LABELS_EN = {"Red", "Yellow", "White", "Blue"};
    private static final String[] PEAK_COLOR_LABELS_TR = {"Kırmızı", "Sarı", "Beyaz", "Mavi"};

    public static String peakLabel(int i) { return Lang.t(PEAK_LABELS_EN, PEAK_LABELS_TR)[clamp(i, PEAK_THRESHOLD.length)]; }

    public static String peakColorLabel(int i) { return Lang.t(PEAK_COLOR_LABELS_EN, PEAK_COLOR_LABELS_TR)[clamp(i, PEAK_COLORS.length)]; }

    public static final int ZEBRA_COLOR = 0xC0FFFFFF;

    /** False colour bands: upper IRE bound (exclusive) and colour; luma outside every band is drawn grey. */
    static final int[][] FALSE_BANDS = {
            // {from IRE, to IRE (exclusive), ARGB}
            {0, 3, 0xFF7A00C8},    // crushed black: purple
            {3, 10, 0xFF2050FF},   // deep shadow: blue
            {38, 46, 0xFF30B040},  // middle grey (18 %): green
            {52, 60, 0xFFFF80C0},  // one stop over grey / skin: pink
            {90, 97, 0xFFFFE000},  // near white: yellow
            {97, 101, 0xFFFF2020}, // clipped: red
    };

    public static final class Settings {
        /** Luma threshold 1..255, 0 = off. */
        public int zebraLuma;
        /** Edge threshold, 0 = off. */
        public int peakThreshold;
        public int peakColor = PEAK_COLORS[0];
        public boolean falseColor;

        public boolean any() { return zebraLuma > 0 || peakThreshold > 0 || falseColor; }

        public static Settings of(int zebraIdx, int peakIdx, int peakColorIdx, boolean falseColor) {
            Settings s = new Settings();
            s.zebraLuma = zebraLuma(ZEBRA_IRE[clamp(zebraIdx, ZEBRA_IRE.length)]);
            s.peakThreshold = PEAK_THRESHOLD[clamp(peakIdx, PEAK_THRESHOLD.length)];
            s.peakColor = PEAK_COLORS[clamp(peakColorIdx, PEAK_COLORS.length)];
            s.falseColor = falseColor;
            return s;
        }
    }

    private static int clamp(int i, int n) { return i < 0 ? 0 : (i >= n ? n - 1 : i); }

    /** IRE → luma threshold. 100 IRE means "clipped", so it starts a little below 255. */
    public static int zebraLuma(int ire) {
        if (ire <= 0) return 0;
        if (ire >= 100) return 250;
        return (ire * 255 + 50) / 100;
    }

    public static String zebraLabel(int idx) {
        int ire = ZEBRA_IRE[clamp(idx, ZEBRA_IRE.length)];
        return ire == 0 ? Lang.t("Off", "Kapalı") : Lang.t(ire + " %", "%" + ire);
    }

    /** Rec. 601 luma of an ARGB pixel, 0..255 (OM-Kamera). */
    public static int luma(int c) {
        return (((c >> 16) & 0xFF) * 77 + ((c >> 8) & 0xFF) * 150 + (c & 0xFF) * 29) >> 8;
    }

    /** Opaque false colour for a luma value. */
    public static int falseColor(int y) {
        int ire = (y * 100 + 127) / 255;
        for (int[] b : FALSE_BANDS) if (ire >= b[0] && ire < b[1]) return b[2];
        int g = y * 3 / 4; // slightly darker grey, so the bands stand out
        return 0xFF000000 | (g << 16) | (g << 8) | g;
    }

    /**
     * Fills {@code out} (w × h ARGB) with the overlay for {@code px}. {@code luma} is scratch space of
     * the same size. Zebra: diagonal stripes where luma ≥ the threshold. Peaking: pixels whose
     * horizontal plus vertical luma difference exceeds the threshold.
     */
    public static void analyse(int[] px, int[] luma, int[] out, int w, int h, Settings s) {
        int n = w * h;
        for (int i = 0; i < n; i++) luma[i] = luma(px[i]);
        int zebra = s.zebraLuma, peak = s.peakThreshold, pc = s.peakColor;
        boolean fc = s.falseColor;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            boolean inner = y > 0 && y < h - 1;
            for (int x = 0; x < w; x++) {
                int i = row + x;
                int l = luma[i];
                int o = fc ? falseColor(l) : 0;
                if (zebra > 0 && l >= zebra && ((x + y) & 6) < 3) o = ZEBRA_COLOR;
                if (peak > 0 && inner && x > 0 && x < w - 1) {
                    int gx = luma[i + 1] - luma[i - 1];
                    int gy = luma[i + w] - luma[i - w];
                    if ((gx < 0 ? -gx : gx) + (gy < 0 ? -gy : gy) > peak) o = pc;
                }
                out[i] = o;
            }
        }
    }
}
