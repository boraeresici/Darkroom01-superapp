package pmca.superapp.platform;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import pmca.superapp.camera.CameraBackend;
import pmca.superapp.camera.FakeBackend;

/**
 * Everything that differs between "running on a Sony body" and "running on a phone/emulator".
 *
 * Detection never uses Build.MODEL (it is "ScalarA" on both bodies, 00_on_kontrol §1): a body is a
 * body when the Scalar framework classes load. Sony-only classes are only touched through
 * reflection here, so the APK starts on a normal Android device.
 *
 * DA broadcasts and DAConnectionManager.finish() come from Sony's own launcher
 * (dlsys/scalaralauncher, read from the a6000 firmware) and the OpenMemories BaseActivity (MIT).
 */
public final class Platform {
    private static final String TAG = "SuperApp";
    private static Boolean sony;

    private Platform() {}

    public static boolean isSony() {
        if (sony == null) {
            boolean s;
            try {
                Class.forName("com.sony.scalar.hardware.CameraEx");
                s = true;
            } catch (Throwable t) {
                s = false;
            }
            sony = s;
        }
        return sony;
    }

    /** FakeBackend unless the Scalar classes are present. Extra "fake6500" switches the fake body. */
    public static CameraBackend createBackend(Activity a) {
        if (isSony()) {
            try {
                return (CameraBackend) Class.forName("pmca.superapp.camera.SonyBackend").newInstance();
            } catch (Throwable t) {
                Log.e(TAG, "SonyBackend failed, using fake: " + t);
            }
        }
        FakeBackend f = new FakeBackend();
        if (a.getIntent() != null && a.getIntent().getBooleanExtra("fake6500", false)) f.asA6500();
        return f;
    }

    /** DisplayManager on a body, a simulated display elsewhere (key H toggles HDMI). */
    /** SonyDisplay on a body; otherwise FakeDisplay (level sensor only with the "fake6500" extra). */
    public static DisplayControl createDisplay(android.app.Activity a) {
        if (isSony()) {
            try {
                return (DisplayControl) Class.forName("pmca.superapp.platform.SonyDisplay").newInstance();
            } catch (Throwable t) {
                Log.e(TAG, "SonyDisplay failed, using fake: " + t);
            }
        }
        return new FakeDisplay(a.getIntent() != null && a.getIntent().getBooleanExtra("fake6500", false));
    }

    /** Tells the Sony launcher which activity is in front (needed for key routing / resume). */
    public static void notifyAppInfo(Activity a) {
        if (!isSony()) return;
        Intent i = new Intent("com.android.server.DAConnectionManagerService.AppInfoReceive");
        i.putExtra("package_name", a.getComponentName().getPackageName());
        i.putExtra("class_name", a.getComponentName().getClassName());
        a.sendBroadcast(i);
    }

    /** Auto power off: false while a sequence runs, true (normal) otherwise. */
    public static void setAutoPowerOff(Context c, boolean enabled) {
        if (!isSony()) return;
        Intent i = new Intent("com.android.server.DAConnectionManagerService.apo");
        i.putExtra("apo_info", enabled ? "APO/NORMAL" : "APO/NO");
        c.sendBroadcast(i);
    }

    /**
     * Leaves the app the way Sony's launcher does (android.app.DAConnectionManager.finish(),
     * a framework class on both bodies). Falls back to Activity.finish().
     */
    public static void exit(Activity a) {
        if (isSony()) {
            try {
                Class<?> c = Class.forName("android.app.DAConnectionManager");
                Object dacm = c.getConstructor(Context.class).newInstance(a);
                c.getMethod("finish").invoke(dacm);
            } catch (Throwable t) {
                Log.w(TAG, "DAConnectionManager.finish failed: " + t);
            }
        }
        a.finish();
    }
}
