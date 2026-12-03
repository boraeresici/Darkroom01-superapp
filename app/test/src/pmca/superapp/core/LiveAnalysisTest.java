package pmca.superapp.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LiveAnalysisTest {
    private static final int W = 16, H = 8;

    private static int grey(int v) { return 0xFF000000 | (v << 16) | (v << 8) | v; }

    private static int[] run(int[] px, LiveAnalysis.Settings s) {
        int[] out = new int[px.length];
        LiveAnalysis.analyse(px, new int[px.length], out, W, H, s);
        return out;
    }

    private static int[] fill(int v) {
        int[] px = new int[W * H];
        for (int i = 0; i < px.length; i++) px[i] = grey(v);
        return px;
    }

    @Test
    public void lumaOfGreyIsItsValueAndWeightsGreenMost() {
        assertEquals(0, LiveAnalysis.luma(grey(0)));
        assertEquals(255, LiveAnalysis.luma(grey(255)));
        assertEquals(128, LiveAnalysis.luma(grey(128)));
        assertTrue(LiveAnalysis.luma(0xFF00FF00) > LiveAnalysis.luma(0xFFFF0000));
        assertTrue(LiveAnalysis.luma(0xFFFF0000) > LiveAnalysis.luma(0xFF0000FF));
    }

    @Test
    public void zebraThresholdsFromIre() {
        assertEquals(0, LiveAnalysis.zebraLuma(0));
        assertEquals(179, LiveAnalysis.zebraLuma(70));
        assertEquals(242, LiveAnalysis.zebraLuma(95));
        assertEquals(250, LiveAnalysis.zebraLuma(100));
        Lang.set(Lang.EN); // English is the default
        assertEquals("Off", LiveAnalysis.zebraLabel(0));
        assertEquals("90 %", LiveAnalysis.zebraLabel(3));
    }

    @Test
    public void settingsClampIndicesAndReportWhetherAnythingIsOn() {
        assertFalse(LiveAnalysis.Settings.of(0, 0, 0, false).any());
        assertTrue(LiveAnalysis.Settings.of(0, 0, 0, true).any());
        LiveAnalysis.Settings s = LiveAnalysis.Settings.of(99, -4, 99, false);
        assertEquals(250, s.zebraLuma);
        assertEquals(0, s.peakThreshold);
        assertEquals(LiveAnalysis.PEAK_COLORS[LiveAnalysis.PEAK_COLORS.length - 1], s.peakColor);
    }

    @Test
    public void nothingOnLeavesTheMaskTransparent() {
        for (int o : run(fill(255), LiveAnalysis.Settings.of(0, 0, 0, false))) assertEquals(0, o);
    }

    @Test
    public void zebraStripesOnlyAboveTheThreshold() {
        LiveAnalysis.Settings s = LiveAnalysis.Settings.of(3, 0, 0, false); // 90 %
        int[] bright = run(fill(240), s);
        int striped = 0;
        for (int o : bright) {
            if (o == LiveAnalysis.ZEBRA_COLOR) striped++;
            else assertEquals(0, o);
        }
        // diagonal stripes: half of the pixels
        assertEquals(W * H / 2, striped);
        for (int o : run(fill(200), s)) assertEquals(0, o);
    }

    @Test
    public void peakingMarksAnEdgeButNotAFlatArea() {
        int[] px = fill(30);
        for (int y = 0; y < H; y++) for (int x = W / 2; x < W; x++) px[y * W + x] = grey(220);
        LiveAnalysis.Settings s = LiveAnalysis.Settings.of(0, 2, 1, false); // mid, yellow
        int[] out = run(px, s);
        int edge = 3 * W + W / 2; // first bright pixel on an inner row
        assertEquals(LiveAnalysis.PEAK_COLORS[1], out[edge]);
        assertEquals(LiveAnalysis.PEAK_COLORS[1], out[edge - 1]);
        assertEquals(0, out[3 * W + 2]);
        assertEquals(0, out[3 * W + W - 3]);
        // border rows and columns are never marked
        for (int x = 0; x < W; x++) { assertEquals(0, out[x]); assertEquals(0, out[(H - 1) * W + x]); }
    }

    @Test
    public void weakEdgeIsMarkedOnlyAtHighSensitivity() {
        int[] px = fill(100);
        // 100 | 160: a gradient of 60 across the two-pixel stencil
        for (int y = 0; y < H; y++) for (int x = W / 2; x < W; x++) px[y * W + x] = grey(160);
        int edge = 3 * W + W / 2;
        assertEquals(0, run(px, LiveAnalysis.Settings.of(0, 1, 0, false))[edge]);   // low: > 120
        assertEquals(0, run(px, LiveAnalysis.Settings.of(0, 2, 0, false))[edge]);   // mid: > 80
        assertEquals(LiveAnalysis.PEAK_COLORS[0], run(px, LiveAnalysis.Settings.of(0, 3, 0, false))[edge]); // high: > 50
    }

    @Test
    public void falseColorBands() {
        assertEquals(0xFF7A00C8, LiveAnalysis.falseColor(0));
        assertEquals(0xFF2050FF, LiveAnalysis.falseColor(15));     // 6 IRE
        assertEquals(0xFF30B040, LiveAnalysis.falseColor(107));    // 42 IRE, middle grey
        assertEquals(0xFFFF80C0, LiveAnalysis.falseColor(143));    // 56 IRE
        assertEquals(0xFFFFE000, LiveAnalysis.falseColor(237));    // 93 IRE
        assertEquals(0xFFFF2020, LiveAnalysis.falseColor(255));
        int g = LiveAnalysis.falseColor(64);                       // 25 IRE: grey, opaque
        assertEquals(0xFF, g >>> 24);
        assertEquals((g >> 16) & 0xFF, g & 0xFF);
    }

    @Test
    public void layersStackFalseColourThenZebraThenPeaking() {
        int[] px = fill(250);
        for (int y = 0; y < H; y++) for (int x = 0; x < W / 2; x++) px[y * W + x] = grey(10);
        int[] out = run(px, LiveAnalysis.Settings.of(5, 3, 2, true));
        assertEquals(LiveAnalysis.falseColor(10), out[3 * W + 2]);           // dark, flat: false colour
        int bright = 3 * W + W - 3, brightNext = bright + 1;                 // bright, flat: zebra or false colour
        assertTrue(out[bright] == LiveAnalysis.ZEBRA_COLOR || out[brightNext] == LiveAnalysis.ZEBRA_COLOR);
        assertEquals(LiveAnalysis.PEAK_COLORS[2], out[3 * W + W / 2]);        // edge: peaking on top
    }
}
