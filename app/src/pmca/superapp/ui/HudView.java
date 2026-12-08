package pmca.superapp.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Overlay drawn above the live view: zebra / peaking / false colour mask (LiveAssist), rule-of-thirds
 * grid, aspect frames (2.39:1, 4:5, 1:1, 16:9), luminance histogram and status / sequence lines. It only draws on our UI layer; the camera's
 * preview itself is never modified.
 */
public final class HudView extends View {
    public static final String[] FRAMES = {"-", "2.39:1", "16:9", "4:5", "1:1"};

    /** Frame name for menus and toasts; index 0 is "none" in the current language. */
    public static String frameName(int i) { return i == 0 ? pmca.superapp.core.Lang.t("None", "Yok") : FRAMES[i]; }
    private static final float[] FRAME_RATIO = {0, 2.39f, 16f / 9f, 4f / 5f, 1f};

    public boolean grid = true;
    /** Draw the card grid (GRID.TXT) instead of thirds, when it has elements. */
    public boolean gridCustom;
    public pmca.superapp.core.GridSpec customGrid;
    public int frame = 0;
    public boolean histogram = true;
    /** Level line (a6500 only; the setting is hidden when the body has no level sensor). */
    public boolean level = true;
    /** Degrees per unit reported by the roll sensor. ⚠ Assumed 1; verify on the a6500. */
    public static final float ROLL_UNITS_PER_DEGREE = 1f;
    private Integer roll;
    private short[] hist;
    private Bitmap liveMask;
    private final RectF maskDst = new RectF();
    private final Paint maskP = new Paint();
    private String status = "";
    private String big;
    private String sub;
    private final Paint levelP = new Paint();
    private final Paint line = new Paint(), mask = new Paint(), text = new Paint(), histP = new Paint(), box = new Paint();

    public HudView(Context c) {
        super(c);
        line.setStrokeWidth(1);
        mask.setColor(0xA0000000);
        text.setAntiAlias(true);
        histP.setStyle(Paint.Style.FILL);
        box.setColor(0x90000000);
    }

    public void setHistogram(short[] y) {
        hist = y;
        if (histogram) invalidate();
    }

    /** Roll from the level sensor (null: no sensor, line hidden). */
    public void setRoll(Integer raw) { roll = raw; if (level) invalidate(); }

    /**
     * LiveAssist mask (UI thread). Stretched over the whole view, the same assumption as the grid and
     * frames: the live view fills the view. ⚠ alignment to check on the body.
     */
    public void setLiveMask(Bitmap m) { liveMask = m; invalidate(); }

    public void setStatus(String s) { status = s == null ? "" : s; invalidate(); }

    /** Big centred text for running sequences (null hides it). */
    public void setBig(String big, String sub) { this.big = big; this.sub = sub; invalidate(); }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        line.setColor(Theme.HUD);
        text.setColor(Theme.TEXT);

        Bitmap m = liveMask;
        if (m != null && !m.isRecycled()) {
            maskDst.set(0, 0, w, h);
            c.drawBitmap(m, null, maskDst, maskP); // no filtering: crisp stripes and edges
        }

        // Frame: mask outside the chosen aspect ratio, centred in the 3:2 view.
        float fl = 0, ft = 0, fr = w, fb = h;
        if (frame > 0) {
            float ratio = FRAME_RATIO[frame];
            if (ratio > (float) w / h) { float fh = w / ratio; ft = (h - fh) / 2; fb = ft + fh; }
            else { float fw = h * ratio; fl = (w - fw) / 2; fr = fl + fw; }
            c.drawRect(0, 0, w, ft, mask);
            c.drawRect(0, fb, w, h, mask);
            c.drawRect(0, ft, fl, fb, mask);
            c.drawRect(fr, ft, w, fb, mask);
            c.drawLine(fl, ft, fr, ft, line);
            c.drawLine(fl, fb, fr, fb, line);
            c.drawLine(fl, ft, fl, fb, line);
            c.drawLine(fr, ft, fr, fb, line);
        }
        if (grid && gridCustom && customGrid != null && !customGrid.isEmpty()) {
            float gw = fr - fl, gh = fb - ft;
            line.setStyle(Paint.Style.STROKE);
            for (pmca.superapp.core.GridSpec.El e : customGrid.elements) {
                if (e.kind == 'c') c.drawCircle(fl + e.a * gw, ft + e.b * gh, e.c * gh, line);
                else c.drawLine(fl + e.a * gw, ft + e.b * gh, fl + e.c * gw, ft + e.d * gh, line);
            }
        } else if (grid) {
            float gw = (fr - fl) / 3, gh = (fb - ft) / 3;
            for (int i = 1; i < 3; i++) {
                c.drawLine(fl + gw * i, ft, fl + gw * i, fb, line);
                c.drawLine(fl, ft + gh * i, fr, ft + gh * i, line);
            }
        }

        if (level && roll != null) drawLevel(c, w, h);

        float ts = Math.max(12f, h / 22f);
        text.setTextSize(ts);
        if (status.length() > 0) {
            float tw = text.measureText(status);
            c.drawRect(0, 0, tw + ts, ts * 1.5f, box);
            c.drawText(status, ts / 2, ts * 1.1f, text);
        }

        if (histogram && hist != null && hist.length > 0) {
            float hw = w * 0.28f, hh = h * 0.18f, hx = w - hw - ts / 2, hy = h - hh - ts / 2;
            c.drawRect(hx, hy, hx + hw, hy + hh, box);
            int max = 1;
            for (short v : hist) max = Math.max(max, v & 0xFFFF);
            histP.setColor(Theme.HUD);
            float bw = hw / hist.length;
            for (int i = 0; i < hist.length; i++) {
                float bh = hh * (hist[i] & 0xFFFF) / max;
                c.drawRect(hx + i * bw, hy + hh - bh, hx + (i + 1) * bw + 0.5f, hy + hh, histP);
            }
        }

        if (big != null) {
            text.setTextSize(h / 7f);
            float tw = text.measureText(big);
            c.drawRect(0, h * 0.35f, w, h * 0.65f, box);
            c.drawText(big, (w - tw) / 2, h * 0.52f, text);
            if (sub != null) {
                text.setTextSize(ts);
                float sw = text.measureText(sub);
                c.drawText(sub, (w - sw) / 2, h * 0.61f, text);
            }
        }
    }

    /** Horizon line through the centre, tilted by the roll; green within ±1°. */
    private void drawLevel(Canvas c, int w, int h) {
        float deg = roll / ROLL_UNITS_PER_DEGREE;
        boolean flat = Math.abs(deg) <= 1f;
        float cx = w / 2f, cy = h / 2f, half = w * 0.22f;
        double a = Math.toRadians(-deg);
        float dx = (float) (Math.cos(a) * half), dy = (float) (Math.sin(a) * half);
        levelP.setColor(flat ? 0xFF40E040 : Theme.HUD);
        levelP.setStrokeWidth(flat ? 3 : 2);
        c.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, levelP);
        // fixed reference ticks at the ends of a level line
        c.drawLine(cx - half - 12, cy, cx - half - 2, cy, line);
        c.drawLine(cx + half + 2, cy, cx + half + 12, cy, line);
    }
}
