package pmca.superapp.core;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A colour recipe. Every field is optional: null means "leave the camera's value alone".
 *
 * Field names in the serialized form are the Camera.Parameters wire keys
 * (rea-datas/maps/pkeys_*.tsv), so a recipe line can be compared with flatten() output directly.
 * No android.* imports: unit-tested on the plain JVM.
 */
public final class Recipe {
    public static final String K_COLOR_MODE = "color-mode";
    public static final String K_CONTRAST = "contrast";
    public static final String K_SATURATION = "saturation";
    public static final String K_SHARPNESS = "sharpness";
    public static final String K_WB = "whitebalance";
    public static final String K_COLOR_TEMP = "color-temperture-white-balance"; // sic, Sony spelling
    public static final String K_WB_AB = "light-balance-for-white-balance";
    public static final String K_WB_GM = "color-compensation-for-white-balance";
    public static final String K_EFFECT = "picture-effect";
    public static final String K_DRO_MODE = "dro-mode";
    public static final String K_DRO_LEVEL = "dro-level";

    /** The basic keys, in apply order (white balance before its temperature/shift). */
    public static final String[] CORE_KEYS = {
            K_COLOR_MODE, K_CONTRAST, K_SATURATION, K_SHARPNESS,
            K_WB, K_COLOR_TEMP, K_WB_AB, K_WB_GM,
            K_EFFECT, K_DRO_MODE, K_DRO_LEVEL,
    };

    /** Every key a recipe may write: core keys, then {@link RecipeExtras#ALL} (effect before its options). */
    public static final String[] KEYS;
    static {
        KEYS = new String[CORE_KEYS.length + RecipeExtras.ALL.length];
        System.arraycopy(CORE_KEYS, 0, KEYS, 0, CORE_KEYS.length);
        for (int i = 0; i < RecipeExtras.ALL.length; i++) KEYS[CORE_KEYS.length + i] = RecipeExtras.ALL[i].key;
    }

    /** Colour temperature only takes effect with this white balance. */
    public static final String WB_COLOR_TEMP = "color-temp";

    public String colorMode;
    public Integer contrast, saturation, sharpness;
    public String whiteBalance;
    public Integer colorTemp;
    public Integer wbAB, wbGM;
    public String pictureEffect;
    public String droMode;
    public Integer droLevel;
    /**
     * Exposure compensation (index units), colour depth per channel and Picture Effect options:
     * wire key → value, only keys from {@link RecipeExtras#ALL}.
     */
    public final Map<String, String> extra = new LinkedHashMap<String, String>();

    public Integer extraInt(String key) { return num(extra.get(key)); }

    public void setExtra(String key, Object v) {
        if (v == null) extra.remove(key); else extra.put(key, String.valueOf(v));
    }

    public Recipe copy() { return fromMap(toMap()); }

    public boolean isEmpty() { return toMap().isEmpty(); }

    /**
     * A Picture Effect is on: the body then ignores the Creative Style and applies the effect to
     * JPEG only (it silently drops in RAW and RAW+JPEG).
     */
    public boolean jpegOnly() { return pictureEffect != null && !"off".equals(pictureEffect); }

    /** Non-null fields as wire key → string value, in {@link #KEYS} order. */
    public Map<String, String> toMap() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        put(m, K_COLOR_MODE, colorMode);
        put(m, K_CONTRAST, contrast);
        put(m, K_SATURATION, saturation);
        put(m, K_SHARPNESS, sharpness);
        put(m, K_WB, whiteBalance);
        put(m, K_COLOR_TEMP, colorTemp);
        put(m, K_WB_AB, wbAB);
        put(m, K_WB_GM, wbGM);
        put(m, K_EFFECT, pictureEffect);
        put(m, K_DRO_MODE, droMode);
        put(m, K_DRO_LEVEL, droLevel);
        for (RecipeExtras.Def d : RecipeExtras.ALL) put(m, d.key, str(extra.get(d.key)));
        return m;
    }

    public static Recipe fromMap(Map<String, String> m) {
        Recipe r = new Recipe();
        r.colorMode = str(m.get(K_COLOR_MODE));
        r.contrast = num(m.get(K_CONTRAST));
        r.saturation = num(m.get(K_SATURATION));
        r.sharpness = num(m.get(K_SHARPNESS));
        r.whiteBalance = str(m.get(K_WB));
        r.colorTemp = num(m.get(K_COLOR_TEMP));
        r.wbAB = num(m.get(K_WB_AB));
        r.wbGM = num(m.get(K_WB_GM));
        r.pictureEffect = str(m.get(K_EFFECT));
        r.droMode = str(m.get(K_DRO_MODE));
        r.droLevel = num(m.get(K_DRO_LEVEL));
        for (RecipeExtras.Def d : RecipeExtras.ALL) {
            String v = str(m.get(d.key));
            if (v != null && (!d.isInt || num(v) != null)) r.extra.put(d.key, v);
        }
        return r;
    }

    /** "key=value;key=value", the same shape as Camera.Parameters.flatten(). */
    public String serialize() { return Flat.join(toMap()); }

    public static Recipe parse(String s) { return fromMap(Flat.split(s)); }

    @Override public boolean equals(Object o) {
        return o instanceof Recipe && ((Recipe) o).toMap().equals(toMap());
    }

    @Override public int hashCode() { return toMap().hashCode(); }

    @Override public String toString() { return serialize(); }

    private static void put(Map<String, String> m, String k, Object v) {
        if (v != null) m.put(k, String.valueOf(v));
    }

    private static String str(String s) { return s == null || s.length() == 0 ? null : s; }

    private static Integer num(String s) {
        if (s == null) return null;
        try { return Integer.valueOf(s.trim()); } catch (NumberFormatException e) { return null; }
    }
}
