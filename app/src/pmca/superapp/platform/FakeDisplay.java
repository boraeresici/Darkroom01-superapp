package pmca.superapp.platform;

import android.util.Log;

/**
 * Phone/emulator stand-in. {@link #toggleHdmi()} (key H) simulates plugging an HDMI cable,
 * {@link #tilt(int)} (keys 9 / 0) the a6500 level sensor; screen off shows a black layer.
 */
public final class FakeDisplay implements DisplayControl {
    /** Draws the "screen off" state (a black view over everything). */
    public interface Dimmer { void dim(boolean dark); }

    private boolean hdmi;
    private boolean graphics = true;
    private Listener listener;
    private boolean screenOff;
    private Dimmer dimmer;
    private final boolean hasLevel;
    private RollListener roll;
    private int rollValue;

    public FakeDisplay(boolean hasLevel) { this.hasLevel = hasLevel; }

    public void setDimmer(Dimmer d) { dimmer = d; }

    public boolean setScreenOff(boolean off) {
        if (off && hdmi) return false;
        screenOff = off;
        Log.i("FakeDisplay", "screen " + (off ? "off" : "on"));
        if (dimmer != null) dimmer.dim(off);
        return true;
    }

    public boolean isScreenOff() { return screenOff; }

    public boolean setRollListener(RollListener l) {
        if (!hasLevel) return false;
        roll = l;
        if (l != null) l.onRoll(rollValue);
        return true;
    }

    /** Keyboard tilt (degrees). Ignored without a level sensor (a6000-like). */
    public void tilt(int deg) {
        if (!hasLevel) return;
        rollValue += deg;
        if (roll != null) roll.onRoll(rollValue);
    }

    public String activeDevice() { return hdmi ? HDMI : PANEL; }

    public boolean hdmiConnected() { return hdmi; }

    public boolean setHdmiGraphics(boolean on) {
        graphics = on;
        Log.i("FakeDisplay", "HDMI graphics " + (on ? "on" : "off"));
        return true;
    }

    public boolean hdmiGraphics() { return graphics; }

    public void setListener(Listener l) { listener = l; }

    public void toggleHdmi() {
        hdmi = !hdmi;
        Log.i("FakeDisplay", "HDMI " + (hdmi ? "connected" : "disconnected"));
        if (listener != null) listener.onDisplayChanged(activeDevice());
    }

    public void release() {
        if (screenOff) setScreenOff(false);
        listener = null; roll = null; graphics = true;
    }
}
