package pmca.superapp.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.Locale;

/**
 * A 3D LUT from a {@code .cube} file, applied with tetrahedral interpolation (docs/specs/develop.md §1–2;
 * prd/07 G4 option A). The arithmetic is fixed by the spec so that Darkroom[01] Remote gets the same
 * picture; the shared vectors are in docs/specs/fixtures/develop. Plain JVM, unit-tested.
 * <p>The app never ships third-party LUTs: the user's own {@code .cube} comes from {@code DARKROOM/LUTS/}.
 */
public final class Lut3D {
    public static final int MIN_SIZE = 2, MAX_SIZE = 65;

    public final int n;
    public final String title;
    private final double[] dmin = {0, 0, 0}, dmax = {1, 1, 1};
    /** r, g, b per entry; entry (r, g, b) at index r + g*n + b*n*n. */
    private final double[] data;

    private Lut3D(int n, String title, double[] data) {
        this.n = n;
        this.title = title;
        this.data = data;
    }

    public static Lut3D parse(String text) {
        try {
            return parse(new StringReader(text));
        } catch (IOException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    /** Parses the spec's subset; IllegalArgumentException with a short reason for anything else. */
    public static Lut3D parse(Reader reader) throws IOException {
        BufferedReader in = new BufferedReader(reader);
        int n = -1, count = 0;
        String title = "";
        double[] dmin = {0, 0, 0}, dmax = {1, 1, 1};
        double[] data = null;
        String line;
        while ((line = in.readLine()) != null) {
            line = line.trim();
            if (line.length() == 0 || line.charAt(0) == '#') continue;
            String[] p = line.split("\\s+");
            String head = p[0];
            if (head.equals("LUT_3D_SIZE")) {
                n = intOf(p, 1);
                if (n < MIN_SIZE || n > MAX_SIZE) throw new IllegalArgumentException("LUT_3D_SIZE " + n + " out of range");
                data = new double[3 * n * n * n];
            } else if (head.equals("LUT_1D_SIZE")) {
                throw new IllegalArgumentException("1D LUT not supported");
            } else if (head.equals("DOMAIN_MIN")) {
                dmin = triple(p);
            } else if (head.equals("DOMAIN_MAX")) {
                dmax = triple(p);
            } else if (head.equals("TITLE")) {
                title = line.substring(5).trim().replace("\"", "");
            } else if (Character.isLetter(head.charAt(0))) {
                continue;
            } else {
                if (data == null) throw new IllegalArgumentException("data before LUT_3D_SIZE");
                if (p.length != 3) throw new IllegalArgumentException("bad data line: " + line);
                if (count >= n * n * n) throw new IllegalArgumentException("too many data lines");
                double[] v = triple(new String[] {"", p[0], p[1], p[2]});
                System.arraycopy(v, 0, data, count * 3, 3);
                count++;
            }
        }
        if (data == null) throw new IllegalArgumentException("no LUT_3D_SIZE");
        if (count != n * n * n) throw new IllegalArgumentException("expected " + (n * n * n) + " data lines, got " + count);
        for (int c = 0; c < 3; c++) if (!(dmax[c] > dmin[c])) throw new IllegalArgumentException("DOMAIN_MAX must exceed DOMAIN_MIN");
        Lut3D l = new Lut3D(n, title, data);
        System.arraycopy(dmin, 0, l.dmin, 0, 3);
        System.arraycopy(dmax, 0, l.dmax, 0, 3);
        return l;
    }

    private static int intOf(String[] p, int i) {
        if (p.length <= i) throw new IllegalArgumentException("missing number");
        try { return Integer.parseInt(p[i]); } catch (NumberFormatException e) { throw new IllegalArgumentException("bad number " + p[i]); }
    }

    private static double[] triple(String[] p) {
        if (p.length < 4) throw new IllegalArgumentException("need three numbers");
        double[] v = new double[3];
        for (int i = 0; i < 3; i++) {
            try { v[i] = Double.parseDouble(p[i + 1]); } catch (NumberFormatException e) { throw new IllegalArgumentException("bad number " + p[i + 1]); }
            if (Double.isNaN(v[i]) || Double.isInfinite(v[i])) throw new IllegalArgumentException("bad number " + p[i + 1]);
        }
        return v;
    }

    /** One pixel 0xRRGGBB (alpha kept) through the LUT at strength 0…100. */
    public int apply(int rgb, int strength) {
        int[] in = {(rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255};
        int ir = 0, ig = 0, ib = 0;
        double fr = 0, fg = 0, fb = 0;
        for (int c = 0; c < 3; c++) {
            double x = (in[c] / 255.0 - dmin[c]) / (dmax[c] - dmin[c]);
            if (x < 0) x = 0; else if (x > 1) x = 1;
            double s = x * (n - 1);
            int i = Math.min((int) Math.floor(s), n - 2);
            double f = s - i;
            if (c == 0) { ir = i; fr = f; } else if (c == 1) { ig = i; fg = f; } else { ib = i; fb = f; }
        }
        double w0, w1, w2, w3;
        int e1, e2;
        int nn = n * n;
        // e1/e2: entry offsets of the two middle corners (r=1, g=n, b=n*n)
        if (fr > fg && fg > fb) { w0 = 1 - fr; w1 = fr - fg; w2 = fg - fb; w3 = fb; e1 = 1; e2 = 1 + n; }
        else if (fr > fg && fr > fb) { w0 = 1 - fr; w1 = fr - fb; w2 = fb - fg; w3 = fg; e1 = 1; e2 = 1 + nn; }
        else if (fr > fg) { w0 = 1 - fb; w1 = fb - fr; w2 = fr - fg; w3 = fg; e1 = nn; e2 = 1 + nn; }
        else if (fb > fg) { w0 = 1 - fb; w1 = fb - fg; w2 = fg - fr; w3 = fr; e1 = nn; e2 = n + nn; }
        else if (fb > fr) { w0 = 1 - fg; w1 = fg - fb; w2 = fb - fr; w3 = fr; e1 = n; e2 = n + nn; }
        else { w0 = 1 - fg; w1 = fg - fr; w2 = fr - fb; w3 = fb; e1 = n; e2 = 1 + n; }
        int base = ir + ig * n + ib * nn;
        int p0 = base * 3, p1 = (base + e1) * 3, p2 = (base + e2) * 3, p3 = (base + 1 + n + nn) * 3;
        double k = strength / 100.0;
        int out = rgb & 0xFF000000;
        for (int c = 0; c < 3; c++) {
            double lut = w0 * data[p0 + c] + w1 * data[p1 + c] + w2 * data[p2 + c] + w3 * data[p3 + c];
            double v0 = in[c] / 255.0;
            double v = v0 + (lut - v0) * k;
            if (v < 0) v = 0; else if (v > 1) v = 1;
            out |= ((int) Math.floor(v * 255.0 + 0.5)) << (16 - 8 * c);
        }
        return out;
    }

    @Override public String toString() { return String.format(Locale.ROOT, "Lut3D(%d, \"%s\")", n, title); }
}
