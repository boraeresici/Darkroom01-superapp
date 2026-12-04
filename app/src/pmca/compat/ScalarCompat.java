package pmca.compat;

import android.hardware.Camera;
import android.os.Build;

import com.sony.scalar.hardware.CameraEx;
import com.sony.scalar.sysutil.ScalarInput;
import com.sony.scalar.sysutil.ScalarProperties;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

/**
 * a6000 (API 10) / a6500 (API 16) compatibility layer for PMCA apps.
 *
 * Compile against sdk/scalar-common-stub.jar (compileOnly). It contains only the API that both
 * bodies have with identical signatures and constant values. Everything else goes through this
 * class, which uses reflection and feature detection. Do not branch on Build.MODEL: it is "ScalarA"
 * on both bodies.
 *
 * Generated from firmware teardown 01_sony_ilce_fw_teardown.md (a6000 v3.21, a6500 v1.06).
 */
public final class ScalarCompat {
    private ScalarCompat() {}

    // ---------------------------------------------------------------- identity

    /** 10 on a6000 (Android 2.3.7), 16 on a6500 (Android 4.1.2). */
    public static int sdk() { return Build.VERSION.SDK_INT; }

    /** Expected "ILCE-6000" / "ILCE-6500". Verify on device (report step 3). */
    public static String modelName() {
        return safeString(ScalarProperties.PROP_MODEL_NAME, "");
    }

    public static String platformVersion() {
        return safeString(ScalarProperties.PROP_VERSION_PLATFORM, "");
    }

    /** Reads a ScalarProperties int that may not exist on older bodies (e.g. "ui.intervalrec.supported"). */
    public static int propInt(String key, int def) {
        try { return ScalarProperties.getInt(key, def); } catch (Throwable t) { return def; }
    }

    private static String safeString(String key, String def) {
        try { String s = ScalarProperties.getString(key, def); return s == null ? def : s; } catch (Throwable t) { return def; }
    }

    // ---------------------------------------------------------------- divergent constants

    /** ISV_KEY_ISO is 603 on a6000 and 681 on a6500 (603 = FOCUS_HOLD there). Never hard-code it. */
    public static int keyIso() { return staticInt(ScalarInput.class, "ISV_KEY_ISO", -1); }

    /** a6500-only key codes such as ISV_KEY_FOCUS_HOLD, ISV_KEY_CUSTOM3. Returns -1 if absent. */
    public static int key(String name) { return staticInt(ScalarInput.class, name, -1); }

    /** Generic runtime read for constants listed in sdk/divergent_constants.txt. */
    public static int staticInt(Class<?> c, String name, int def) {
        try { Field f = c.getField(name); return f.getInt(null); } catch (Throwable t) { return def; }
    }

    // ---------------------------------------------------------------- feature detection

    /** True if the method exists on this body (e.g. ParametersModifier.setIntervalRecTime). */
    public static boolean has(Class<?> c, String method, Class<?>... params) {
        return find(c, method, params) != null;
    }

    private static Method find(Class<?> c, String method, Class<?>... params) {
        try { return c.getMethod(method, params); } catch (Throwable t) { return null; }
    }

    private static Object call(Object target, String method, Class<?>[] types, Object... args) {
        Method m = find(target.getClass(), method, types);
        if (m == null) throw new UnsupportedOperationException(method + " not available on " + modelName());
        try { return m.invoke(target, args); }
        catch (java.lang.reflect.InvocationTargetException e) {
            Throwable c = e.getCause();
            if (c instanceof RuntimeException) throw (RuntimeException) c;
            throw new RuntimeException(c);
        } catch (IllegalAccessException e) { throw new RuntimeException(e); }
    }

    @SuppressWarnings("unchecked")
    private static List<Object> supportedList(Object pm, String getter) {
        if (find(pm.getClass(), getter) == null) return Collections.emptyList();
        Object r = call(pm, getter, new Class<?>[0]);
        return r == null ? Collections.emptyList() : (List<Object>) r;
    }

    // ---------------------------------------------------------------- a6500-only features (guarded)

    /** Built-in interval recording (a6500). On a6000 fall back to a software timer + takePicture. */
    public static boolean supportsBuiltinInterval(CameraEx.ParametersModifier pm) {
        return !supportedList(pm, "getSupportedIntervalRecTime").isEmpty()
                && has(CameraEx.class, "startIntervalRec");
    }

    public static void setIntervalRecTime(CameraEx.ParametersModifier pm, int msec) {
        call(pm, "setIntervalRecTime", new Class<?>[]{int.class}, msec);
    }

    public static void startIntervalRec(CameraEx cam) { call(cam, "startIntervalRec", new Class<?>[0]); }
    public static void stopIntervalRec(CameraEx cam)  { call(cam, "stopIntervalRec",  new Class<?>[0]); }

    /** a6500: CameraEx.setIntervalRecMode(boolean). No-op (false) where it does not exist. */
    public static boolean setIntervalRecMode(CameraEx cam, boolean on) {
        if (!has(CameraEx.class, "setIntervalRecMode", boolean.class)) return false;
        call(cam, "setIntervalRecMode", new Class<?>[]{boolean.class}, on);
        return true;
    }

    /** Callback for {@link #setIntervalRecListener}; mirrors CameraEx.IntervalRecListener (a6500). */
    public interface IntervalRecCallback {
        void onStart(boolean ok);
        void onStop();
    }

