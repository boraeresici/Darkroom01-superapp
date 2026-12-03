package pmca.superapp.core;

/**
 * UI language: English (default) or Turkish, chosen on the Display page. Every on-screen string is
 * written in both languages where it is used: {@code Lang.t("Start", "Başlat")}. Pure Java, so core
 * classes and the JVM tests use it too.
 *
 * Strings are looked up when a page or label is built, so after a switch the menu is rebuilt from
 * the root. Logs, the CSV shot log and the diagnostics dump stay in English.
 */
public final class Lang {
    private Lang() {}

    public static final String EN = "en", TR = "tr";

    private static volatile boolean turkish;

    public static void set(String code) { turkish = TR.equals(code); }

    public static String code() { return turkish ? TR : EN; }

    public static boolean isTurkish() { return turkish; }

    /** The string for the current language. */
    public static String t(String en, String tr) { return turkish ? tr : en; }

    /** Picks per language, element by element: for label arrays. */
    public static String[] t(String[] en, String[] tr) { return turkish ? tr : en; }

    /** Display names in the language's own spelling, for the language choice itself. */
    public static final String[] CODES = {EN, TR};
    public static final String[] NAMES = {"English", "Türkçe"};
}
