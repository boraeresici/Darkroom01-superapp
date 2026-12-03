package pmca.superapp.ui;

import pmca.superapp.core.Lang;

/**
 * Shared on-screen strings in the current language ({@link Lang}). The fields are reassigned by
 * {@link #apply()} after a language switch, so read them when a page is built, never cache them.
 * ⚠ The body's font has not been checked for ş/ğ/ı/İ yet; English (the default) is plain ASCII
 * apart from the ▲▼◀▶● key symbols.
 */
public final class Strings {
    private Strings() {}

    public static final String APP = "Darkroom";
    public static String HINT_NAV, HINT_LIVE, RUNNING_HINT;
    public static String MODES, RECIPE, PROFILES, INTERVAL, FOCUS, BRACKET, BULB, DISPLAY, CLEAN_HDMI,
            DIM_SCREEN, ASTRO, LEVEL, SETTINGS, DEBUG, ABOUT, EXIT, BACK_TO_LIVE, LANGUAGE;
    public static String START, ON, OFF;
    public static String EXIT_POLICY, EXIT_KEEP, EXIT_RESTORE;

    static { apply(); }

    /** Fills the fields for {@link Lang}'s current language. */
    public static void apply() {
        HINT_NAV = Lang.t("▲▼ select  ◀▶ change  ● confirm  MENU back", "▲▼ seç  ◀▶ değiştir  ● onayla  MENU geri");
        HINT_LIVE = Lang.t("MENU: menu  C1: grid  C2: frame  DISP: HUD", "MENU: menü  C1: ızgara  C2: çerçeve  DISP: HUD");
        RUNNING_HINT = Lang.t("MENU / ● : stop", "MENU / ● : durdur");

        MODES = Lang.t("Modes", "Modlar");
        RECIPE = Lang.t("Recipe (colour)", "Recipe (renk)");
        PROFILES = Lang.t("Profiles", "Profiller");
        INTERVAL = "Interval / time-lapse";
        FOCUS = "Focus stack";
        BRACKET = Lang.t("Exposure bracket", "Pozlama bracket");
        BULB = Lang.t("Bulb timer", "Bulb zamanlayıcı");
        DISPLAY = Lang.t("Display (HUD)", "Ekran (HUD)");
        CLEAN_HDMI = Lang.t("Clean HDMI output", "Temiz HDMI çıkışı");
        DIM_SCREEN = Lang.t("Dim the screen", "Ekranı karart");
        ASTRO = "Astro";
        LEVEL = Lang.t("Level", "Su terazisi");
        SETTINGS = Lang.t("Settings", "Ayarlar");
        DEBUG = Lang.t("Device info", "Cihaz bilgisi");
        ABOUT = Lang.t("About", "Hakkında");
        EXIT = Lang.t("Exit", "Çıkış");
        BACK_TO_LIVE = Lang.t("Live view", "Canlı görüntü");
        LANGUAGE = Lang.t("Language", "Dil");

        START = Lang.t("Start", "Başlat");
        ON = Lang.t("On", "Açık");
        OFF = Lang.t("Off", "Kapalı");

        EXIT_POLICY = Lang.t("Settings on exit", "Çıkışta ayarlar");
        EXIT_KEEP = Lang.t("Keep", "Kalıcı bırak");
        EXIT_RESTORE = Lang.t("Restore", "Geri yükle");
    }
}
