package pmca.superapp.platform;

import android.os.Handler;
import android.util.Log;

import com.sony.scalar.hardware.avio.DisplayManager;

/**
 * DisplayManager wrapper. Lifecycle follows OpenMemories TimeLapse BaseActivity (MIT): create in
 * onResume, releaseDisplayStatusListener() + finish() in onPause. Loaded only on a body.
 */
public final class SonyDisplay implements DisplayControl {
    private static final String TAG = "SonyDisplay";
    private final Handler handler = new Handler();
    private DisplayManager dm = new DisplayManager();
    private boolean hdmiGraphicsOff;
    private boolean screenOff;
    private String restoreTo = PANEL;
    private boolean rollRegistered;

    public String activeDevice() {
        try {
            String d = dm.getActiveDevice();
            return d == null ? NONE : d;
        } catch (RuntimeException e) {
            return NONE;
        }
    }

    public boolean hdmiConnected() {
        try {
            String[] all = dm.getActiveDevices();
            if (all != null) for (String d : all) if (HDMI.equals(d)) return true;
        } catch (RuntimeException ignored) {}
        return HDMI.equals(activeDevice());
    }

    public boolean setHdmiGraphics(boolean on) {
        try {
            dm.setOSDOutput(DisplayManager.DEVICE_ID_HDMI, on ? DisplayManager.OSD_OUTPUT_ON : DisplayManager.OSD_OUTPUT_OFF);
            hdmiGraphicsOff = !on;
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "setOSDOutput: " + e);
            return false;
        }
    }

    public void setListener(final Listener l) {
        if (l == null) { try { dm.releaseDisplayStatusListener(); } catch (RuntimeException ignored) {} return; }
        dm.setDisplayStatusListener(new DisplayManager.DisplayEventListener() {
            public void onDeviceStatusChanged(int event) {
                if (event == DisplayManager.EVENT_SWITCH_DEVICE || event == DisplayManager.EVENT_ATTACH_DEVICE
                        || event == DisplayManager.EVENT_DETACH_DEVICE) {
                    handler.post(new Runnable() { public void run() { l.onDisplayChanged(activeDevice()); } });
                }
            }
        });
    }

    public boolean setScreenOff(boolean off) {
        if (dm == null) return false;
        try {
            if (off) {
                String cur = activeDevice();
                if (HDMI.equals(cur) || hdmiConnected()) return false; // NONE would also drop the HDMI picture
                if (PANEL.equals(cur) || FINDER.equals(cur)) restoreTo = cur;
                dm.switchDisplayOutputTo(DisplayManager.DEVICE_ID_NONE);
                screenOff = true;
            } else {
                dm.switchDisplayOutputTo(restoreTo);
                screenOff = false;
            }
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "switchDisplayOutputTo: " + e);
            if (!off) { try { dm.switchDisplayOutputTo(DisplayManager.DEVICE_ID_PANEL); screenOff = false; } catch (RuntimeException ignored) {} }
            return false;
        }
    }

    public boolean isScreenOff() { return screenOff; }

    public boolean setRollListener(final RollListener l) {
        if (dm == null) return false;
        if (l == null) {
            if (rollRegistered) pmca.compat.ScalarCompat.setOrientationRollListener(dm, null);
            rollRegistered = false;
            return true;
        }
        rollRegistered = pmca.compat.ScalarCompat.setOrientationRollListener(dm, new pmca.compat.ScalarCompat.RollCallback() {
            public void onChanged(final int v) { handler.post(new Runnable() { public void run() { l.onRoll(v); } }); }
        });
        return rollRegistered;
    }

    public void release() {
        if (dm == null) return;
        if (screenOff) setScreenOff(false);
        if (rollRegistered) setRollListener(null);
        if (hdmiGraphicsOff) setHdmiGraphics(true);
        try { dm.releaseDisplayStatusListener(); } catch (RuntimeException ignored) {}
        try { dm.finish(); } catch (RuntimeException ignored) {}
        dm = null;
    }
}
