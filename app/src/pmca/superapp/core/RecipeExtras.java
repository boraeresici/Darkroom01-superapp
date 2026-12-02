package pmca.superapp.core;

/**
 * Recipe fields beyond the basic ones (02_tarifler_ve_renk.md §5.1), described as a table so the
 * model, validation, UI and backends share one list. Wire keys come from rea-datas/maps/pkeys_*.tsv
 * and were checked against the ParametersModifier setters in the a6000 CameraEx.java: each setter
 * writes exactly this key. Plain JVM.
 */
public final class RecipeExtras {
    private RecipeExtras() {}

    public static final class Def {
        public final String key, label;
        public final boolean isInt;
        /** Picture Effect this belongs to, or null if it always applies. */
        public final String effect;
        Def(String key, String label, boolean isInt, String effect) {
            this.key = key; this.label = label; this.isInt = isInt; this.effect = effect;
        }
    }

    public static final String K_EXPOSURE = "exposure-compensation";
    /** ISO AUTO minimum shutter; raw value from CameraMath.MIN_SHUTTER_RAW (03 §4.1). */
    public static final String K_MIN_SHUTTER = "auto-shutter-low-limit";
    public static final String[] DEPTH_TYPES = {"red", "green", "blue", "cyan", "magenta", "yellow"};
    public static final String[] DEPTH_LABELS = {"Kırmızı", "Yeşil", "Mavi", "Camgöbeği", "Macenta", "Sarı"};

    public static String depthKey(String type) { return "color-depth-" + type; }

    public static final Def[] ALL = {
            new Def(K_EXPOSURE, "Pozlama telafisi", true, null),
            new Def(K_MIN_SHUTTER, "ISO AUTO min. enstantane", true, null),
            new Def("color-depth-red", "Renk derinliği: Kırmızı", true, null),
            new Def("color-depth-green", "Renk derinliği: Yeşil", true, null),
            new Def("color-depth-blue", "Renk derinliği: Mavi", true, null),
            new Def("color-depth-cyan", "Renk derinliği: Camgöbeği", true, null),
            new Def("color-depth-magenta", "Renk derinliği: Macenta", true, null),
            new Def("color-depth-yellow", "Renk derinliği: Sarı", true, null),
            new Def("pe-toy-camera-effect", "Ton", false, "toy-camera"),
            new Def("pe-toy-camera-tuning", "Ayar", true, "toy-camera"),
            new Def("pe-soft-high-key-effect", "Ton", false, "soft-high-key"),
            new Def("pe-soft-focus-effect-level", "Seviye", true, "soft-focus"),
            new Def("pe-part-color-effect", "Kalan renk", false, "part-color"),
            new Def("pe-posterization-effect", "Tür", false, "posterization"),
            new Def("pe-rough-mono-effect-level", "Seviye", true, "rough-mono"),
            new Def("pe-hdr-art-effect-level", "Seviye", true, "hdr-art"),
            new Def("pe-watercolor-effect-level", "Seviye", true, "watercolor"),
            new Def("pe-illust-effect-level", "Seviye", true, "illust"),
            new Def("pe-miniature-focus-area", "Netlik alanı", false, "miniature"),
    };

    public static Def find(String key) {
        for (Def d : ALL) if (d.key.equals(key)) return d;
        return null;
    }

    /** Sub-settings of one Picture Effect (empty for "off" and effects without options). */
    public static java.util.List<Def> forEffect(String effect) {
        java.util.List<Def> l = new java.util.ArrayList<Def>();
        if (effect == null) return l;
        for (Def d : ALL) if (effect.equals(d.effect)) l.add(d);
        return l;
    }
}
