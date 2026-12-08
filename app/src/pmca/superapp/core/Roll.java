package pmca.superapp.core;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One roll of film (prd/08 §4): the film (profile name), its length, the frames shot so far and
 * the roll settings. Pure state + rules; the screens and the card writes live elsewhere.
 *
 * <ul>
 *   <li>{@code DARKROOM/ROLL.TXT}: the open roll, one line, rewritten between frames ({@link #toLine()}).
 *   <li>{@code DARKROOM/ROLLS.CSV}: one row per finished roll ({@link #csvRow}).
 * </ul>
 * Plain JVM, unit-tested.
 */
public final class Roll {
    public static final int UNLIMITED = 0;
    public static final int[] LENGTHS = {UNLIMITED, 12, 24, 36};
    public static final int PUSH_MIN = -2, PUSH_MAX = 2;

    /** How a roll ended (ROLLS.CSV "ended"). */
    public static final String DONE = "done", EARLY = "early", DROPPED = "dropped";

    public static final String CSV_HEADER =
            "roll_id,film,push,iso,frames,shot,start,end,first_file,last_file,ended,viewed,edited";

    /** What a shutter release meant for the roll. */
    public static final int COUNTED = 0, LAST = 1, OVER = 2;

    public final String id;
    public final String film;
    /** UNLIMITED or the frame count. */
    public final int frames;
    public int shot;
    public int push;
    public boolean blind;
    public boolean lock;
    /** PLAY presses while blind (prd/08 T2). */
    public int viewed;
    /** The recipe was changed while the roll was open (prd/08 T4). */
    public boolean edited;
    /** Local time "yyyy-MM-ddTHH:mm". */
    public final String start;
    /** rec_order of the newest card entry when the roll was loaded, -1 unknown (CardIndex cursor). */
    public long rec0 = -1;
    /** DCF names "100MSDCF/DSC01234" of the roll's first / last frame, null until known. */
    public String firstFile, lastFile;

    public Roll(String id, String film, int frames, String start) {
        this.id = id;
        this.film = film == null ? "" : film;
        this.frames = Math.max(0, frames);
        this.start = start == null ? "" : start;
    }

    public boolean unlimited() { return frames == UNLIMITED; }

    /** A limited roll with every frame shot. An unlimited roll is never full. */
    public boolean full() { return !unlimited() && shot >= frames; }

    /**
     * One frame was taken. COUNTED: counted; LAST: counted and that was the last frame (show the
     * "roll finished" screen); OVER: the roll was already full, not counted.
     */
    public int onFrame() {
        if (full()) return OVER;
        shot++;
        return full() ? LAST : COUNTED;
    }

    /** Several frames at once (burst, or found later through the card index). Returns the last result. */
    public int onFrames(int n) {
        int r = COUNTED;
        for (int i = 0; i < n; i++) r = onFrame();
        return r;
    }

    public int framesLeft() { return unlimited() ? -1 : Math.max(0, frames - shot); }

    /** Frame counter window: "12 / 36", or "47" on an unlimited roll. */
    public String counter() { return unlimited() ? String.valueOf(shot) : shot + " / " + frames; }

    public void setPush(int p) { push = Math.max(PUSH_MIN, Math.min(PUSH_MAX, p)); }

    /** Box ISO pushed or pulled: iso × 2^push (shown only; 0 stays 0 = unknown). */
    public int isoFor(int boxIso) {
        if (boxIso <= 0) return 0;
        return push >= 0 ? boxIso << push : boxIso >> -push;
    }

    /** Next free roll id after the highest one used, "R0001" first. */
    public static String nextId(String lastId) {
        int n = 0;
        if (lastId != null && lastId.length() > 1 && lastId.charAt(0) == 'R') {
            try { n = Integer.parseInt(lastId.substring(1)); } catch (NumberFormatException ignored) {}
        }
        String s = String.valueOf(n + 1);
        while (s.length() < 4) s = "0" + s;
        return "R" + s;
    }

    /** Next length in LENGTHS after current (wraps), for ◀▶ on the load screen. */
    public static int nextLength(int current, int dir) {
        int i = 0;
        for (int k = 0; k < LENGTHS.length; k++) if (LENGTHS[k] == current) i = k;
        i = (i + (dir < 0 ? LENGTHS.length - 1 : 1)) % LENGTHS.length;
        return LENGTHS[i];
    }

    // ---------------------------------------------------------------- ROLL.TXT

    /** {@code id=R0012;film=Portrait film;frames=36;shot=12;push=1;blind=1;lock=0;viewed=0;edited=0;start=...} */
    public String toLine() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("id", id);
        m.put("film", film);
        m.put("frames", String.valueOf(frames));
        m.put("shot", String.valueOf(shot));
        m.put("push", String.valueOf(push));
        m.put("blind", blind ? "1" : "0");
        m.put("lock", lock ? "1" : "0");
        m.put("viewed", String.valueOf(viewed));
        m.put("edited", edited ? "1" : "0");
        m.put("start", start);
        if (rec0 >= 0) m.put("rec0", String.valueOf(rec0));
        if (firstFile != null) m.put("first", firstFile);
        if (lastFile != null) m.put("last", lastFile);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append('=').append(esc(e.getValue()));
        }
        return sb.toString();
    }

    /** Parses toLine(); null when the line has no id (empty or damaged file: no open roll). */
    public static Roll parse(String line) {
        if (line == null) return null;
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (String part : line.trim().split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) m.put(part.substring(0, eq), unesc(part.substring(eq + 1)));
        }
        String id = m.get("id");
        if (id == null || id.length() == 0) return null;
        Roll r = new Roll(id, m.get("film"), num(m.get("frames"), 0), m.get("start"));
        r.shot = Math.max(0, num(m.get("shot"), 0));
        r.setPush(num(m.get("push"), 0));
        r.blind = "1".equals(m.get("blind"));
        r.lock = "1".equals(m.get("lock"));
        r.viewed = Math.max(0, num(m.get("viewed"), 0));
        r.edited = "1".equals(m.get("edited"));
        r.rec0 = numL(m.get("rec0"), -1);
        r.firstFile = m.get("first");
        r.lastFile = m.get("last");
        return r;
    }

    // ---------------------------------------------------------------- ROLLS.CSV

    /** One ROLLS.CSV row (no newline) for a roll that ended at end with how = DONE / EARLY / DROPPED. */
    public String csvRow(String end, String how, int boxIso) {
        int iso = isoFor(boxIso);
        return csv(id) + "," + csv(film) + "," + push + "," + (iso > 0 ? String.valueOf(iso) : "") + "," + frames + ","
                + shot + "," + csv(start) + "," + csv(end) + "," + csv(firstFile) + "," + csv(lastFile) + ","
                + csv(how) + "," + viewed + "," + (edited ? 1 : 0);
    }

    /** How a roll that is being finished now ended: all frames shot = DONE, else EARLY. */
    public String endedHow() { return full() ? DONE : EARLY; }

    // ---------------------------------------------------------------- helpers

    /** RFC 4180 field: quoted when it holds a comma, quote or newline. */
    static String csv(String s) {
        if (s == null) return "";
        if (s.indexOf(',') < 0 && s.indexOf('"') < 0 && s.indexOf('\n') < 0 && s.indexOf('\r') < 0) return s;
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    /** ROLL.TXT value: % ; = and newlines as %XX, so a film name may hold any of them. */
    static String esc(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' || c == ';' || c == '=' || c == '\n' || c == '\r') {
                sb.append('%').append(Character.toUpperCase(Character.forDigit(c >> 4, 16))).append(Character.toUpperCase(Character.forDigit(c & 15, 16)));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    static String unesc(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length()) {
                int hi = Character.digit(s.charAt(i + 1), 16), lo = Character.digit(s.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) { sb.append((char) (hi * 16 + lo)); i += 2; continue; }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static int num(String s, int def) {
        if (s == null) return def;
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return def; }
    }

    private static long numL(String s, long def) {
        if (s == null) return def;
        try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return def; }
    }
}
