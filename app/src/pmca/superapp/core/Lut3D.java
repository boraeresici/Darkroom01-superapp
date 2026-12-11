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
                int base = count * 3;
                for (int i = 0; i < 3; i++) {
                    double v;
                    try { v = Double.parseDouble(p[i]); } catch (NumberFormatException e) { throw new IllegalArgumentException("bad number " + p[i]); }
                    if (Double.isNaN(v) || Double.isInfinite(v)) throw new IllegalArgumentException("bad number " + p[i]);
                    data[base + i] = v;
                }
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
        int rIn = (rgb >> 16) & 255, gIn = (rgb >> 8) & 255, bIn = rgb & 255;
        double v0r = rIn / 255.0, v0g = gIn / 255.0, v0b = bIn / 255.0;
        double xr = (v0r - dmin[0]) / (dmax[0] - dmin[0]);
        if (xr < 0) xr = 0; else if (xr > 1) xr = 1;
        double sr = xr * (n - 1);
        int ir = Math.min((int) Math.floor(sr), n - 2);
        double fr = sr - ir;

        double xg = (v0g - dmin[1]) / (dmax[1] - dmin[1]);
        if (xg < 0) xg = 0; else if (xg > 1) xg = 1;
        double sg = xg * (n - 1);
        int ig = Math.min((int) Math.floor(sg), n - 2);
        double fg = sg - ig;

        double xb = (v0b - dmin[2]) / (dmax[2] - dmin[2]);
        if (xb < 0) xb = 0; else if (xb > 1) xb = 1;
        double sb = xb * (n - 1);
        int ib = Math.min((int) Math.floor(sb), n - 2);
        double fb = sb - ib;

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

        double lutR = w0 * data[p0] + w1 * data[p1] + w2 * data[p2] + w3 * data[p3];
        double vr = v0r + (lutR - v0r) * k;
        if (vr < 0) vr = 0; else if (vr > 1) vr = 1;

        double lutG = w0 * data[p0 + 1] + w1 * data[p1 + 1] + w2 * data[p2 + 1] + w3 * data[p3 + 1];
        double vg = v0g + (lutG - v0g) * k;
        if (vg < 0) vg = 0; else if (vg > 1) vg = 1;

        double lutB = w0 * data[p0 + 2] + w1 * data[p1 + 2] + w2 * data[p2 + 2] + w3 * data[p3 + 2];
        double vb = v0b + (lutB - v0b) * k;
        if (vb < 0) vb = 0; else if (vb > 1) vb = 1;

        return (rgb & 0xFF000000)
                | (((int) Math.floor(vr * 255.0 + 0.5)) << 16)
                | (((int) Math.floor(vg * 255.0 + 0.5)) << 8)
                | ((int) Math.floor(vb * 255.0 + 0.5));
    }

    @Override public String toString() { return String.format(Locale.ROOT, "Lut3D(%d, \"%s\")", n, title); }
}
