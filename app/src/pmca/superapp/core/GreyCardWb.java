package pmca.superapp.core;

/**
 * Grey-card white balance (07 G6). Plain JVM, tested in CoreTests; our own method and numbers.
 *
 * The live frame is already white-balanced by the camera, so it cannot tell the scene's colour
 * temperature on its own. Instead this is a closed loop: set a temperature (and G-M shift), measure
 * what cast is left on the grey card in the centre of the frame, correct, repeat until the card is
 * neutral (usually 2–4 rounds).
 *
 *  - Amber-blue residual: ln(R/B) of the linear patch mean. In mireds (10^6 / K) the camera's
 *    response is close to linear, so the next setting is mired + MIRED_PER_LN · ln(R/B): a bluish card
 *    (R < B) lowers the mired, i.e. raises K, which makes the picture warmer.
 *  - Green-magenta residual: ln(G / √(R·B)); a green card moves G-M towards magenta.
 *
 * ⚠ MIRED_PER_LN, GM_PER_LN and the sign of G-M on the body are first guesses; the loop converges even
 * when they are off by a factor of two (DAMPING), and the camera session calibrates them.
 */
public final class GreyCardWb {
    private GreyCardWb() {}

    /** Mired change per unit of ln(R/B). Blackbody 3000 K → 6500 K: ~180 mired for ln(R/B) ≈ 1.05 in linear sRGB. ⚠ */
    public static final double MIRED_PER_LN = 170;
    /** G-M steps per unit of ln(G/√(RB)). ⚠ Sony's step size is not documented. */
    public static final double GM_PER_LN = 25;
    /** Fraction of the computed correction applied each round: stable when the scales are off. */
    public static final double DAMPING = 0.8;
    /** Residuals below these count as neutral (≈ 2 %: one 8-bit step at mid grey, one 100 K step at 5500 K). */
    public static final double DONE_AB = 0.02, DONE_GM = 0.02;
    /** Side of the centre square, as a fraction of the shorter frame side. */
    public static final double PATCH = 0.10;

    /** Linear-light mean of the centre patch, 0..1 per channel, plus how usable it is. */
    public static final class Patch {
        public final double r, g, b;
        /** null when usable; otherwise why not (bilingual). */
        public final String problem;
        Patch(double r, double g, double b, String problem) { this.r = r; this.g = g; this.b = b; this.problem = problem; }
    }

    /** One round's result: the settings to write next, and whether the card already reads neutral. */
    public static final class Step {
        public final int kelvin, gm;
        public final boolean done;
        public final double ab, green; // residuals that were measured
        Step(int kelvin, int gm, boolean done, double ab, double green) { this.kelvin = kelvin; this.gm = gm; this.done = done; this.ab = ab; this.green = green; }
    }

    /** sRGB 8-bit → linear 0..1. */
    public static double linear(int c8) {
        double c = c8 / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** Mean of the centre square of an ARGB frame (row-major, w×h). */
    public static Patch measure(int[] argb, int w, int h) {
        int side = Math.max(2, (int) Math.round(Math.min(w, h) * PATCH));
        int x0 = (w - side) / 2, y0 = (h - side) / 2;
        double r = 0, g = 0, b = 0;
        int clipped = 0, n = 0;
        for (int y = y0; y < y0 + side; y++) {
            for (int x = x0; x < x0 + side; x++) {
                int c = argb[y * w + x];
                int cr = (c >> 16) & 0xFF, cg = (c >> 8) & 0xFF, cb = c & 0xFF;
                if (cr >= 250 || cg >= 250 || cb >= 250) clipped++;
                r += linear(cr); g += linear(cg); b += linear(cb);
                n++;
            }
        }
        r /= n; g /= n; b /= n;
        String problem = null;
        double y = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        if (clipped > n / 20) problem = Lang.t("Card is clipped: lower the exposure", "Kart patlamış: pozu düşür");
        else if (y < 0.02) problem = Lang.t("Card is too dark: raise the exposure", "Kart çok karanlık: pozu artır");
        else if (Math.abs(Math.log(r / b)) > 0.9 || Math.abs(Math.log(g / Math.sqrt(r * b))) > 0.6)
            problem = Lang.t("Centre is not grey: fill the middle with the card", "Orta gri değil: kartı ortaya doldur");
        return new Patch(r, g, b, problem);
    }

    /**
     * Next settings from the current ones and the measured patch. Temperature is rounded to the body's
     * step and clamped to its range; G-M to its range.
     */
    public static Step next(int kelvin, int gm, Patch p, int kMin, int kMax, int kStep, int gmMin, int gmMax) {
        double ab = Math.log(p.r / p.b);
        double green = Math.log(p.g / Math.sqrt(p.r * p.b));
        boolean done = Math.abs(ab) < DONE_AB && Math.abs(green) < DONE_GM;
        if (done) return new Step(kelvin, gm, true, ab, green);
        double mired = 1e6 / kelvin + DAMPING * MIRED_PER_LN * ab;
        int k = (int) Math.round(1e6 / Math.max(mired, 1e6 / 50000.0));
        if (kStep > 1) k = (int) Math.round(k / (double) kStep) * kStep;
        k = Math.max(kMin, Math.min(kMax, k));
        int g = gm - (int) Math.round(DAMPING * GM_PER_LN * green); // green card → towards magenta (negative) ⚠
        g = Math.max(gmMin, Math.min(gmMax, g));
        return new Step(k, g, false, ab, green);
    }

    /** True when another round would not change anything: the body's steps or range are the limit. */
    public static boolean stuck(int kelvin, int gm, Step s) { return !s.done && s.kelvin == kelvin && s.gm == gm; }
}
