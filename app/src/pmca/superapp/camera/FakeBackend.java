package pmca.superapp.camera;

import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.SurfaceHolder;

import pmca.superapp.core.Flat;
import pmca.superapp.core.Recipe;
import pmca.superapp.core.RecipeExtras;
import pmca.superapp.core.RecipeWriter;
import pmca.superapp.core.RgbMatrix;
import pmca.superapp.core.WbShift;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * In-memory camera for the emulator or a phone. Values and ranges follow the a6000 stub/pkeys
 * tables; timings are rough (a shot ~350 ms, a focus step ~120 ms). Every call is logged with tag
 * "FakeCam" so key flows can be checked with `adb logcat -s FakeCam SuperApp`.
 *
 * {@code failEvery} > 0 makes every N-th shot fail, to exercise the sequencer's retry path.
 */
public final class FakeBackend implements CameraBackend {
    private static final String TAG = "FakeCam";

    private final Handler handler = new Handler();
    private final Map<String, String> params = new LinkedHashMap<String, String>();
    private final Set<String> touched = new HashSet<String>();
    private final Caps caps = new Caps();
    private final Random rnd = new Random(1);
    private HistogramListener histListener;
    private volatile boolean open;
    private int shots;
    private int focusPos = 50;
    private int shutterIndex = 18; // index into CameraMath.SHUTTER: 1/60
    private boolean bulbHeld;
    private ShotCallback bulbCb;
    private Runnable intervalTick;
    public int failEvery = 0;
    private boolean wbShift;
    private java.util.List<String> refused = new java.util.ArrayList<String>();

