package pmca.superapp.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes recipe keys in two stages and reads them back (07 G3). Plain JVM, tested in CoreTests.
 *
 * Stage 1 holds the style keys. When the body changes Creative Style, Picture Effect or Pro Color
 * it may reset contrast, saturation, sharpness and the like to that style's defaults ⚠, so those go
 * in stage 2, written after the camera has taken the style. The read-back lists every key whose value
 * is not what was asked: the body refused or clamped it.
 *
 * The staging idea and the read-back come from JPEGCAM's HardwareRecipeApplier (method only: that
 * app has no licence, no code was taken). Its stage 1 also lists "creative-style", "vignette" and
 * "vignetting"; those keys do not exist on the a6000 3.21 / a6500 1.06 firmware.
 */
public final class RecipeWriter {
    private RecipeWriter() {}

    public interface Target {
        /** Writes the keys (one setParameters call, with the backend's key-by-key fallback). */
        int write(Map<String, String> kv);

        /** Current parameters, as Camera.Parameters.flatten() split into a map. */
        Map<String, String> read();
    }

    /** Style keys, written first. "pro-color-mode" exists on the a6500 only. */
    public static final String[] STAGE1 = {"color-mode", "picture-effect", "pro-color-mode"};

    public static boolean isStage1(String key) {
        for (String k : STAGE1) if (k.equals(key)) return true;
        return false;
    }

    /** Splits an ordered key map into [stage 1, stage 2], keeping the order inside each. Empty stages are kept. */
    public static List<Map<String, String>> stages(Map<String, String> kv) {
        Map<String, String> s1 = new LinkedHashMap<String, String>(), s2 = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> e : kv.entrySet()) (isStage1(e.getKey()) ? s1 : s2).put(e.getKey(), e.getValue());
        List<Map<String, String>> out = new ArrayList<Map<String, String>>();
        out.add(s1);
        out.add(s2);
        return out;
    }

    /** Writes stage 1, then stage 2, then reads back. Returns "key=wanted→got" for each key that did not stick. */
    public static List<String> apply(Map<String, String> kv, Target t) {
        for (Map<String, String> stage : stages(kv)) if (!stage.isEmpty()) t.write(stage);
        return refused(kv, t.read());
    }

    public static List<String> refused(Map<String, String> wanted, Map<String, String> got) {
        List<String> out = new ArrayList<String>();
        for (Map.Entry<String, String> e : wanted.entrySet()) {
            String g = got.get(e.getKey());
            if (!same(e.getValue(), g)) out.add(e.getKey() + "=" + e.getValue() + "→" + (g == null ? "∅" : g));
        }
        return out;
    }

    /** Equal as text, as integers ("+1" = "1") or as comma lists of integers ("1024, 0" = "1024,0"); booleans ignore case. */
    static boolean same(String want, String got) {
        if (want == null) return got == null;
        if (got == null) return false;
        String a = want.trim(), b = got.trim();
        if (a.equalsIgnoreCase(b)) return true;
        String[] x = a.split(","), y = b.split(",");
        if (x.length != y.length) return false;
        for (int i = 0; i < x.length; i++) {
            try {
                if (Integer.parseInt(plain(x[i])) != Integer.parseInt(plain(y[i]))) return false;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }

    private static String plain(String s) {
        s = s.trim();
        return s.startsWith("+") ? s.substring(1) : s;
    }
}
