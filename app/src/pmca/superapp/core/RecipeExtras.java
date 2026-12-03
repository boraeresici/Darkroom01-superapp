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
        public final String key;
        private final String en, tr;
        public final boolean isInt;
        /** Picture Effect this belongs to, or null if it always applies. */
        public final String effect;
        Def(String key, String en, String tr, boolean isInt, String effect) {
            this.key = key; this.en = en; this.tr = tr; this.isInt = isInt; this.effect = effect;
        }

        /** Name inside its own page (the colour of a colour-depth channel, an effect's sub-setting). */
        public String shortLabel() { return Lang.t(en, tr); }

        /** Full name, e.g. for warnings: colour-depth channels get their prefix. */
        public String label() {
            return key.startsWith("color-depth-") ? Lang.t("Colour depth: ", "Renk derinliği: ") + shortLabel() : shortLabel();
        }
    }

    public static final String K_EXPOSURE = "exposure-compensation";
    /** ISO AUTO minimum shutter; raw value from CameraMath.MIN_SHUTTER_RAW (03 §4.1). */
    public static final String K_MIN_SHUTTER = "auto-shutter-low-limit";
    public static final String[] DEPTH_TYPES = {"red", "green", "blue", "cyan", "magenta", "yellow"};

    public static String depthKey(String type) { return "color-depth-" + type; }

    public static final Def[] ALL = {
            new Def(K_EXPOSURE, "Exposure compensation", "Pozlama telafisi", true, null),
            new Def(K_MIN_SHUTTER, "ISO AUTO min. shutter", "ISO AUTO min. enstantane", true, null),
            new Def("color-depth-red", "Red", "Kırmızı", true, null),
            new Def("color-depth-green", "Green", "Yeşil", true, null),
            new Def("color-depth-blue", "Blue", "Mavi", true, null),
            new Def("color-depth-cyan", "Cyan", "Camgöbeği", true, null),
            new Def("color-depth-magenta", "Magenta", "Macenta", true, null),
            new Def("color-depth-yellow", "Yellow", "Sarı", true, null),
            new Def("pe-toy-camera-effect", "Tone", "Ton", false, "toy-camera"),
            new Def("pe-toy-camera-tuning", "Tuning", "Ayar", true, "toy-camera"),
            new Def("pe-soft-high-key-effect", "Tone", "Ton", false, "soft-high-key"),
            new Def("pe-soft-focus-effect-level", "Level", "Seviye", true, "soft-focus"),
            new Def("pe-part-color-effect", "Colour kept", "Kalan renk", false, "part-color"),
            new Def("pe-posterization-effect", "Type", "Tür", false, "posterization"),
            new Def("pe-rough-mono-effect-level", "Level", "Seviye", true, "rough-mono"),
            new Def("pe-hdr-art-effect-level", "Level", "Seviye", true, "hdr-art"),
            new Def("pe-watercolor-effect-level", "Level", "Seviye", true, "watercolor"),
            new Def("pe-illust-effect-level", "Level", "Seviye", true, "illust"),
            new Def("pe-miniature-focus-area", "Focus area", "Netlik alanı", false, "miniature"),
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
