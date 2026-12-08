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
 * Layers, bottom to top: colour map (false colour or EL Zone, opaque, replaces the picture),
 * zebra stripes, peaking.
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

    /** Colour map choices: none, false colour (IRE bands), EL Zone (stops from 18 % grey). */
    public static final int MAP_OFF = 0, MAP_FALSE = 1, MAP_EL_ZONE = 2;
    private static final String[] MAP_LABELS_EN = {"Off", "False colour", "EL Zone"};
    private static final String[] MAP_LABELS_TR = {"Kapalı", "False color", "EL Zone"};

    public static String mapLabel(int i) { return Lang.t(MAP_LABELS_EN, MAP_LABELS_TR)[clamp(i, MAP_LABELS_EN.length)]; }

    /**
     * EL Zone colours, one per stop from -6 to +3 around 18 % grey, then clipped. A JPEG frame holds only
     * about 2.5 stops above grey (sRGB 1.0 / 0.18), so the scale ends there; the camera's own tone curve
     * bends this a little (⚠ compare with a grey card on the body).
     */
    static final int[] EL_STOP_COLORS = {
            0xFF1A0024, // -6 and below: near black, purple tint
            0xFF3A0070, // -5
            0xFF0020A0, // -4
            0xFF0060FF, // -3
            0xFF00A0C0, // -2
            0xFF00A040, // -1
            0xFF808080, //  0: 18 % grey
            0xFF90C000, // +1
            0xFFFFE000, // +2
            0xFFFF9000, // +3 (top of a JPEG)
    };
    public static final int EL_CLIPPED = 0xFFFF0000;
    public static final int EL_MIN_STOP = -6;
    /** EL Zone colour per luma value, built once. */
    static final int[] EL_ZONE = new int[256];
    /** Stop (rounded, -6…+3) per luma value; 99 = clipped. */
    static final int[] EL_STOP = new int[256];

    static {
        for (int y = 0; y < 256; y++) {
            if (y >= 250) { EL_STOP[y] = 99; EL_ZONE[y] = EL_CLIPPED; continue; }
            double v = y / 255.0;
            double lin = v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
            int stop = lin <= 0 ? EL_MIN_STOP : (int) Math.round(Math.log(lin / 0.18) / Math.log(2));
            stop = Math.max(EL_MIN_STOP, Math.min(EL_MIN_STOP + EL_STOP_COLORS.length - 1, stop));
            EL_STOP[y] = stop;
            EL_ZONE[y] = EL_STOP_COLORS[stop - EL_MIN_STOP];
        }
    }

    /** Stop from 18 % grey for a luma value (-6…+3), 99 when clipped. */
    public static int elStop(int y) { return EL_STOP[y < 0 ? 0 : y > 255 ? 255 : y]; }

    /** Opaque EL Zone colour for a luma value. */
    public static int elZone(int y) { return EL_ZONE[y < 0 ? 0 : y > 255 ? 255 : y]; }

    public static final class Settings {
        /** Luma threshold 1..255, 0 = off. */
        public int zebraLuma;
        /** Edge threshold, 0 = off. */
        public int peakThreshold;
        public int peakColor = PEAK_COLORS[0];
        public boolean falseColor;
        /** EL Zone map; wins over falseColor when both are set. */
        public boolean elZone;

        public boolean any() { return zebraLuma > 0 || peakThreshold > 0 || falseColor || elZone; }

        public static Settings of(int zebraIdx, int peakIdx, int peakColorIdx, boolean falseColor) {
            return of(zebraIdx, peakIdx, peakColorIdx, falseColor ? MAP_FALSE : MAP_OFF);
        }

        /** colorMap: MAP_OFF, MAP_FALSE or MAP_EL_ZONE. */
        public static Settings of(int zebraIdx, int peakIdx, int peakColorIdx, int colorMap) {
            Settings s = new Settings();
            s.zebraLuma = zebraLuma(ZEBRA_IRE[clamp(zebraIdx, ZEBRA_IRE.length)]);
            s.peakThreshold = PEAK_THRESHOLD[clamp(peakIdx, PEAK_THRESHOLD.length)];
            s.peakColor = PEAK_COLORS[clamp(peakColorIdx, PEAK_COLORS.length)];
            s.falseColor = colorMap == MAP_FALSE;
            s.elZone = colorMap == MAP_EL_ZONE;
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
        boolean fc = s.falseColor, el = s.elZone;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            boolean inner = y > 0 && y < h - 1;
            for (int x = 0; x < w; x++) {
                int i = row + x;
                int l = luma[i];
                int o = el ? EL_ZONE[l] : fc ? falseColor(l) : 0;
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
