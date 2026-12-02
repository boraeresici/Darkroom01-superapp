package pmca.superapp.ui;

import pmca.superapp.core.Sequencer;
import pmca.superapp.platform.DisplayControl;

/**
 * "Ekranı karart" for long sequences (03 §4.2). Plain JVM (tested in ModeTests).
 *
 *  - {@link #start()}: when a sequence starts; the screen goes off after {@link #OFF_AFTER_MS} so the
 *    user still sees that it started.
 *  - {@link #onKey()}: any key while dark brings the screen back for {@link #OFF_AFTER_MS} and is
 *    consumed (it must not also stop the sequence). While lit, a key only restarts the countdown.
 *  - {@link #stop()}: sequence finished / stopped / onPause; the screen is always turned back on.
 *
 * With HDMI as the output the screen is left alone (switching to NONE would drop the HDMI picture).
 * A crash cannot leave the panel dark for good: SuperActivity turns it back on from an uncaught
 * exception handler and again at the next start if the active device is NONE.
 */
public final class ScreenSaver {
    public static final long OFF_AFTER_MS = 5000;

    public interface Ui {
        /** Screen just came back: show remaining frames / battery for a moment. */
        void onWake();
        /** The body refused (or HDMI is active): the sequence runs with the screen on. */
        void onUnavailable();
    }

    private final Sequencer.Clock clock;
    private final DisplayControl display;
    private final Ui ui;
    private boolean armed;
    private final Runnable offTask = new Runnable() {
        public void run() { goDark(); }
    };

    public ScreenSaver(Sequencer.Clock clock, DisplayControl display, Ui ui) {
        this.clock = clock;
        this.display = display;
        this.ui = ui;
    }

    public boolean isArmed() { return armed; }

    public boolean isDark() { return display.isScreenOff(); }

    public void start() {
        armed = true;
        schedule();
    }

    /** Returns true if the key was used to wake the screen (caller must not act on it). */
    public boolean onKey() {
        if (!armed) return false;
        if (display.isScreenOff()) {
            display.setScreenOff(false);
            ui.onWake();
            schedule();
            return true;
        }
        schedule();
        return false;
    }

    public void stop() {
        armed = false;
        clock.cancel(offTask);
        if (display.isScreenOff()) display.setScreenOff(false);
    }

    private void schedule() {
        clock.cancel(offTask);
        clock.post(offTask, OFF_AFTER_MS);
    }

    private void goDark() {
        if (!armed || display.isScreenOff()) return;
        if (!display.setScreenOff(true)) {
            armed = false;
            ui.onUnavailable();
        }
    }
}