    public FakeBackend() {
        params.put("color-mode", "standard");
        params.put("contrast", "0");
        params.put("saturation", "0");
        params.put("sharpness", "0");
        params.put("whitebalance", "auto");
        params.put("color-temperture-white-balance", "5500");
        params.put("light-balance-for-white-balance", "0");
        params.put("color-compensation-for-white-balance", "0");
        params.put("picture-effect", "off");
        params.put("dro-mode", "off");
        params.put("dro-level", "0");
        params.put("exposure-compensation", "0");
        params.put("focus-mode", "auto");
        params.put(RecipeExtras.K_MIN_SHUTTER, String.valueOf(CameraMath.MIN_SHUTTER_RAW[18])); // 1/60
        params.put("drive-mode", "single");
        params.put("storage-fmt", "jpeg");
        params.put("iso-sensitivity", "100");
        params.put("long-exposure-nr", "true"); // the body default
        for (String t : RecipeExtras.DEPTH_TYPES) params.put(RecipeExtras.depthKey(t), "0");
        params.put("pe-toy-camera-effect", "normal");
        params.put("pe-toy-camera-tuning", "0");
        params.put("pe-soft-high-key-effect", "pink");
        params.put("pe-soft-focus-effect-level", "2");
        params.put("pe-part-color-effect", "red");
        params.put("pe-posterization-effect", "posterization-color");
        params.put("pe-rough-mono-effect-level", "2");
        params.put("pe-hdr-art-effect-level", "2");
        params.put("pe-watercolor-effect-level", "2");
        params.put("pe-illust-effect-level", "2");
        params.put("pe-miniature-focus-area", "auto");
        // 07 G1 / G2 / WB shift keys, firmware defaults (setRGBMatrix(null) writes mode=false + nine zeros)
        params.put(RgbMatrix.K_MODE, "false");
        params.put(RgbMatrix.K_MATRIX, "0,0,0,0,0,0,0,0,0");
        params.put(WbShift.MODE, "false");
        params.put(WbShift.LB, "0");
        params.put(WbShift.CC, "0");
        params.put("sharpness-gain-mode", "false");
        params.put("sharpness-gain", "0");
        params.put("lens-correction", "false");
        for (String[] kt : RecipeExtras.LENS_LEVELS) params.put(kt[0], "0");
        params.put("max-contrast", "3");
        params.put("min-contrast", "-3");

        caps.bodyName = "FAKE (a6000 benzeri)";
        caps.sdk = android.os.Build.VERSION.SDK_INT;
        caps.colorModes.addAll(Arrays.asList("standard", "vivid", "neutral", "clear", "deep", "light",
                "portrait", "landscape", "sunset", "night", "red-leaves", "mono", "sepia"));
        caps.whiteBalances.addAll(Arrays.asList("auto", "daylight", "shade", "cloudy-daylight",
                "incandescent", "fluorescent", "flash", "color-temp", "custom"));
        caps.pictureEffects.addAll(Arrays.asList("off", "toy-camera", "pop-color", "posterization",
                "retro-photo", "soft-focus", "part-color", "rough-mono", "hdr-art", "richtone-mono",
                "watercolor", "illust", "soft-high-key", "miniature"));
        caps.droModes.addAll(Arrays.asList("off", "on", "auto"));
        caps.contrast = new Caps.Range(-3, 3);
        caps.saturation = new Caps.Range(-3, 3);
        caps.sharpness = new Caps.Range(-3, 3);
        caps.wbLightAB = new Caps.Range(-7, 7);
        caps.wbLightGM = new Caps.Range(-7, 7);
        caps.wbShiftKeys = true;
        caps.wbShiftLB = new Caps.Range(-7, 7);
        caps.wbShiftCC = new Caps.Range(-7, 7);
        caps.useWbShiftKeys(false);
        caps.rgbMatrix = true;
        caps.extraValues.put(RgbMatrix.K_MODE, Arrays.asList("false", "true"));
        caps.extraValues.put("sharpness-gain-mode", Arrays.asList("false", "true"));
        caps.extraRanges.put("sharpness-gain", new Caps.Range(-7, 7));
        caps.extraValues.put("lens-correction", Arrays.asList("false", "true"));
        for (String[] kt : RecipeExtras.LENS_LEVELS) caps.extraRanges.put(kt[0], new Caps.Range(-16, 16));
        caps.colorTemp = new Caps.Range(2500, 9900);
        caps.droLevel = new Caps.Range(1, 5);
        for (String t : RecipeExtras.DEPTH_TYPES) caps.extraRanges.put(RecipeExtras.depthKey(t), new Caps.Range(-7, 7));
        caps.extraRanges.put("pe-toy-camera-tuning", new Caps.Range(-3, 3));
        for (String k : new String[]{"pe-soft-focus-effect-level", "pe-rough-mono-effect-level", "pe-hdr-art-effect-level",
                "pe-watercolor-effect-level", "pe-illust-effect-level"}) caps.extraRanges.put(k, new Caps.Range(1, 3));
        caps.extraValues.put("pe-toy-camera-effect", Arrays.asList("normal", "cool", "warm", "green", "magenta"));
        caps.extraValues.put("pe-soft-high-key-effect", Arrays.asList("pink", "blue", "green"));
        caps.extraValues.put("pe-part-color-effect", Arrays.asList("red", "green", "blue", "yellow"));
        caps.extraValues.put("pe-posterization-effect", Arrays.asList("posterization-color", "posterization-mono"));
        caps.extraValues.put("pe-miniature-focus-area", Arrays.asList("auto", "upper", "hcenter", "lower", "right", "vcenter", "left"));
        caps.focusShift = true;
        caps.focusShiftReported = true;
        caps.focusShiftStep = new Caps.Range(-7, 7);
        caps.expComp = new Caps.Range(-15, 15);
        caps.expCompStep = 1f / 3f;
        caps.builtinInterval = false; // flip to test the a6500 path
        caps.bulb = true;
        caps.autoShutterLowLimit = true;
        caps.pictureWidthPx = 6000;
    }

    /** Simulate an a6500 (built-in interval, silent shutter). */
    public FakeBackend asA6500() {
        caps.bodyName = "FAKE (a6500 benzeri)";
        caps.builtinInterval = true;
        caps.builtinIntervalMs.addAll(Arrays.asList(1000, 2000, 5000, 10000, 30000, 60000));
        caps.silentShutter = true;
        caps.extraValues.put(RecipeExtras.K_PRO_COLOR, Arrays.asList("off", "fake-pro")); // real values: first a6500 session
        params.put(RecipeExtras.K_PRO_COLOR, "off");
        return this;
    }

