package pmca.superapp.modes;

import pmca.superapp.camera.CameraBackend;
import pmca.superapp.core.ProfileStore;
import pmca.superapp.core.Sequencer;
import pmca.superapp.ui.Menu;

/** What a mode may use from the activity. */
public interface Host {
    CameraBackend camera();

    ProfileStore profiles();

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

    boolean keepOnExit();

    void setKeepOnExit(boolean keep);
}
