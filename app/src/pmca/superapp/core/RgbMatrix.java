package pmca.superapp.core;

/**
 * Hardware 3×3 colour matrix (07 G1): "rgb-matrix-mode" + "rgb-matrix", applied in the ISP, so it
 * costs nothing per frame. Plain JVM.
 *
 * Firmware (a6000 3.21, a6500 1.06, CameraEx.setRGBMatrix): 9 integers, row-major, written as
 * "m00,m01,…,m22"; setRGBMatrix(null) writes mode=false and nine zeros. The setter checks only the
 * count, no range. Scale: 1024 = 1.0 (JPEGCAM writes percent × 10.24; method only).
 * ⚠ Range, live-view effect and order against Creative Style / Picture Effect: verify on the body.
 *
 * Output R = (m00·R + m01·G + m02·B) / 1024, and so on. A row summing to 1024 keeps grey grey.
 */
public final class RgbMatrix {
    private RgbMatrix() {}

    public static final String K_MODE = "rgb-matrix-mode";
    public static final String K_MATRIX = "rgb-matrix";
    public static final int ONE = 1024;
    /** Accepted value range per cell. ⚠ A guess (±2.0); the body may clamp or refuse earlier. */
    public static final int LIMIT = 2048;

    public static final int[] IDENTITY = {ONE, 0, 0, 0, ONE, 0, 0, 0, ONE};

    /** 9 integers, or null if the text is not exactly that. */
    public static int[] parse(String s) {
        if (s == null) return null;
        String[] p = s.split(",");
        if (p.length != 9) return null;
        int[] m = new int[9];
        try {
            for (int i = 0; i < 9; i++) m[i] = Integer.parseInt(p[i].trim());
        } catch (NumberFormatException e) {
            return null;
        }
        return m;
    }

    public static String format(int[] m) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < m.length; i++) {
            if (i > 0) b.append(',');
            b.append(m[i]);
        }
        return b.toString();
    }

    /** Copy with every cell inside ±LIMIT; null stays null. */
    public static int[] clamp(int[] m) {
        if (m == null) return null;
        int[] o = new int[9];
        for (int i = 0; i < 9; i++) o[i] = Math.max(-LIMIT, Math.min(LIMIT, m[i]));
        return o;
    }

    public static int rowSum(int[] m, int row) { return m[row * 3] + m[row * 3 + 1] + m[row * 3 + 2]; }

    /** Saturation s around Rec.601 luma (1 = unchanged, 0 = grey); rows sum to 1024. */
    public static int[] saturation(double s) {
        double[] w = {0.299, 0.587, 0.114};
        int[] m = new int[9];
        for (int r = 0; r < 3; r++) {
            int sum = 0;
            for (int c = 0; c < 3; c++) {
                double v = (1 - s) * w[c] + (r == c ? s : 0);
                m[r * 3 + c] = (int) Math.round(v * ONE);
                sum += m[r * 3 + c];
            }
            m[r * 3 + r] += ONE - sum; // rounding: keep grey exact
        }
        return m;
    }

    /** Ready-made matrices: our own numbers, not copied from any app. */
    public static final class Preset {
        public final String en, tr;
        public final int[] m;
        Preset(String en, String tr, int[] m) { this.en = en; this.tr = tr; this.m = m; }
        public String label() { return Lang.t(en, tr); }
    }

    public static final Preset[] PRESETS = {
            new Preset("Neutral", "Nötr", IDENTITY),
            new Preset("Warm", "Sıcak", new int[]{1080, 0, 0, 0, ONE, 0, 0, 0, 960}),
            new Preset("Cool", "Soğuk", new int[]{970, 0, 0, 0, ONE, 0, 0, 0, 1090}),
            new Preset("Muted (70 %)", "Soluk (%70)", saturation(0.7)),
            new Preset("Rich (125 %)", "Canlı (%125)", saturation(1.25)),
            new Preset("Teal & orange", "Teal & turuncu", new int[]{1100, -40, -36, -20, 1060, -16, -60, 60, ONE}),
    };
}