    public String name() { return caps.bodyName; }

    public void open() { open = true; touched.clear(); Log.i(TAG, "open"); startHistogram(); }

    public void attachPreview(SurfaceHolder holder) {}

    public void close() {
        open = false;
        meter = null;
        handler.removeCallbacksAndMessages(null);
        Log.i(TAG, "close shots=" + shots);
    }

    public Caps caps() { return caps; }

    public void setDirectShutter(boolean on) { Log.i(TAG, "directShutter " + on); }

    public String flatten() { return Flat.join(params); }

    public int write(Map<String, String> kv) {
        for (Map.Entry<String, String> e : kv.entrySet()) {
            params.put(e.getKey(), e.getValue());
            touched.add(e.getKey());
        }
        Log.i(TAG, "write " + kv);
        liveEvIndex = parseInt(params.get("exposure-compensation"));
        return kv.size();
    }

    public Set<String> touchedKeys() { return touched; }

    public Recipe readRecipe() {
        Map<String, String> all = wbShift ? WbShift.fromShiftKeys(params) : params;
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (String k : Recipe.KEYS) if (all.containsKey(k)) m.put(k, all.get(k));
        return Recipe.fromMap(m);
    }

    /**
     * Same path as SonyBackend: WB key translation, two stages, read-back. With
     * {@link #resetOnStyleChange} a call that carries a style key resets the fine settings after it,
     * the body behaviour 07 G3 guards against (⚠ unverified on a real body).
     */
    public void applyRecipe(Recipe r) {
        Map<String, String> kv = r.toMap();
        if (wbShift) kv = WbShift.toShiftKeys(kv);
        refused = RecipeWriter.apply(kv, new RecipeWriter.Target() {
            public int write(Map<String, String> stage) {
                int n = FakeBackend.this.write(stage);
                if (resetOnStyleChange) for (String k : stage.keySet()) if (RecipeWriter.isStage1(k)) { resetFine(); break; }
                return n;
            }
            public Map<String, String> read() { return new LinkedHashMap<String, String>(params); }
        });
    }

    /** Off by default: whether a real body does this is still ⚠ (07 G3). Tests turn it on. */
    public boolean resetOnStyleChange;

    private void resetFine() {
        for (String k : new String[]{"contrast", "saturation", "sharpness"}) params.put(k, "0");
        Log.i(TAG, "style changed: contrast/saturation/sharpness reset");
    }

    public java.util.List<String> lastRefused() { return refused; }

    public void setWbShiftKeys(boolean shiftKeys) {
        wbShift = shiftKeys && caps.wbShiftKeys;
        caps.useWbShiftKeys(wbShift);
    }

    public boolean wbShiftKeys() { return wbShift; }

    public void takePicture(final ShotCallback cb) {
        check();
        shots++;
        final boolean ok = failEvery <= 0 || shots % failEvery != 0;
        Log.i(TAG, "shot #" + shots + (ok ? "" : " (simulated error)") + " ss=" + CameraMath.formatShutter(getShutterSpeed())
                + " ev=" + params.get("exposure-compensation") + " focus=" + focusPos);
        handler.postDelayed(new Runnable() { public void run() { cb.onShot(ok); } }, 350);
    }

    public void bulbStart(ShotCallback cb) {
        check();
        bulbHeld = true;
        bulbCb = cb;
        Log.i(TAG, "bulb start");
    }

    public void bulbStop() {
        if (!bulbHeld) return;
        bulbHeld = false;
        shots++;
        Log.i(TAG, "bulb stop -> shot #" + shots);
        final ShotCallback cb = bulbCb;
        bulbCb = null;
        if (cb != null) handler.postDelayed(new Runnable() { public void run() { cb.onShot(true); } }, 200);
    }

    public boolean shiftFocus(int steps) {
        check();
        int to = focusPos + steps;
        if (to < 0 || to > 100) { Log.i(TAG, "focus end reached at " + focusPos); return false; }
        focusPos = to;
        Log.i(TAG, "focus -> " + focusPos);
        return true;
    }

    public int getExposureCompensation() { return Integer.parseInt(params.get("exposure-compensation")); }

