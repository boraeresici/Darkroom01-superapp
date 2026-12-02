package pmca.superapp.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Draws the top {@link Menu.Page}. Sizes scale with the view height so the same code reads on the
 * a6000/a6500 LCD (640x480 framebuffer class) and on a phone. Plain Canvas, API 10.
 */
public final class MenuView extends View {
    private Menu.Page page;
    private boolean panel = true;
    private boolean toastsEnabled = true;
    private String toast;
    private long toastUntil;
    private final Paint bg = new Paint(), sel = new Paint(), text = new Paint(), dim = new Paint(), title = new Paint();
    private final RectF r = new RectF();

    public MenuView(Context c) {
        super(c);
        bg.setColor(0xD0101010);
        sel.setColor(Theme.ACCENT);
        text.setAntiAlias(true);
        text.setColor(Theme.TEXT);
        dim.setAntiAlias(true);
        dim.setColor(Theme.DIM);
        title.setAntiAlias(true);
        title.setColor(Theme.ACCENT);
        title.setFakeBoldText(true);
    }

    public void show(Menu.Page p) {
        page = p;
        invalidate();
    }

    public Menu.Page page() { return page; }

    /** Hides only the menu panel; toasts keep showing. */
    public void setPanelVisible(boolean v) { panel = v; invalidate(); }

    /** Clean HDMI: nothing may be drawn, not even toasts. */
    public void setToastsEnabled(boolean v) { toastsEnabled = v; if (!v) toast = null; invalidate(); }

    public void toast(String msg, long ms) {
        if (!toastsEnabled) return;
        toast = msg;
        toastUntil = System.currentTimeMillis() + ms;
        invalidate();
        postDelayed(new Runnable() { public void run() { invalidate(); } }, ms + 50);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float row = Math.max(18f, h / 11f);
        float ts = row * 0.52f;
        text.setTextSize(ts);
        dim.setTextSize(ts * 0.8f);
        title.setTextSize(ts * 1.05f);

        if (page != null && panel) {
            float pw = Math.min(w, Math.max(w * 0.72f, 320));
            float left = (w - pw) / 2, top = row * 0.3f;
            int visibleRows = (int) ((h - top - row * 1.9f) / row);
            int n = page.items.size();
            int first = Math.max(0, Math.min(page.cursor - visibleRows / 2, n - visibleRows));
            int last = Math.min(n, first + visibleRows);
            float bottom = top + row * (1.1f + (last - first)) + row * 0.8f;
            r.set(left, top, left + pw, bottom);
            c.drawRoundRect(r, row * 0.2f, row * 0.2f, bg);

            float pad = row * 0.35f;
            c.drawText(page.title + (n > visibleRows ? "  (" + (page.cursor + 1) + "/" + n + ")" : ""),
                    left + pad, top + row * 0.75f, title);
            float y = top + row * 1.1f;
            for (int i = first; i < last; i++) {
                Menu.Item it = page.items.get(i);
                boolean s = i == page.cursor;
                if (s) {
                    r.set(left + pad * 0.4f, y, left + pw - pad * 0.4f, y + row * 0.92f);
                    c.drawRoundRect(r, row * 0.15f, row * 0.15f, sel);
                }
                Paint p = it.enabled() ? text : dim;
                p.setColor(s ? Theme.TEXT_ON_ACCENT : (it.enabled() ? Theme.TEXT : Theme.DIM));
                float baseline = y + row * 0.64f;
                c.drawText(it.label, left + pad, baseline, p);
                String v = it.value();
                if (v != null) {
                    String shown = (s && isAdjustable(it)) ? "‹ " + v + " ›" : v;
                    c.drawText(shown, left + pw - pad - p.measureText(shown), baseline, p);
                }
                y += row;
            }
            Menu.Item cur = page.selected();
            String hint = cur != null && cur.hint() != null ? cur.hint() : Strings.HINT_NAV;
            dim.setColor(Theme.DIM);
            c.drawText(hint, left + pad, bottom - row * 0.25f, dim);
        }

        if (toast != null && System.currentTimeMillis() < toastUntil) {
            text.setColor(Theme.TEXT);
            float tw = text.measureText(toast) + row;
            r.set((w - tw) / 2, h - row * 1.5f, (w + tw) / 2, h - row * 0.4f);
            Paint p = new Paint(bg);
            p.setColor(0xF0303030);
            c.drawRoundRect(r, row * 0.2f, row * 0.2f, p);
            c.drawText(toast, (w - tw) / 2 + row / 2, h - row * 0.75f, text);
        }
    }

    private static boolean isAdjustable(Menu.Item it) {
        return it instanceof Menu.IntItem || it instanceof Menu.ChoiceItem || it instanceof Menu.ToggleItem;
    }
}
