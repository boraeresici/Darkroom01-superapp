package pmca.superapp.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Helpers for the Camera.Parameters flatten() format ("k=v;k=v"). Values never contain ';'
 * (Android's own unflatten splits on it as well). Plain JVM, unit-tested.
 */
public final class Flat {
    private Flat() {}

    public static Map<String, String> split(String flat) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        if (flat == null) return m;
        for (String part : flat.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            m.put(part.substring(0, eq), part.substring(eq + 1));
        }
        return m;
    }

    public static String join(Map<String, String> m) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    /**
     * Keys that describe capabilities or state reported by the body, never something to write back:
     * supported lists, ranges, "-supported" flags.
     */
    public static boolean isReadOnlyKey(String k) {
        return k.endsWith("-values") || k.endsWith("-supported") || k.startsWith("max-")
                || k.startsWith("min-") || k.endsWith("-step") || k.startsWith("supported-")
                || k.endsWith("-range");
    }

    /** Writable keys whose value in {@code snapshot} differs from {@code current}. */
    public static Map<String, String> diff(Map<String, String> snapshot, Map<String, String> current) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> e : snapshot.entrySet()) {
            String k = e.getKey();
            if (isReadOnlyKey(k)) continue;
            String now = current.get(k);
            if (now == null || !now.equals(e.getValue())) out.put(k, e.getValue());
        }
        return out;
    }

    /**
     * Restore order: write {@link Recipe#KEYS} in their own order last, so the white balance mode
     * lands before its temperature and shift.
     */
    public static List<String> restoreOrder(Map<String, String> diff) {
        List<String> first = new ArrayList<String>(), last = new ArrayList<String>();
        for (String k : diff.keySet()) (isRecipeKey(k) ? last : first).add(k);
        List<String> ordered = new ArrayList<String>(first);
        for (String k : Recipe.KEYS) if (last.contains(k)) ordered.add(k);
        return ordered;
    }

    private static boolean isRecipeKey(String k) {
        for (String r : Recipe.KEYS) if (r.equals(k)) return true;
        return false;
    }
}
