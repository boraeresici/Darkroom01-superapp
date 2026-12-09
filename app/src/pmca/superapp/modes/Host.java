package pmca.superapp.modes;

import pmca.superapp.camera.CameraBackend;
import pmca.superapp.core.ProfileStore;
import pmca.superapp.core.Sequencer;
import pmca.superapp.ui.Menu;

/** What a mode may use from the activity. */
public interface Host {
    CameraBackend camera();

    ProfileStore profiles();

    /** Settings packs (recipe + shooting settings), PACKS.TXT. */
    pmca.superapp.core.SettingsPack.Store packs();

    /** Call after anything that wrote camera settings (keeps the crash backup current). */
    void settingsWritten();

    void push(Menu.Page p);

    void pop();

    /** Redraw the current page (values changed). */
    void refresh();

    void toast(String msg);

    /**
     * Runs a program on the shared sequencer, with the live-view progress screen. dimScreen: turn
     * the LCD/finder off while it runs (any key brings it back for a moment; 03 §4.2).
     */
    void run(String title, Sequencer.Program p, long stepTimeoutMs, boolean dimScreen);

    /** Real wall time (camera RTC on a body). */
    pmca.superapp.core.WallTime wallNow();

    /** The sequencer clock (uptime ms), the time base of LOG.CSV rows. */
    long uptimeMs();

    /**
     * Appends text to a file under the card root, asynchronously, opening and closing it each time
     * (never held open: see platform/CardWriter). firstLineIfNew goes first into a new file.
     */
    void appendCard(String relPath, String firstLineIfNew, String text);

    boolean keepOnExit();

    /**
     * WB shift key set (README ⚠5): true = "white-balance-shift-*" keys, false = the light-balance /
     * colour-compensation keys. Stored, and passed to the camera at once and after every open.
     */
    void setWbShiftKeys(boolean shiftKeys);

    void setKeepOnExit(boolean keep);

    /** The bulb exposure in flight, for the HUD bulb timer icon (core/StatusIcons, prd/10 D-9). */
    pmca.superapp.core.StatusIcons.BulbTimer bulbTimer();
}
