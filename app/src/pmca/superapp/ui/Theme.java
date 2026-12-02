package pmca.superapp.ui;

/** Colours. Red night mode (astro) swaps the palette for the whole UI layer. */
public final class Theme {
    private Theme() {}

    public static int ACCENT = 0xFFFF8C1A;
    public static int TEXT = 0xFFFFFFFF;
    public static int TEXT_ON_ACCENT = 0xFF000000;
    public static int DIM = 0xFF8A8A8A;
    public static int HUD = 0xB0FFFFFF;

    private static boolean red;

    public static boolean isRed() { return red; }

    public static void setRed(boolean on) {
        red = on;
        if (on) {
            ACCENT = 0xFF7A0000; TEXT = 0xFFB00000; TEXT_ON_ACCENT = 0xFF000000; DIM = 0xFF600000; HUD = 0x90A00000;
        } else {
            ACCENT = 0xFFFF8C1A; TEXT = 0xFFFFFFFF; TEXT_ON_ACCENT = 0xFF000000; DIM = 0xFF8A8A8A; HUD = 0xB0FFFFFF;
        }
    }
}
