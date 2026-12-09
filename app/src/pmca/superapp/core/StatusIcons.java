package pmca.superapp.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The HUD status icons (prd/10 D-9): bulb timer, focus, temperature, card and battery. A pure model:
 * {@link #compute} turns a {@link State} snapshot into the ordered list of icons to draw, with their level,
 * blink flag and text. {@code HudView} only draws what this returns, with its own vector shapes (no Sony
 * glyphs or bitmaps), so every rule below is unit-tested on the JVM.
 *
 * Rules:
 * - Anything unknown is hidden: a source the body does not give us yet never shows a guess.
 * - Bulb: only while an exposure is held; elapsed / total, and a pie that fills up. Still held well past
 *   the set time (the release did not take, ⚠ bulb semantics) turns red and blinks.
 * - Focus: MF is shown plainly; AF searching (amber, blinking), locked (green) and failed (red, blinking).
 * - Temperature: only when the body warns, red and blinking.
 * - Card: remaining shots (amber when few); no card and card full red and blinking; our own card write
 *   in progress adds a write mark.
 * - Battery: percentage; amber when low, red and blinking when nearly empty.
 *
 * Order (left to right on screen): bulb, focus, temperature, card, battery.
 */
public final class StatusIcons {
    private StatusIcons() {}

    public enum Kind { BULB, FOCUS, TEMP, CARD, BATTERY }

    /** Colour class; in the red night UI every level is a shade of red and urgency is carried by blinking. */
    public enum Level { NORMAL, GOOD, WARN, ALERT }

    public enum Focus { UNKNOWN, SEARCHING, LOCKED, FAILED, MANUAL }

    public enum Card { UNKNOWN, OK, NONE, FULL }

    /** Few shots left: amber. */
    public static final int LOW_SHOTS = 20;
    /** Battery at or below: amber. */
    public static final int LOW_BATTERY = 25;
    /** Battery at or below: red, blinking. */
    public static final int EMPTY_BATTERY = 10;
    /** A bulb still held this long after its set time is an alert (the release did not take). */
    public static final long BULB_OVERRUN_MS = 5000;
    /** Blink half-period. */
    public static final long BLINK_MS = 500;
    /** Shown counts stop here (the body's own display stops at 9999 too). */
    public static final int MAX_SHOTS = 9999;

    /**
     * Bytes per frame for the remaining-shots estimate, by {@code storage-fmt} (24 MP a6000 / a6500,
     * rounded up so the count errs low). ⚠ Estimate: the body's own count depends on the scene, the JPEG
     * size and quality; compare with the body's display.
     */
    public static final long BYTES_JPEG = 12L << 20, BYTES_RAW = 26L << 20, BYTES_RAW_JPEG = 38L << 20;

    /** What the app knows right now. Defaults are all "unknown", which hides every icon. */
    public static final class State {
        /** Bulb exposure held for this long, -1 = no bulb exposure in progress. */
        public long bulbElapsedMs = -1;
        /** Set length of that exposure. */
        public long bulbTotalMs;
        public Focus focus = Focus.UNKNOWN;
        /** TRUE: the body warns of heat. null: the body does not tell us (⚠ no source yet). */
        public Boolean hot;
        public Card card = Card.UNKNOWN;
        /** Free bytes on the card, -1 unknown. */
        public long freeBytes = -1;
        /** {@code storage-fmt} for the estimate (null: assume the largest, RAW+JPEG). */
        public String storageFmt;
        /** Our own card write (log, frame notes) is queued or running. */
        public boolean writing;
        /** 0…100, -1 unknown. */
        public int battery = -1;
    }

    public static final class Icon {
        public final Kind kind;
        public final Level level;
        public final boolean blink;
        /** Short text next to the shape; never null. */
        public final String text;
        /** 0…1 for the bulb pie and the battery bar; -1 when the shape has no fill. */
        public final float fill;
        /** Sub-state the shape depends on: Focus / Card name, "write" for a card being written. */
        public final String variant;

        Icon(Kind kind, Level level, boolean blink, String text, float fill, String variant) {
            this.kind = kind;
            this.level = level;
            this.blink = blink;
            this.text = text;
            this.fill = fill;
            this.variant = variant;
        }

        @Override public String toString() {
            return kind + ":" + level + (blink ? "*" : "") + ":" + text + (variant.length() > 0 ? ":" + variant : "");
        }
    }

    /** The icons to draw, left to right. Empty when nothing is known or nothing needs showing. */
    public static List<Icon> compute(State s) {
        List<Icon> out = new ArrayList<Icon>();
        if (s.bulbElapsedMs >= 0 && s.bulbTotalMs > 0) {
            boolean over = s.bulbElapsedMs > s.bulbTotalMs + BULB_OVERRUN_MS;
            float f = Math.min(1f, (float) s.bulbElapsedMs / s.bulbTotalMs);
            out.add(new Icon(Kind.BULB, over ? Level.ALERT : Level.NORMAL, over,
                    clock(s.bulbElapsedMs) + " / " + clock(s.bulbTotalMs), f, ""));
        }
        switch (s.focus == null ? Focus.UNKNOWN : s.focus) {
            case MANUAL: out.add(new Icon(Kind.FOCUS, Level.NORMAL, false, "MF", -1, "MANUAL")); break;
            case SEARCHING: out.add(new Icon(Kind.FOCUS, Level.WARN, true, "AF", -1, "SEARCHING")); break;
            case LOCKED: out.add(new Icon(Kind.FOCUS, Level.GOOD, false, "AF", -1, "LOCKED")); break;
            case FAILED: out.add(new Icon(Kind.FOCUS, Level.ALERT, true, "AF", -1, "FAILED")); break;
            default: break;
        }
        if (Boolean.TRUE.equals(s.hot)) out.add(new Icon(Kind.TEMP, Level.ALERT, true, Lang.t("HOT", "SICAK"), -1, ""));
        Icon card = card(s);
        if (card != null) out.add(card);
        if (s.battery >= 0) {
            int b = Math.min(100, s.battery);
            Level l = b <= EMPTY_BATTERY ? Level.ALERT : b <= LOW_BATTERY ? Level.WARN : Level.NORMAL;
            out.add(new Icon(Kind.BATTERY, l, b <= EMPTY_BATTERY, b + "%", b / 100f, ""));
        }
        return out;
    }

    private static Icon card(State s) {
        Card c = s.card == null ? Card.UNKNOWN : s.card;
        int left = c == Card.OK ? shotsLeft(s.freeBytes, s.storageFmt) : -1;
        if (c == Card.OK && left == 0) c = Card.FULL;
        String write = s.writing ? "write" : "";
        switch (c) {
            case NONE: return new Icon(Kind.CARD, Level.ALERT, true, Lang.t("NO CARD", "KART YOK"), -1, "NONE");
            case FULL: return new Icon(Kind.CARD, Level.ALERT, true, Lang.t("FULL", "DOLU"), -1, "FULL");
            case OK:
                if (left < 0) return s.writing ? new Icon(Kind.CARD, Level.NORMAL, false, "", -1, write) : null;
                return new Icon(Kind.CARD, left <= LOW_SHOTS ? Level.WARN : Level.NORMAL, false,
                        String.valueOf(Math.min(MAX_SHOTS, left)), -1, write);
            default: return null;
        }
    }

    /** Estimated frames that still fit: free bytes / bytes per frame for the quality. -1 when unknown. */
    public static int shotsLeft(long freeBytes, String storageFmt) {
        if (freeBytes < 0) return -1;
        long per = BodyQuirks.FMT_RAW.equals(storageFmt) ? BYTES_RAW
                : BodyQuirks.FMT_RAW_JPEG.equals(storageFmt) || storageFmt == null ? BYTES_RAW_JPEG : BYTES_JPEG;
        return (int) Math.min(Integer.MAX_VALUE, freeBytes / per);
    }

    /** "0:42", "12:05", "1:02:03". */
    public static String clock(long ms) {
        long s = Math.max(0, ms) / 1000, h = s / 3600, m = (s / 60) % 60, sec = s % 60;
        String mmss = (h > 0 && m < 10 ? "0" : "") + m + ":" + (sec < 10 ? "0" : "") + sec;
        return h > 0 ? h + ":" + mmss : mmss;
    }

    /** Whether a blinking icon is in its visible half at {@code nowMs} (non-blinking icons always are). */
    public static boolean visible(Icon i, long nowMs) { return !i.blink || (nowMs / BLINK_MS) % 2 == 0; }

    /** Any icon in the list blinks (the HUD then redraws every {@link #BLINK_MS}). */
    public static boolean anyBlink(List<Icon> l) {
        for (Icon i : l) if (i.blink) return true;
        return false;
    }

    /**
     * Start and end of the bulb exposure in flight, set by the bulb step; read by the HUD. Times on the
     * sequencer clock. Single-threaded (UI thread), like the sequencer.
     */
    public static final class BulbTimer {
        private long startMs = -1, totalMs;

        public void start(long nowMs, long totalMs) { startMs = nowMs; this.totalMs = totalMs; }

        public void stop() { startMs = -1; }

        public boolean active() { return startMs >= 0; }

        /** Copies elapsed and total into the state (elapsed -1 when no exposure is held). */
        public void fill(State s, long nowMs) {
            s.bulbElapsedMs = startMs < 0 ? -1 : Math.max(0, nowMs - startMs);
            s.bulbTotalMs = totalMs;
        }
    }
}