    /**
     * a6500: CameraEx.setIntervalRecListener. The listener interface is not in the common stub, so it
     * is implemented with a dynamic proxy. Pass null to clear. Returns false if unavailable.
     */
    public static boolean setIntervalRecListener(CameraEx cam, final IntervalRecCallback cb) {
        try {
            final Class<?> li = Class.forName("com.sony.scalar.hardware.CameraEx$IntervalRecListener");
            Object proxy = null;
            if (cb != null) {
                proxy = java.lang.reflect.Proxy.newProxyInstance(li.getClassLoader(), new Class<?>[]{li},
                        new java.lang.reflect.InvocationHandler() {
                            public Object invoke(Object p, Method m, Object[] a) {
                                if ("onStart".equals(m.getName())) cb.onStart(a != null && a.length > 0 && Boolean.TRUE.equals(a[0]));
                                else if ("onStop".equals(m.getName())) cb.onStop();
                                else if ("hashCode".equals(m.getName())) return System.identityHashCode(p);
                                else if ("equals".equals(m.getName())) return p == (a == null ? null : a[0]);
                                else if ("toString".equals(m.getName())) return "IntervalRecListenerProxy";
                                return null;
                            }
                        });
            }
            call(cam, "setIntervalRecListener", new Class<?>[]{li}, proxy);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        } catch (UnsupportedOperationException e) {
            return false;
        }
    }

    /** Callback for {@link #setOrientationRollListener}; mirrors DisplayManager.OrientationRollListener (a6500). */
    public interface RollCallback {
        void onChanged(int roll);
    }

    /**
     * a6500: avio.DisplayManager.setOrientationRollListener (fw_6500V106.norm; absent on a6000).
     * The listener interface is not in the common stub, so a dynamic proxy implements it. Pass null
     * to release (releaseOrientationRollListener). Returns false if unavailable.
     */
    public static boolean setOrientationRollListener(Object displayManager, final RollCallback cb) {
        try {
            Class<?> dmc = displayManager.getClass();
            if (cb == null) {
                dmc.getMethod("releaseOrientationRollListener").invoke(displayManager);
                return true;
            }
            final Class<?> li = Class.forName("com.sony.scalar.hardware.avio.DisplayManager$OrientationRollListener");
            Object proxy = java.lang.reflect.Proxy.newProxyInstance(li.getClassLoader(), new Class<?>[]{li},
                    new java.lang.reflect.InvocationHandler() {
                        public Object invoke(Object p, Method m, Object[] a) {
                            if ("onChanged".equals(m.getName())) {
                                if (a != null && a.length > 0 && a[0] instanceof Integer) cb.onChanged(((Integer) a[0]).intValue());
                            } else if ("hashCode".equals(m.getName())) return System.identityHashCode(p);
                            else if ("equals".equals(m.getName())) return p == (a == null ? null : a[0]);
                            else if ("toString".equals(m.getName())) return "OrientationRollListenerProxy";
                            return null;
                        }
                    });
            dmc.getMethod("setOrientationRollListener", li).invoke(displayManager, proxy);
            return true;
        } catch (Throwable t) { // ClassNotFound / NoSuchMethod on a6000, or the service refused
            return false;
        }
    }

    /** Supported built-in interval times in ms (empty on a6000). */
    public static List<Object> supportedIntervalRecTimes(CameraEx.ParametersModifier pm) {
        return supportedList(pm, "getSupportedIntervalRecTime");
    }

    /** a6500: ParametersModifier.getSupportedProColorModes ("pro-color-mode-values"); empty on a6000. Not in the common stub. */
    public static List<Object> supportedProColorModes(CameraEx.ParametersModifier pm) {
        return supportedList(pm, "getSupportedProColorModes");
    }

    /** a6500 reports "ui.bulb.supported"; absent on a6000, where BULB exists, so default true. */
    public static boolean bulbSupported() { return propInt("ui.bulb.supported", 1) != 0; }

    /** ISO AUTO min/max (a6500). Returns false if not supported, so the caller keeps the a6000 behaviour. */
    public static boolean setIsoAutoRange(CameraEx.ParametersModifier pm, int min, int max) {
        if (supportedList(pm, "getSupportedISOAutoMaxMin").isEmpty()) return false;
        call(pm, "setISOAutoMin", new Class<?>[]{int.class}, min);
        call(pm, "setISOAutoMax", new Class<?>[]{int.class}, max);
        return true;
    }

    public static boolean setSilentShutter(CameraEx.ParametersModifier pm, boolean on) {
        if (!has(pm.getClass(), "isSupportedSilentShutterMode")) return false;
        if (!Boolean.TRUE.equals(call(pm, "isSupportedSilentShutterMode", new Class<?>[0]))) return false;
        call(pm, "setSilentShutterMode", new Class<?>[]{boolean.class}, on);
        return true;
    }

    // ---------------------------------------------------------------- common pattern

    /**
     * Applies a modification on both bodies:
     *   Camera.Parameters p = cam.createEmptyParameters();
     *   ParametersModifier pm = cam.createParametersModifier(p);  edit pm
     *   cam.getNormalCamera().setParameters(p);
     */
    public interface Edit { void apply(CameraEx.ParametersModifier pm); }

    public static void edit(CameraEx cam, Edit e) {
        Camera.Parameters p = cam.createEmptyParameters();
        e.apply(cam.createParametersModifier(p));
        cam.getNormalCamera().setParameters(p);
    }

    /*
     * DO NOT CALL from apps (persistent / destructive, see report §4):
     *   ScalarProperties.setInt / setByteArray            (a6500)
     *   ScalarSystemManager.resetAll / resetSettingValue / requestPowerOff / changeSignalFrequency
     *   didep.Media.prepareFormat / executeFormat / execRecovery   (formats the card)
     * Restore in onPause/finally: Settings.setKeyLock, setTouchPanelEnabled, setAutoPowerOffTime.
     * Always CameraEx.release() in onPause.
     */
}
