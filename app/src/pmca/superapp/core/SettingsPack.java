package pmca.superapp.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A settings pack (prd/10 D-4): the recipe plus a short white list of shooting settings, taken from
 * the camera's flatten() and written back later. Stored in {@code DARKROOM/PACKS.TXT}, one per line
 * ({@code name<TAB>k=v;...}), the same plain text as profiles. Picture quality ("storage-fmt") is left
 * out on purpose: switching to RAW only can restart an a6000 (BodyQuirks.rawOnlyRisk).
 * Plain JVM, unit-tested.
 */
public final class SettingsPack {
    private SettingsPack() {}

    /** Shooting settings a pack carries besides the recipe keys (EV is already a recipe extra; listed for packs from older recipes). */
    public static final String[] SHOOTING_KEYS = {
            "exposure-compensation", "iso-sensitivity", "drive-mode", "focus-mode", "long-exposure-nr",
    };

    /** Every key a pack may hold: the recipe keys, then SHOOTING_KEYS. */
    public static List<String> keys() {
        List<String> l = new ArrayList<String>();
        for (String k : Recipe.KEYS) l.add(k);
        for (String k : SHOOTING_KEYS) if (!l.contains(k)) l.add(k);
        return l;
    }

    /** Pack from the camera's current parameters: white-listed keys that are present, in keys() order. */
    public static Map<String, String> capture(Map<String, String> flat) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (String k : keys()) {
            String v = flat.get(k);
            if (v != null && v.length() > 0 && v.indexOf(';') < 0) m.put(k, v);
        }
        return m;
    }

    /** Drops anything a hand-edited pack line holds outside the white list. */
    public static Map<String, String> sanitize(Map<String, String> pack) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (String k : keys()) if (pack.containsKey(k)) m.put(k, pack.get(k));
        return m;
    }

    /**
     * What to write to bring the camera to the pack, in write order (Flat.restoreOrder: other keys first,
     * then recipe keys in Recipe.KEYS order, like the crash restore). Keys the body does not report are skipped.
     */
    public static Map<String, String> plan(Map<String, String> pack, Map<String, String> current) {
        Map<String, String> want = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> e : sanitize(pack).entrySet()) if (current.containsKey(e.getKey())) want.put(e.getKey(), e.getValue());
        Map<String, String> diff = Flat.diff(want, current);
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (String k : Flat.restoreOrder(diff)) out.put(k, diff.get(k));
        return out;
    }

    public static String serialize(String name, Map<String, String> pack) {
        return name.replace('\t', ' ').replace('\n', ' ').trim() + "\t" + Flat.join(sanitize(pack));
    }

    /** Parses one PACKS.TXT line; null for comments, blank or damaged lines. Returns {name, Map}. */
    public static Object[] parse(String line) {
        if (line == null) return null;
        line = line.replace("\r", "");
        if (line.trim().length() == 0 || line.startsWith("#")) return null;
        int tab = line.indexOf('\t');
        if (tab <= 0) return null;
        return new Object[]{line.substring(0, tab), sanitize(Flat.split(line.substring(tab + 1)))};
    }

    /** PACKS.TXT: named packs, in file order. */
    public static final class Store {
        private final java.io.File file;
        public final List<String> names = new ArrayList<String>();
        public final List<Map<String, String>> packs = new ArrayList<Map<String, String>>();

        public Store(java.io.File file) { this.file = file; load(); }

        public void load() {
            names.clear();
            packs.clear();
            if (!file.exists()) return;
            for (String line : SessionGuard.read(file).split("\n")) {
                Object[] p = parse(line);
                if (p == null) continue;
                @SuppressWarnings("unchecked") Map<String, String> m = (Map<String, String>) p[1];
                names.add((String) p[0]);
                packs.add(m);
            }
        }

        public int size() { return names.size(); }

        /** Adds or replaces by name. */
        public void put(String name, Map<String, String> pack) {
            name = name.replace('\t', ' ').replace('\n', ' ').trim();
            int i = names.indexOf(name);
            if (i >= 0) packs.set(i, sanitize(pack)); else { names.add(name); packs.add(sanitize(pack)); }
            save();
        }

        public void remove(int i) {
            if (i < 0 || i >= names.size()) return;
            names.remove(i);
            packs.remove(i);
            save();
        }

        /** First free "<prefix> N". */
        public String nextName(String prefix) {
            for (int n = 1; ; n++) if (!names.contains(prefix + " " + n)) return prefix + " " + n;
        }

        private void save() {
            StringBuilder sb = new StringBuilder("# pmca.superapp settings packs: name<TAB>key=value;...\n");
            for (int i = 0; i < names.size(); i++) sb.append(serialize(names.get(i), packs.get(i))).append('\n');
            SessionGuard.write(file, sb.toString());
        }
    }
}