    public void setExposureCompensation(int index) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("exposure-compensation", String.valueOf(caps.expComp.clamp(index)));
        write(m);
    }

    public void adjustShutterSpeed(int thirds) {
        // one position past 30" is BULB, like the M-mode dial on the body
        shutterIndex = Math.max(0, Math.min(CameraMath.SHUTTER.length, shutterIndex + thirds));
        Log.i(TAG, "shutter -> " + CameraMath.formatShutter(getShutterSpeed()));
    }

    public int[] getShutterSpeed() {
        return shutterIndex >= CameraMath.SHUTTER.length ? new int[]{CameraMath.BULB_NUM, 1} : CameraMath.SHUTTER[shutterIndex].clone();
    }

    public int inhibition() { return 0; }

    public void setHistogramListener(HistogramListener l) { histListener = l; }

    // ---------------------------------------------------------------- Holy Grail: a fake sunset

    private MeterListener meter;
    private long meterT0;
    private double sceneEv0;
    /** Scene darkens this many EV per minute; ~5x a real sunset so the ramp is visible on a laptop. */
    public double sunsetEvPerMin = 0.5;
    private final Runnable meterTick = new Runnable() {
        public void run() {
            if (meter == null) return;
            double minutes = (SystemClock.uptimeMillis() - meterT0) / 60000.0;
            int thirds = (int) Math.round(3 * (sceneEv0 - sunsetEvPerMin * minutes + exposureStops()));
            meter.onEv(thirds);
            handler.postDelayed(this, 500);
        }
    };

    /** log2(shutter s) + log2(ISO / 100): what the camera adds to the scene. */
    private double exposureStops() {
        int[] ss = getShutterSpeed();
        double sec = ss[0] == CameraMath.BULB_NUM ? 30 : (double) ss[0] / ss[1];
        int iso = getIso();
        return Math.log(sec) / Math.log(2) + Math.log((iso > 0 ? iso : 100) / 100.0) / Math.log(2);
    }

    public boolean setMeterListener(MeterListener l) {
        handler.removeCallbacks(meterTick);
        meter = l;
        if (l != null) {
            meterT0 = SystemClock.uptimeMillis();
            sceneEv0 = -exposureStops(); // starts on target
            handler.post(meterTick);
        }
        return true;
    }

    public Boolean longExposureNr() { return Boolean.valueOf("true".equals(params.get("long-exposure-nr"))); }

    public void dumpCaps(DumpOut out) {
        out.line("== FakeBackend parameters");
        for (Map.Entry<String, String> e : params.entrySet()) out.line(e.getKey() + "=" + e.getValue());
        out.sync();
    }

    public boolean setLongExposureNr(boolean on) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("long-exposure-nr", String.valueOf(on));
        write(m);
        Log.i(TAG, "long-exposure-nr -> " + on);
        return true;
    }

    public int getIso() {
        try { return Integer.parseInt(params.get("iso-sensitivity")); } catch (RuntimeException e) { return 0; }
    }

    public boolean setIso(int iso) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("iso-sensitivity", String.valueOf(iso));
        write(m);
        Log.i(TAG, "iso -> " + iso);
        return true;
    }

    /** A 16 mm f/3.5 kit lens at the wide end (raw assumed mm). */
    public int focalLengthRaw() { return 16; }

    public void setLensListener(Runnable onChange) {}

    public int apertureX100() { return 350; }

    public void startBuiltinInterval(final int intervalMs, final IntervalListener l) {
        if (!caps.builtinInterval) throw new UnsupportedOperationException("builtin interval");
        Log.i(TAG, "builtin interval start " + intervalMs + "ms");
        l.onStarted(true);
        intervalTick = new Runnable() {
            public void run() {
                shots++;
                Log.i(TAG, "builtin interval shot #" + shots);
                handler.postDelayed(this, intervalMs);
            }
        };
        handler.postDelayed(intervalTick, intervalMs);
    }

    public void stopBuiltinInterval() {
        if (intervalTick != null) handler.removeCallbacks(intervalTick);
        intervalTick = null;
        Log.i(TAG, "builtin interval stop");
    }

    public Map<String, String> debugParams() { return new LinkedHashMap<String, String>(params); }

    /** MF from focus-mode, AF shown as locked; never hot. */
    public void readStatus(pmca.superapp.core.StatusIcons.State s) {
        s.focus = "manual".equals(params.get("focus-mode")) ? pmca.superapp.core.StatusIcons.Focus.MANUAL
                : pmca.superapp.core.StatusIcons.Focus.LOCKED;
        s.hot = Boolean.FALSE;
        s.storageFmt = params.get("storage-fmt");
    }

    public int shots() { return shots; }

    private void check() { if (!open) throw new IllegalStateException("camera not open"); }

    private void startHistogram() {
        handler.post(new Runnable() {
            public void run() {
                if (!open) return;
                if (histListener != null) {
                    short[] h = new short[256];
                    long t = SystemClock.uptimeMillis() / 50;
                    double center = 128 + 60 * Math.sin(t / 40.0) + getExposureCompensation() * 6;
                    for (int i = 0; i < 256; i++) {
                        double d = (i - center) / 38.0;
                        h[i] = (short) (1000 * Math.exp(-d * d) + rnd.nextInt(40));
                    }
                    histListener.onHistogram(h);
                }
                handler.postDelayed(this, 200);
            }
        });
    }

    // ---------------------------------------------------------------- live frames

    private byte[] liveJpeg;
    private int liveEv = Integer.MIN_VALUE;
    /** Copy of exposure-compensation for the live-frame thread (params is UI-thread only). */
    private volatile int liveEvIndex;

    /**
     * A synthetic 640×427 JPEG (bright sky and sun for zebra, a sharp checkerboard and a soft blob for
     * peaking), brightened by the exposure compensation; about 6 frames per second like the a6000.
     */
    public byte[] liveFrame() {
        if (!open) return null;
        try { Thread.sleep(160); } catch (InterruptedException ignored) {}
        int ev = liveEvIndex;
        synchronized (this) {
            if (liveJpeg == null || ev != liveEv) {
                liveJpeg = renderLive(ev);
                liveEv = ev;
            }
            return liveJpeg;
        }
    }

    public void stopLiveFrames() { Log.i(TAG, "stopLiveFrames"); }

    private static int parseInt(String v) {
        try { return v == null ? 0 : Integer.parseInt(v); } catch (NumberFormatException e) { return 0; }
    }

    private static byte[] renderLive(int ev) {
        int w = 640, h = 427;
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint();
        float gain = (float) Math.pow(2, ev / 3.0);
        p.setShader(new android.graphics.LinearGradient(0, 0, 0, h * 0.6f, scale(0xFF8FC0F0, gain), scale(0xFFF3E6C4, gain),
                android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.6f, p);
        p.setShader(new android.graphics.LinearGradient(0, h * 0.6f, 0, h, scale(0xFF3F7F3A, gain), scale(0xFF0E1A0C, gain),
                android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.6f, w, h, p);
        p.setShader(null);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(w * 0.8f, h * 0.2f, h * 0.08f, p);
        int sq = 12, x0 = (int) (w * 0.38f), y0 = (int) (h * 0.4f);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 10; x++) {
                p.setColor(((x + y) & 1) == 0 ? scale(0xFFE0E0E0, gain) : 0xFF202020);
                c.drawRect(x0 + x * sq, y0 + y * sq, x0 + (x + 1) * sq, y0 + (y + 1) * sq, p);
            }
        }
        p.setShader(new android.graphics.RadialGradient(w * 0.18f, h * 0.55f, h * 0.15f,
                scale(0xFFC08060, gain), 0x00C08060, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(w * 0.18f, h * 0.55f, h * 0.15f, p);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(40000);
        b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out);
        b.recycle();
        return out.toByteArray();
    }

    private static int scale(int argb, float g) {
        int r = Math.min(255, Math.round(((argb >> 16) & 0xFF) * g));
        int gg = Math.min(255, Math.round(((argb >> 8) & 0xFF) * g));
        int bb = Math.min(255, Math.round((argb & 0xFF) * g));
        return (argb & 0xFF000000) | (r << 16) | (gg << 8) | bb;
    }
}
