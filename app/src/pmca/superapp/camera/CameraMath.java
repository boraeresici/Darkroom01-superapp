package pmca.superapp.camera;

/**
 * Shutter-speed table and small exposure helpers. The 1/3-stop table follows BetterManual's
 * CameraUtil.SHUTTER_SPEEDS (MIT, © 2016 Martin Tofall), extended down to 1/4000 and kept as
 * {numerator, denominator}. Plain JVM.
 */
public final class CameraMath {
    private CameraMath() {}

    public static final int BULB_NUM = 65535;

    /** Fastest to slowest, 1/3-stop steps. */
    public static final int[][] SHUTTER = {
            {1, 4000}, {1, 3200}, {1, 2500}, {1, 2000}, {1, 1600}, {1, 1250}, {1, 1000}, {1, 800},
            {1, 640}, {1, 500}, {1, 400}, {1, 320}, {1, 250}, {1, 200}, {1, 160}, {1, 125},
            {1, 100}, {1, 80}, {1, 60}, {1, 50}, {1, 40}, {1, 30}, {1, 25}, {1, 20}, {1, 15},
            {1, 13}, {1, 10}, {1, 8}, {1, 6}, {1, 5}, {1, 4}, {1, 3}, {10, 25}, {1, 2}, {10, 16},
            {4, 5}, {1, 1}, {13, 10}, {16, 10}, {2, 1}, {25, 10}, {16, 5}, {4, 1}, {5, 1}, {6, 1},
            {8, 1}, {10, 1}, {13, 1}, {15, 1}, {20, 1}, {25, 1}, {30, 1},
    };

    /**
     * Values for ParametersModifier.setAutoShutterSpeedLowLimit (wire key "auto-shutter-low-limit"),
     * index-aligned with {@link #SHUTTER}. From BetterManual CameraUtil.MIN_SHUTTER_VALUES (MIT,
     * © 2016 Martin Tofall); measured on a body, "values actually do not need to be exact".
     * Fixed: index 45 (8") was 845956 in the original, a missing digit (the table grows ×1.25 per
     * step there: 6763136 → 8459560 → 10567481). The firmware passes the int through unchanged
     * (CameraEx.java), so its unit is not documented. ⚠ Verify on the body.
     */
    public static final int[] MIN_SHUTTER_RAW = {
            1, 276, 347, 437, 551, 693, 873, 1101, 1385, 1743, 2202, 2771, 3486, 4404, 5540, 6972, 8808,
            11081, 13945, 17617, 22162, 27888, 35232, 44321, 55777, 70465, 93451, 116628, 145553, 181652,
            226703, 282927, 354560, 446220, 563719, 709135, 892421, 1127429, 1418242, 1784846,
            2770094, 3462657, 4328353, 5410477, 6763136, 8459560, 10567481, 13209387, 16511770,
            20639744, 25799712, 32249672,
    };

    /** Index into {@link #SHUTTER} of the table value closest to {@code raw} (log scale); -1 if raw <= 0. */
    public static int minShutterIndex(int raw) {
        if (raw <= 0) return -1;
        int best = 0;
        double lr = Math.log(raw), bd = Double.MAX_VALUE;
        for (int i = 0; i < MIN_SHUTTER_RAW.length; i++) {
            double d = Math.abs(Math.log(MIN_SHUTTER_RAW[i]) - lr);
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    /** "1/250" style label of a low-limit raw value. */
    public static String formatMinShutter(int raw) {
        int i = minShutterIndex(raw);
        return i < 0 ? "?" : formatShutter(SHUTTER[i]);
    }

    public static int shutterIndex(int[] ss) {
        if (ss == null) return -1;
        for (int i = 0; i < SHUTTER.length; i++) if (SHUTTER[i][0] == ss[0] && SHUTTER[i][1] == ss[1]) return i;
        return -1;
    }

    public static boolean isBulb(int[] ss) { return ss != null && ss[0] == BULB_NUM; }

    public static String formatShutter(int[] ss) {
        if (ss == null) return "?";
        int n = ss[0], d = ss[1];
        if (n == BULB_NUM) return "BULB";
        if (d == 0) return "?";
        if (n == 1 && d > 2) return "1/" + d;
        if (n % d == 0) return (n / d) + "\"";
        return String.format("%.1f\"", (float) n / d);
    }

    /** Shutter duration in ms (BULB → -1). */
    public static long shutterMs(int[] ss) {
        if (ss == null || ss[1] == 0 || isBulb(ss)) return -1;
        return Math.round(1000.0 * ss[0] / ss[1]);
    }

    /** "500 rule": longest exposure in seconds without visible star trails (full-frame equivalent). */
    public static double rule500(double focalMm, double cropFactor) {
        if (focalMm <= 0) return 0;
        return 500.0 / (focalMm * cropFactor);
    }

    /**
     * Simplified NPF rule (F. Michaud, Société Astronomique de France): longest exposure in seconds
     * for pinpoint stars. focalMm is the real focal length, pitchUm the sensor pixel pitch.
     */
    public static double npf(double focalMm, double fNumber, double pitchUm) {
        if (focalMm <= 0 || fNumber <= 0) return 0;
        return (35.0 * fNumber + 30.0 * pitchUm) / focalMm;
    }

    /** Index of the slowest {@link #SHUTTER} entry not longer than {@code seconds} (0 if all are longer). */
    public static int shutterIndexAtMost(double seconds) {
        int best = 0;
        for (int i = 0; i < SHUTTER.length; i++) if ((double) SHUTTER[i][0] / SHUTTER[i][1] <= seconds + 1e-9) best = i;
        return best;
    }

    /**
     * Hand-held shutter limit 1 / (crop × focal), shifted by whole stops (+1 = twice as fast). The
     * rule and the stop shift follow OM-Kamera's AutoIso.limit() (MIT, © 2026 Dennis Deutschkämer,
     * app/licenses/om-kamera.txt); there it drives a software ISO loop, here it sets the body's own
     * ISO AUTO low limit. 0 when the focal length is unknown.
     */
    public static double handheldLimit(double focalMm, double crop, int stops) {
        if (focalMm <= 0 || crop <= 0) return 0;
        return 1.0 / (crop * focalMm) / Math.pow(2, stops);
    }

    /** {@link #MIN_SHUTTER_RAW} value for a hand-held limit: the slowest table speed not longer than it. */
    public static int minShutterRawFor(double seconds) {
        return MIN_SHUTTER_RAW[shutterIndexAtMost(seconds)];
    }

    /**
     * Focal length in mm from the raw value the body reports (LensInfo / FocalLengthChangeListener).
     * ⚠ The unit is not documented: assumed mm, with values above 1000 taken as 1/100 mm. The Astro
     * page shows the raw value so this can be checked with a known lens.
     */
    public static double focalMm(int raw) {
        if (raw <= 0) return 0;
        return raw > 1000 ? raw / 100.0 : raw;
    }

    /** Bracket order around 0: 0, -1, +1, -2, +2, ... (count values). */
    public static int[] bracketOffsets(int count) {
        int[] o = new int[count];
        for (int i = 1; i < count; i++) o[i] = (i % 2 == 1) ? -((i + 1) / 2) : (i / 2);
        return o;
    }

    /** "1:05:03" / "05:03" / "3.5s". */
    public static String formatDuration(long ms) {
        if (ms < 0) return "∞";
        if (ms < 10000) return String.format("%.1fs", ms / 1000.0);
        long s = ms / 1000, h = s / 3600, m = (s / 60) % 60, sec = s % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, sec) : String.format("%02d:%02d", m, sec);
    }
}
