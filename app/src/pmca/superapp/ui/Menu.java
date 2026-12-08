package pmca.superapp.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Key-only menu model: a {@link Page} is a titled list of {@link Item}s. UP/DOWN (or the control
 * wheel) move the cursor, LEFT/RIGHT (or the upper dial) change a value, ENTER activates.
 * No android.* imports: unit-testable.
 */
public final class Menu {
    private Menu() {}

    public interface Listener { void onChanged(); }

    public abstract static class Item {
        public final String label;
        protected Item(String label) { this.label = label; }
        /** Right-hand text, or null for none. */
        public String value() { return null; }
        public boolean enabled() { return true; }
        /** LEFT/RIGHT; return true if something changed. */
        public boolean adjust(int dir) { return false; }
        /** ENTER; return true if handled. Default: same as RIGHT. */
        public boolean activate() { return adjust(1); }
        /** One-line help shown at the bottom while the cursor is on this item. */
        public String hint() { return null; }
    }

    public static class Page {
        public final String title;
        public final List<Item> items = new ArrayList<Item>();
        public int cursor;
        /**
         * Info-only pages (About, Device info, untested bodies): the cursor may rest on disabled rows,
         * so UP/DOWN scroll through every row. Without it a page longer than the screen whose rows
         * are all InfoItems could never show its lower rows. Navigator still acts only on enabled items.
         */
        public boolean browseAll;
        public Page(String title) { this.title = title; }
        public Page add(Item i) { items.add(i); return this; }
        /** Called each time the page becomes visible again (values may have changed). */
        public void onShow() {}
        public void onHide() {}
        public Item selected() { return items.isEmpty() ? null : items.get(cursor); }

        public void move(int d) {
            int n = items.size();
            if (n == 0) return;
            if (browseAll) { cursor = (cursor + d + n) % n; return; }
            for (int k = 0; k < n; k++) {
                cursor = (cursor + d + n) % n;
                if (items.get(cursor).enabled()) return;
            }
        }

        public void clampCursor() {
            if (cursor >= items.size()) cursor = Math.max(0, items.size() - 1);
            if (!browseAll && !items.isEmpty() && !items.get(cursor).enabled()) move(1);
        }
    }

    // ---------------------------------------------------------------- item types

    public interface IntSetter { void set(int v); }
    public interface IntGetter { int get(); }

    /** Integer in [min, max] with a step; optional "unset" state shown as "—" (value null). */
    public static class IntItem extends Item {
        private final IntGetter get;
        private final IntSetter set;
        public int min, max, step;
        private final String unit;
        public IntItem(String label, int min, int max, int step, String unit, IntGetter g, IntSetter s) {
            super(label);
            this.min = min; this.max = max; this.step = step; this.unit = unit; this.get = g; this.set = s;
        }
        public String value() {
            int v = get.get();
            return (v > 0 && min < 0 ? "+" : "") + v + (unit == null ? "" : unit);
        }
        public boolean adjust(int dir) {
            int v = get.get(), n = Math.max(min, Math.min(max, v + dir * step));
            if (n == v) return false;
            set.set(n);
            return true;
        }
        public boolean activate() { return false; }
    }

    public interface Choices {
        int size();
        String label(int i);
        int current();
        void choose(int i);
    }

    /** Cycles through a list; LEFT/RIGHT wrap around. */
    public static class ChoiceItem extends Item {
        private final Choices c;
        public ChoiceItem(String label, Choices c) { super(label); this.c = c; }
        public String value() {
            int i = c.current();
            return i >= 0 && i < c.size() ? c.label(i) : "—";
        }
        public boolean enabled() { return c.size() > 0; }
        public boolean adjust(int dir) {
            int n = c.size();
            if (n == 0) return false;
            int i = c.current();
            c.choose(i < 0 ? 0 : (i + dir + n) % n);
            return true;
        }
    }

    public interface Toggle { boolean get(); void set(boolean v); }

    public static class ToggleItem extends Item {
        private final Toggle t;
        private final String on, off;
        public ToggleItem(String label, String on, String off, Toggle t) { super(label); this.t = t; this.on = on; this.off = off; }
        public String value() { return t.get() ? on : off; }
        public boolean adjust(int dir) { t.set(!t.get()); return true; }
    }

    /** ENTER runs it; LEFT/RIGHT do nothing. */
    public static class ActionItem extends Item {
        private final Runnable r;
        private final String hint;
        public ActionItem(String label, String hint, Runnable r) { super(label); this.r = r; this.hint = hint; }
        public boolean adjust(int dir) { return false; }
        public boolean activate() { r.run(); return true; }
        public String value() { return "›"; }
        public String hint() { return hint; }
    }

    /** Read-only line. */
    public static class InfoItem extends Item {
        private final String v;
        public InfoItem(String label, String v) { super(label); this.v = v; }
        public String value() { return v; }
        public boolean enabled() { return false; }
    }
}
