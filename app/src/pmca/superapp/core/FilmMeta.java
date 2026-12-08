package pmca.superapp.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the film shelf knows about a profile (prd/08 §4): shelf category, box ISO, suggested frame
 * count, process and tags. Stored in the profile line as extra "film.*" keys after the recipe
 * ({@code name<TAB>contrast=-1;...;film.kind=neg;film.iso=400}). Recipe.fromMap ignores keys it
 * does not know, so 0.4.0 and older read such a line unchanged (a third TAB column would not be:
 * its text would end up inside the last recipe value). Plain JVM, unit-tested.
 */
public final class FilmMeta {
    public static final String PREFIX = "film.";

    /** Shelves, in display order. RECENT is computed, MINE holds everything without a kind. */
    public static final String RECENT = "recent", NEG = "neg", SLIDE = "slide", BW = "bw", INSTANT = "instant", MINE = "mine";
    public static final String[] SHELVES = {RECENT, NEG, SLIDE, BW, INSTANT, MINE};

    public static final FilmMeta EMPTY = new FilmMeta(null, 0, 0, null, Collections.<String>emptyList());

    /** NEG / SLIDE / BW / INSTANT, or null (shelf "mine"). */
    public final String kind;
    /** Box ISO, 0 = not given. */
    public final int iso;
    /** Suggested roll length, 0 = not given. */
    public final int frames;
    /** "c41", "e6", "bw", "instant" or a free word; null = the kind's usual one. */
    public final String process;
    public final List<String> tags;

    public FilmMeta(String kind, int iso, int frames, String process, List<String> tags) {
        this.kind = known(kind);
        this.iso = Math.max(0, iso);
        this.frames = Math.max(0, frames);
        this.process = word(process);
        List<String> t = new ArrayList<String>();
        if (tags != null) for (String s : tags) { String w = word(s); if (w != null && !t.contains(w)) t.add(w); }
        this.tags = Collections.unmodifiableList(t);
    }

    public static FilmMeta of(String kind, int iso, int frames, String... tags) {
        List<String> t = new ArrayList<String>();
        Collections.addAll(t, tags);
        return new FilmMeta(kind, iso, frames, null, t);
    }

    public boolean isEmpty() { return kind == null && iso == 0 && frames == 0 && process == null && tags.isEmpty(); }

    /** The shelf this film sits on (never RECENT). */
    public String shelf() { return kind == null ? MINE : kind; }

    /** Process shown on the card: the given one, else the kind's usual one, else null. */
    public String processOrDefault() {
        if (process != null) return process;
        if (NEG.equals(kind)) return "c41";
        if (SLIDE.equals(kind)) return "e6";
        if (BW.equals(kind)) return "bw";
        if (INSTANT.equals(kind)) return "instant";
        return null;
    }

    /** Reads the film.* keys of a split profile line; EMPTY when there are none. */
    public static FilmMeta from(Map<String, String> m) {
        String kind = m.get(PREFIX + "kind");
        String tags = m.get(PREFIX + "tags");
        List<String> t = new ArrayList<String>();
        if (tags != null) for (String s : tags.split(",")) t.add(s);
        FilmMeta f = new FilmMeta(kind, num(m.get(PREFIX + "iso")), num(m.get(PREFIX + "frames")), m.get(PREFIX + "process"), t);
        return f.isEmpty() ? EMPTY : f;
    }

    /** The film.* keys, in a fixed order; empty for EMPTY. */
    public Map<String, String> toMap() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        if (kind != null) m.put(PREFIX + "kind", kind);
        if (iso > 0) m.put(PREFIX + "iso", String.valueOf(iso));
        if (frames > 0) m.put(PREFIX + "frames", String.valueOf(frames));
        if (process != null) m.put(PREFIX + "process", process);
        if (!tags.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String s : tags) sb.append(sb.length() > 0 ? "," : "").append(s);
            m.put(PREFIX + "tags", sb.toString());
        }
        return m;
    }

    /** ";film.kind=neg;..." to append after a serialized recipe; "" when empty. */
    public String serialize() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : toMap().entrySet()) sb.append(';').append(e.getKey()).append('=').append(e.getValue());
        return sb.toString();
    }

    // ---------------------------------------------------------------- shelves

    /** Indexes into profiles for one shelf, in profile order; RECENT follows the recent list order. */
    public static List<Integer> shelf(List<ProfileStore.Profile> profiles, String shelf, List<String> recent) {
        List<Integer> out = new ArrayList<Integer>();
        if (RECENT.equals(shelf)) {
            if (recent != null) for (String name : recent) {
                for (int i = 0; i < profiles.size(); i++) if (profiles.get(i).name.equals(name)) { out.add(i); break; }
            }
            return out;
        }
        for (int i = 0; i < profiles.size(); i++) if (profiles.get(i).meta.shelf().equals(shelf)) out.add(i);
        return out;
    }

    /** Shelves that have at least one film, in SHELVES order (the shelf screen opens on the first). */
    public static List<String> shelves(List<ProfileStore.Profile> profiles, List<String> recent) {
        List<String> out = new ArrayList<String>();
        for (String s : SHELVES) if (!shelf(profiles, s, recent).isEmpty()) out.add(s);
        return out;
    }

    // ---------------------------------------------------------------- recently used

    /** used goes first, no duplicates, at most max names. */
    public static List<String> recentAdd(List<String> recent, String used, int max) {
        List<String> out = new ArrayList<String>();
        if (used != null && used.length() > 0) out.add(used);
        if (recent != null) for (String s : recent) if (!out.contains(s) && out.size() < max) out.add(s);
        while (out.size() > Math.max(0, max)) out.remove(out.size() - 1);
        return out;
    }

    /** Drops names no profile has any more (deleted or renamed). */
    public static List<String> recentPrune(List<String> recent, List<ProfileStore.Profile> profiles) {
        List<String> out = new ArrayList<String>();
        if (recent == null) return out;
        for (String s : recent) for (ProfileStore.Profile p : profiles) if (p.name.equals(s)) { out.add(s); break; }
        return out;
    }

    /** For SharedPreferences: one name per line (profile names never contain a newline). */
    public static String recentJoin(List<String> recent) {
        StringBuilder sb = new StringBuilder();
        for (String s : recent) sb.append(sb.length() > 0 ? "\n" : "").append(s);
        return sb.toString();
    }

    public static List<String> recentSplit(String s) {
        List<String> out = new ArrayList<String>();
        if (s == null) return out;
        for (String line : s.split("\n")) if (line.length() > 0 && !out.contains(line)) out.add(line);
        return out;
    }

    // ---------------------------------------------------------------- helpers

    private static String known(String k) {
        if (k == null) return null;
        k = k.trim().toLowerCase(java.util.Locale.ROOT);
        return NEG.equals(k) || SLIDE.equals(k) || BW.equals(k) || INSTANT.equals(k) ? k : null;
    }

    /** A value safe inside the profile line: no ; = , TAB or newline. */
    private static String word(String s) {
        if (s == null) return null;
        s = s.replace(';', ' ').replace('=', ' ').replace(',', ' ').replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
        return s.length() == 0 ? null : s;
    }

    private static int num(String s) {
        if (s == null) return 0;
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return 0; }
    }

    @Override public boolean equals(Object o) { return o instanceof FilmMeta && ((FilmMeta) o).toMap().equals(toMap()); }

    @Override public int hashCode() { return toMap().hashCode(); }

    @Override public String toString() { return toMap().toString(); }
}
