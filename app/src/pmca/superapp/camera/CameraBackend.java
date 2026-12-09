package pmca.superapp.camera;

import android.view.SurfaceHolder;

import pmca.superapp.core.Recipe;

import java.util.Map;
import java.util.Set;

/**
 * The only door to the camera. SonyBackend talks to CameraEx, FakeBackend runs on an emulator or a
 * phone. Every call is made on the UI thread; callbacks also arrive on the UI thread.
 *
 * Errors: the Sony service only throws RuntimeException("…() failed") without a code, so every
 * method may throw RuntimeException. The sequencer catches and retries.
 */
public interface CameraBackend {

    interface ShotCallback {
        /** ok=false: the camera reported STATUS_CANCELED / STATUS_ERROR. */
        void onShot(boolean ok);
    }

    interface HistogramListener {
        /** 256-bin luminance histogram, or null when the body stops sending it. */
        void onHistogram(short[] y);
    }

    interface MeterListener {
        /**
         * Metered exposure level in 1/3 EV, 0 = on target (ProgramLineRangeOverListener.onEVRange; in M it is the
         * metered-manual deviation). Arrives on the UI thread. ⚠ sign and rate to verify on the body.
         */
        void onEv(int thirds);
    }

    interface IntervalListener {
        void onStarted(boolean ok);
        void onStopped();
    }

    // ---------------------------------------------------------------- lifecycle

    String name();

    /** Opens the camera. holder may be null (FakeBackend draws its own preview). */
    void open();

    void attachPreview(SurfaceHolder holder);

    void close();

    Caps caps();

    /**
     * Lets the body's own shutter button take pictures (Sony "direct shutter"). Turned off while a
     * sequence drives the shutter itself.
     */
    void setDirectShutter(boolean on);

    // ---------------------------------------------------------------- settings snapshot

    /** Camera.Parameters.flatten() of the current state. */
    String flatten();

    /**
     * Writes raw wire keys in the given order. Tries one setParameters call first; if the body
     * rejects it, writes key by key and skips the ones it refuses. Returns the keys written.
     */
    int write(Map<String, String> kv);

    /** Wire keys this backend has written since open(). SessionGuard restores exactly these. */
    Set<String> touchedKeys();

    // ---------------------------------------------------------------- recipe

    Recipe readRecipe();

    /** Applies every non-null field of the recipe in one setParameters call. */
    void applyRecipe(Recipe r);

    /**
     * Keys of the last applyRecipe that did not stick, as "key=wanted→got" (RecipeWriter read-back).
     * Empty when everything was taken.
     */
    java.util.List<String> lastRefused();

    /**
     * WB shift key set (core/WbShift, README ⚠5): false = light-balance / color-compensation keys,
     * true = white-balance-shift-* keys (only if Caps.wbShiftKeys). Also switches Caps.wbAB / wbGM.
     */
    void setWbShiftKeys(boolean shiftKeys);

    boolean wbShiftKeys();

    // ---------------------------------------------------------------- shooting

    /** One picture (press and release). The callback fires once. */
    void takePicture(ShotCallback cb);

    /** Holds the shutter: BULB exposure while held. ⚠ semantics to be verified on the body. */
    void bulbStart(ShotCallback cb);

    void bulbStop();

    /** Moves focus by {@code steps} (sign = direction). Returns false if the body refused. */
    boolean shiftFocus(int steps);

    /** Exposure compensation in index units, see Caps.expComp. */
    int getExposureCompensation();

    void setExposureCompensation(int index);

    /** Relative shutter speed change in 1/3-stop steps (+ = longer). Works in M and S. */
    void adjustShutterSpeed(int thirds);

    /** Shutter speed as {numerator, denominator}; BULB is {65535, 1} on Sony bodies. */
    int[] getShutterSpeed();

    /** 0 = no inhibition reported. Meaning of non-zero values ⚠ to be verified. */
    int inhibition();

    void setHistogramListener(HistogramListener l);

    /** Holy Grail meter; null removes it. Returns false if the body has no such listener. */
    boolean setMeterListener(MeterListener l);

    /** Long-exposure noise reduction: TRUE / FALSE, or null when the body has none or it cannot be read. */
    Boolean longExposureNr();

    /** Sets long-exposure NR through {@link #write} (SessionGuard restores it). Returns false if refused. */
    boolean setLongExposureNr(boolean on);

    /** Current ISO; 0 = AUTO or unreadable. */
    int getIso();

    /** Writes a fixed ISO through {@link #write} (so SessionGuard restores it). Returns false if refused. */
    boolean setIso(int iso);

    // ---------------------------------------------------------------- lens (Astro, 03 §4.3)

    /**
     * Current focal length in the body's raw unit (see CameraMath.focalMm, ⚠ unit); 0 = unknown,
     * e.g. a manual lens, or a zoom that has not reported since open().
     */
    int focalLengthRaw();

    /** Called on the UI thread when the zoom changes (FocalLengthChangeListener). null clears. */
    void setLensListener(Runnable onChange);

    /** Current aperture ×100 (f/2.8 = 280); 0 = no electronic aperture. */
    int apertureX100();

    // ---------------------------------------------------------------- built-in interval (a6500)

    void startBuiltinInterval(int intervalMs, IntervalListener l);

    void stopBuiltinInterval();

    // ---------------------------------------------------------------- live frames (zebra / peaking)

    /**
     * One JPEG frame of the live view (about 640 px wide), or null when none is ready. The exception
     * to the UI-thread rule: called on the live-assist worker thread, and blocks until a frame arrives.
     * Throws RuntimeException when the body refuses the preview sequence. ⚠ to verify on both bodies.
     */
    byte[] liveFrame();

    /** Stops the preview sequence that liveFrame() started. Any thread; close() calls it too. */
    void stopLiveFrames();

    // ---------------------------------------------------------------- HUD status icons (prd/10 D-9)

    /**
     * Fills what the body can tell the status icons (core/StatusIcons): focus state, overheat warning and
     * {@code storage-fmt} (for the remaining-shots estimate). Called on the UI thread after a key or menu
     * change, never on a timer, and not while a sequence runs. A field the body cannot report is left as
     * it is (unknown), which hides its icon. Must not throw.
     */
    void readStatus(pmca.superapp.core.StatusIcons.State s);

    // ---------------------------------------------------------------- debugging

    /** Sink for the diagnostics dump. begin() reaches the card before the call it names (a crash leaves its name last). */
    interface DumpOut {
        void line(String s);
        void begin(String s);
        void end(String s);
        void sync();
    }

    /** Read-only probe of the body's API into out (pmca-timelapse CapsDump, MIT). Never sets anything. */
    void dumpCaps(DumpOut out);

    /** Key/value view of the last flatten() for the debug screen. */
    Map<String, String> debugParams();
}
