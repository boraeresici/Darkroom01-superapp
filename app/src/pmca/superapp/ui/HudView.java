package pmca.superapp.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Overlay drawn above the live view: zebra / peaking / false colour mask (LiveAssist), rule-of-thirds
 * grid, aspect frames (2.39:1, 4:5, 1:1, 16:9), luminance histogram, status / sequence lines and the status
 * icons (core/StatusIcons: bulb timer, focus, temperature, card, battery; top right, drawn here with plain
 * vector shapes). It only draws on our UI layer; the camera's preview itself is never modified. DISP and
 * clean HDMI hide this whole view, icons included.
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
    private java.util.List<pmca.superapp.core.StatusIcons.Icon> icons = java.util.Collections.emptyList();
    private final Paint iconP = new Paint();
    private final android.graphics.Path path = new android.graphics.Path();
    private final RectF oval = new RectF();
    private final Paint line = new Paint(), mask = new Paint(), text = new Paint(), histP = new Paint(), box = new Paint();

    public HudView(Context c) {
        super(c);
        line.setStrokeWidth(1);
        mask.setColor(0xA0000000);
        text.setAntiAlias(true);
        histP.setStyle(Paint.Style.FILL);
        box.setColor(0x90000000);
        iconP.setAntiAlias(true);
    }

    /** Status icons to draw, left to right (core/StatusIcons.compute). */
    public void setIcons(java.util.List<pmca.superapp.core.StatusIcons.Icon> l) {
        icons = l == null ? java.util.Collections.<pmca.superapp.core.StatusIcons.Icon>emptyList() : l;
        invalidate();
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
     * Recycles the replaced bitmap immediately on the UI thread to avoid native heap exhaustion on API 10.
     */
    public void setLiveMask(Bitmap m) {
        Bitmap prev = liveMask;
        liveMask = m;
        if (prev != null && prev != m && !prev.isRecycled()) prev.recycle();
        invalidate();
    }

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
        float statusRight = 0;
        if (status.length() > 0) {
            float tw = text.measureText(status);
            statusRight = tw + ts;
            c.drawRect(0, 0, statusRight, ts * 1.5f, box);
            c.drawText(status, ts / 2, ts * 1.1f, text);
        }
        if (!icons.isEmpty()) drawIcons(c, w, ts, statusRight);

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

    // ---------------------------------------------------------------- status icons (prd/10 D-9)

    /** Glyph width as a multiple of the glyph height (the text size). Same numbers in tools/mkscreens.py. */
    static float glyphWidth(pmca.superapp.core.StatusIcons.Kind k) {
        switch (k) {
            case BATTERY: return 1.6f;
            case CARD: return 0.8f;
            case TEMP: return 0.5f;
            default: return 1f;
        }
    }

    /**
     * Right-aligned row at the top, on the same dark box as the status line; moved one row down when it
     * would run into the status line. Blinking icons are skipped in their dark half.
     */
    private void drawIcons(Canvas c, int w, float ts, float statusRight) {
        float gap = ts * 0.3f, space = ts * 0.6f, rowH = ts * 1.5f;
        float[] widths = new float[icons.size()];
        float total = 0;
        for (int i = 0; i < icons.size(); i++) {
            pmca.superapp.core.StatusIcons.Icon ic = icons.get(i);
            widths[i] = glyphWidth(ic.kind) * ts + (ic.text.length() > 0 ? gap + text.measureText(ic.text) : 0);
            total += widths[i] + (i > 0 ? space : 0);
        }
        float right = w - ts / 2, left = right - total;
        float top = left - ts / 2 < statusRight ? rowH : 0;
        c.drawRect(left - ts / 2, top, w, top + rowH, box);
        long now = android.os.SystemClock.uptimeMillis();
        float x = left, gy = top + (rowH - ts) / 2, sw = Math.max(2f, ts / 10f);
        for (int i = 0; i < icons.size(); i++) {
            pmca.superapp.core.StatusIcons.Icon ic = icons.get(i);
            if (pmca.superapp.core.StatusIcons.visible(ic, now)) {
                int col = Theme.status(ic.level);
                iconP.setColor(col);
                iconP.setStrokeWidth(sw);
                float gw = glyphWidth(ic.kind) * ts;
                drawGlyph(c, ic, x, gy, gw, ts, sw);
                if (ic.text.length() > 0) {
                    text.setColor(col);
                    c.drawText(ic.text, x + gw + gap, top + ts * 1.1f, text);
                }
            }
            x += widths[i] + space;
        }
        text.setColor(Theme.TEXT);
    }

    /** One glyph in the box (x, y, x+gw, y+g): own simple shapes, no bitmaps. */
    private void drawGlyph(Canvas c, pmca.superapp.core.StatusIcons.Icon ic, float x, float y, float gw, float g, float sw) {
        Paint p = iconP;
        float cx = x + gw / 2, cy = y + g / 2;
        switch (ic.kind) {
            case BULB: { // dial: outline, pie filling up with the exposure
                float r = g / 2 - sw / 2;
                p.setStyle(Paint.Style.STROKE);
                c.drawCircle(cx, cy, r, p);
                p.setStyle(Paint.Style.FILL);
                oval.set(cx - r + sw, cy - r + sw, cx + r - sw, cy + r - sw);
                c.drawArc(oval, -90, 360 * Math.max(0, ic.fill), true, p);
                break;
            }
            case FOCUS: { // four corner brackets; locked: centre dot; failed: cross
                float l = g * 0.3f, a = x + sw / 2, b = y + sw / 2, r = x + gw - sw / 2, d = y + g - sw / 2;
                p.setStyle(Paint.Style.STROKE);
                c.drawLine(a, b, a + l, b, p); c.drawLine(a, b, a, b + l, p);
                c.drawLine(r, b, r - l, b, p); c.drawLine(r, b, r, b + l, p);
                c.drawLine(a, d, a + l, d, p); c.drawLine(a, d, a, d - l, p);
                c.drawLine(r, d, r - l, d, p); c.drawLine(r, d, r, d - l, p);
                if ("LOCKED".equals(ic.variant)) {
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy, g * 0.15f, p);
                } else if ("FAILED".equals(ic.variant)) {
                    float k = g * 0.18f;
                    c.drawLine(cx - k, cy - k, cx + k, cy + k, p);
                    c.drawLine(cx - k, cy + k, cx + k, cy - k, p);
                }
                break;
            }
            case TEMP: { // thermometer: stem outline, filled bulb and column
                float sr = gw * 0.25f;
                p.setStyle(Paint.Style.STROKE);
                oval.set(cx - sr, y + sw / 2, cx + sr, y + g * 0.7f);
                c.drawRoundRect(oval, sr, sr, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, y + g * 0.78f, gw * 0.4f, p);
                c.drawRect(cx - sw / 2, y + g * 0.25f, cx + sw / 2, y + g * 0.78f, p);
                break;
            }
            case CARD: { // memory card: rectangle with the top right corner cut
                float cut = gw * 0.35f, a = x + sw / 2, b = y + sw / 2, r = x + gw - sw / 2, d = y + g - sw / 2;
                path.reset();
                path.moveTo(a, d); path.lineTo(a, b); path.lineTo(r - cut, b); path.lineTo(r, b + cut); path.lineTo(r, d); path.close();
                p.setStyle("FULL".equals(ic.variant) ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
                c.drawPath(path, p);
                if ("NONE".equals(ic.variant)) {
                    c.drawLine(x - sw, y + g + sw, x + gw + sw, y - sw, p);
                } else if ("write".equals(ic.variant)) { // write mark: a filled block, like a busy lamp
                    p.setStyle(Paint.Style.FILL);
                    c.drawRect(x + gw * 0.3f, y + g * 0.55f, x + gw * 0.7f, y + g * 0.8f, p);
                }
                break;
            }
            case BATTERY: { // body outline, nub, bar for the charge
                float nub = g * 0.12f, bh = g * 0.6f, b = cy - bh / 2, r = x + gw - nub;
                p.setStyle(Paint.Style.STROKE);
                c.drawRect(x + sw / 2, b, r, b + bh, p);
                p.setStyle(Paint.Style.FILL);
                c.drawRect(r, cy - bh * 0.2f, x + gw, cy + bh * 0.2f, p);
                float in = sw * 1.5f, full = r - x - 2 * in;
                c.drawRect(x + in, b + in, x + in + full * Math.max(0.05f, ic.fill), b + bh - in, p);
                break;
            }
            default: break;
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
