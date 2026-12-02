package pmca.superapp.platform;

/**
 * Which screen is active (LCD, finder, HDMI) and the HDMI graphics layer.
 *
 * Clean HDMI (PMCA-HDMICam, MIT): while a PMCA app owns the screen the body draws none of its own
 * indicators, so the output is clean as long as the app itself draws nothing over the preview.
 * That method always works; the app hides its HUD, menu and toasts.
 *
 * Experimental: Sony's DisplayManager.setOSDOutput(DEVICE_ID_HDMI, OSD_OUTPUT_OFF) (both bodies,
 * fw_*.norm) should switch the graphics layer off on HDMI only, leaving our HUD on the LCD.
 * ⚠ To verify on the body.
 */
public interface DisplayControl {
    String PANEL = "DEVICE_ID_PANEL", FINDER = "DEVICE_ID_FINDER", HDMI = "DEVICE_ID_HDMI", NONE = "DEVICE_ID_NONE";

    interface Listener { void onDisplayChanged(String activeDevice); }

    /** Camera roll from the level sensor (a6500 only). ⚠ Unit assumed to be degrees. */
    interface RollListener { void onRoll(int value); }

    /** One of the DEVICE_ID_* strings. */
    String activeDevice();

    boolean hdmiConnected();

    /** Graphics (our UI) on the HDMI output on/off. Returns false if the call is not available. */
    boolean setHdmiGraphics(boolean on);

    void setListener(Listener l);

    /**
     * Battery saving during long sequences (03 §4.2): off = no output on LCD/finder
     * (switchDisplayOutputTo(DEVICE_ID_NONE), as in TimeLapse, MIT); on = back to the device that
     * was active before. Returns false if the call failed or HDMI is the active output.
     */
    boolean setScreenOff(boolean off);

    boolean isScreenOff();

    /** Level sensor (a6500, DisplayManager.setOrientationRollListener). null releases. Returns false if absent. */
    boolean setRollListener(RollListener l);

    /** Must be called in onPause: screen back on, HDMI graphics back on, listeners released, Sony object released. */
    void release();
}
