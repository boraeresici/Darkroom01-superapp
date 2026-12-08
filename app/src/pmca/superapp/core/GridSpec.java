package pmca.superapp.core;

import java.util.ArrayList;
import java.util.List;

/**
 * A user grid read from the card ({@code DARKROOM/GRID.TXT}, prd/10 D-5; the custom grid line idea of
 * Sony's Remote SDK). One line per element, positions as fractions of the frame (0…1), '#' comments:
 * <pre>
 *   v 0.5            vertical line at half the width
 *   h 0.382          horizontal line
 *   l 0 0 1 1        line from (x1, y1) to (x2, y2)
 *   c 0.5 0.5 0.1    circle: centre and radius (fraction of the frame height)
 * </pre>
 * Bad lines are skipped and counted. At most MAX elements. Plain JVM, unit-tested.
 */
public final class GridSpec {
    public static final int MAX = 64;
    public static final String FILE = "DARKROOM/GRID.TXT";

    /** Drawable element: kind 'l' (x1 y1 x2 y2) or 'c' (cx cy r). v and h become 'l'. */
    public static final class El {
        public final char kind;
        public final float a, b, c, d;
        El(char kind, float a, float b, float c, float d) { this.kind = kind; this.a = a; this.b = b; this.c = c; this.d = d; }
        @Override public String toString() { return kind + " " + a + " " + b + " " + c + (kind == 'l' ? " " + d : ""); }
    }

    public final List<El> elements = new ArrayList<El>();
    public int skipped;

    public static GridSpec parse(String text) {
        GridSpec g = new GridSpec();
        if (text == null) return g;
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash).trim();
            if (line.length() == 0) continue;
            if (g.elements.size() >= MAX) { g.skipped++; continue; }
            El e = element(line.split("\\s+"));
            if (e == null) g.skipped++; else g.elements.add(e);
        }
        return g;
    }

    private static El element(String[] t) {
        try {
            char k = Character.toLowerCase(t[0].charAt(0));
            if (t[0].length() != 1) return null;
            if (k == 'v' && t.length == 2) { float x = f(t[1]); return new El('l', x, 0, x, 1); }
            if (k == 'h' && t.length == 2) { float y = f(t[1]); return new El('l', 0, y, 1, y); }
            if (k == 'l' && t.length == 5) return new El('l', f(t[1]), f(t[2]), f(t[3]), f(t[4]));
            if (k == 'c' && t.length == 4) {
                float r = Float.parseFloat(t[3]);
                if (r <= 0 || r > 1) return null;
                return new El('c', f(t[1]), f(t[2]), r, 0);
            }
        } catch (RuntimeException e) {
            return null;
        }
        return null;
    }

    /** A position fraction; outside 0…1 is an error, not clamped (a typo should show as skipped). */
    private static float f(String s) {
        float v = Float.parseFloat(s);
        if (v < 0 || v > 1 || Float.isNaN(v)) throw new NumberFormatException(s);
        return v;
    }

    public boolean isEmpty() { return elements.isEmpty(); }

    /** Reads and parses a grid file; an empty grid when it is missing. */
    public static GridSpec load(java.io.File f) { return parse(f.exists() ? SessionGuard.read(f) : null); }
}
