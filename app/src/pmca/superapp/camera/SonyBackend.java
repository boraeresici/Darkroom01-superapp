package pmca.superapp.camera;

import android.hardware.Camera;
import android.os.Handler;
import android.util.Log;
import android.util.Pair;
import android.view.SurfaceHolder;

import com.sony.scalar.hardware.CameraEx;

import pmca.compat.ScalarCompat;
import pmca.superapp.core.BodyQuirks;
import pmca.superapp.core.Flat;
import pmca.superapp.core.Recipe;
import pmca.superapp.core.RecipeExtras;
import pmca.superapp.core.RecipeWriter;
import pmca.superapp.core.RgbMatrix;
import pmca.superapp.core.SensorTable;
import pmca.superapp.core.WbShift;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * CameraEx backend for a6000 (API 10) and a6500 (API 16).
 *
 * Patterns taken from MIT-licensed OpenMemories apps (see app/NOTICE.md):
 *  - shutter: burstableTakePicture(), then cancelTakePicture() inside onShutter (TimeLapse,
 *    BetterManual). onShutter status: 0 ok, 1 cancelled, 2 error.
 *  - preview: getNormalCamera().setPreviewDisplay(holder) + startPreview() (BetterManual).
 *  - startDirectShutter() lets the body's own shutter button work while the app is open
 *    (BetterManual calls it in onResume). It is NOT a bulb control.
 *
 * Only the common stub API is called directly; a6500-only calls go through ScalarCompat.
 * Never call: ScalarProperties.set*, ScalarSystemManager.*, didep.Media format (00_on_kontrol §3).
 */
public final class SonyBackend implements CameraBackend, CameraEx.ShutterListener {
    private static final String TAG = "SonyCam";

    private final Handler handler = new Handler();
    private final Set<String> touched = new HashSet<String>();
    private CameraEx cam;
    private Caps caps;
    private boolean wbShift;
    private List<String> refused = new ArrayList<String>();
    private CameraEx.AutoPictureReviewControl review;
    private int reviewTimeOrig = -1;
    private ShotCallback pendingShot;
    private boolean bulbHeld;
    private boolean directShutter;
    private int focalRaw;
    private Runnable lensListener;
    private final SonyLiveFrames live = new SonyLiveFrames();

    public String name() { return caps != null ? caps.bodyName : "Sony"; }

    public void open() {
        cam = CameraEx.open(0, null); // default OpenOptions: inherit_setting = 1
        cam.setShutterListener(this);
        try {
            review = new CameraEx.AutoPictureReviewControl();
            cam.setAutoPictureReviewControl(review);
            reviewTimeOrig = review.getPictureReviewTime();
        } catch (RuntimeException e) {
            review = null;
            Log.w(TAG, "review control: " + e);
        }
        touched.clear();
        try {
            cam.setFocalLengthChangeListener(new CameraEx.FocalLengthChangeListener() {
                public void onFocalLengthChanged(final int f, CameraEx c) {
                    handler.post(new Runnable() { public void run() {
                        focalRaw = f;
                        if (lensListener != null) lensListener.run();
                    } });
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "focal length listener: " + e);
        }
        caps = readCaps();
        live.attach(cam);
        Log.i(TAG, "open " + caps.summary());
    }

    public void attachPreview(SurfaceHolder holder) {
        if (cam == null) return;
        try {
            Camera c = cam.getNormalCamera();
            c.setPreviewDisplay(holder);
            c.startPreview();
        } catch (Exception e) {
            Log.e(TAG, "preview: " + e);
        }
    }

    public void close() {
        if (cam == null) return;
        live.close(); // before anything else touches the camera
        try { if (bulbHeld) bulbStop(); } catch (RuntimeException ignored) {}
        try { stopBuiltinInterval(); } catch (RuntimeException ignored) {}
        try { if (directShutter) cam.stopDirectShutter(null); } catch (RuntimeException ignored) {}
        try { cam.setPreviewAnalizeListener(null); } catch (RuntimeException ignored) {}
        setMeterListener(null);
        try { cam.setFocalLengthChangeListener(null); } catch (RuntimeException ignored) {}
        lensListener = null;
        try {
            if (review != null && reviewTimeOrig >= 0) review.setPictureReviewTime(reviewTimeOrig);
            cam.setAutoPictureReviewControl(null);
        } catch (RuntimeException ignored) {}
        try { cam.getNormalCamera().stopPreview(); } catch (RuntimeException ignored) {}
        try { cam.release(); } catch (RuntimeException e) { Log.e(TAG, "release: " + e); }
        cam = null;
        handler.removeCallbacksAndMessages(null);
    }

    public Caps caps() { return caps; }

    public void setDirectShutter(boolean on) {
        if (cam == null || on == directShutter) return;
        if (on) cam.startDirectShutter();
        else cam.stopDirectShutter(null);
        directShutter = on;
        // Sequences shoot back to back: no picture review in between.
        if (review != null && reviewTimeOrig >= 0) {
            try { review.setPictureReviewTime(on ? reviewTimeOrig : 0); } catch (RuntimeException ignored) {}
        }
    }

    // ---------------------------------------------------------------- params

    private Camera.Parameters current() { return cam.getNormalCamera().getParameters(); }

    public String flatten() { return current().flatten(); }

    public int write(Map<String, String> kv) {
        if (kv.isEmpty()) return 0;
        Camera.Parameters p = cam.createEmptyParameters();
        for (Map.Entry<String, String> e : kv.entrySet()) p.set(e.getKey(), e.getValue());
        try {
            cam.getNormalCamera().setParameters(p);
            touched.addAll(kv.keySet());
            return kv.size();
        } catch (RuntimeException batch) {
            Log.w(TAG, "batch write refused, retrying key by key: " + batch);
        }
        int n = 0;
        for (Map.Entry<String, String> e : kv.entrySet()) {
            Camera.Parameters one = cam.createEmptyParameters();
            one.set(e.getKey(), e.getValue());
            try {
                cam.getNormalCamera().setParameters(one);
                touched.add(e.getKey());
                n++;
            } catch (RuntimeException ex) {
                Log.w(TAG, "refused " + e.getKey() + "=" + e.getValue() + ": " + ex);
            }
        }
        return n;
    }

    public Set<String> touchedKeys() { return touched; }

    public Recipe readRecipe() {
        Map<String, String> all = Flat.split(flatten());
        if (wbShift) all = WbShift.fromShiftKeys(all);
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (String k : Recipe.KEYS) if (all.containsKey(k)) m.put(k, all.get(k));
        return Recipe.fromMap(m);
    }

    /**
     * Uses the ParametersModifier setters (they only set the same wire keys, see CameraEx.java),
     * then writes through {@link #write} so refused keys are skipped one by one.
     */
    public void applyRecipe(Recipe r) {
        Camera.Parameters p = cam.createEmptyParameters();
        CameraEx.ParametersModifier pm = cam.createParametersModifier(p);
        if (r.colorMode != null) pm.setColorMode(r.colorMode);
        if (r.contrast != null) pm.setContrast(r.contrast);
        if (r.saturation != null) pm.setSaturation(r.saturation);
        if (r.sharpness != null) pm.setSharpness(r.sharpness);
        if (r.whiteBalance != null) p.setWhiteBalance(r.whiteBalance);
        if (r.colorTemp != null) pm.setColorTemperatureForWhiteBalance(r.colorTemp);
        if (r.wbAB != null) pm.setLightBalanceForWhiteBalance(r.wbAB);
        if (r.wbGM != null) pm.setColorCompensationForWhiteBalance(r.wbGM);
        if (r.pictureEffect != null) pm.setPictureEffect(r.pictureEffect);
        if (r.droMode != null) pm.setDROMode(r.droMode);
        if (r.droLevel != null) pm.setDROLevel(r.droLevel);
        // Extras: each ParametersModifier setter writes exactly this wire key (CameraEx.java, a6000).
        for (Map.Entry<String, String> e : r.extra.entrySet()) p.set(e.getKey(), e.getValue());
        // Keep Recipe.KEYS order (white balance before its temperature / shift).
        Map<String, String> set = Flat.split(p.flatten());
        Map<String, String> ordered = new LinkedHashMap<String, String>();
        for (String k : Recipe.KEYS) if (set.containsKey(k)) ordered.put(k, set.get(k));
        for (String k : set.keySet()) if (!ordered.containsKey(k)) ordered.put(k, set.get(k));
        if (wbShift) ordered = WbShift.toShiftKeys(ordered);
        // Style first, fine settings after, then read back (07 G3).
        refused = RecipeWriter.apply(ordered, new RecipeWriter.Target() {
            public int write(Map<String, String> kv) { return SonyBackend.this.write(kv); }
            public Map<String, String> read() { return Flat.split(flatten()); }
        });
        if (!refused.isEmpty()) Log.w(TAG, "recipe keys not taken: " + refused);
    }

    public List<String> lastRefused() { return refused; }

    public void setWbShiftKeys(boolean shiftKeys) {
        wbShift = shiftKeys && caps != null && caps.wbShiftKeys;
        if (caps != null) caps.useWbShiftKeys(wbShift);
    }

    public boolean wbShiftKeys() { return wbShift; }

    // ---------------------------------------------------------------- shooting

    public void takePicture(ShotCallback cb) {
        pendingShot = cb;
        cam.burstableTakePicture();
    }

    /** ShutterListener: 0 = ok, 1 = cancelled, 2 = error. */
    public void onShutter(final int status, CameraEx c) {
        try { cam.cancelTakePicture(); } catch (RuntimeException ignored) {}
        final ShotCallback cb = pendingShot;
        pendingShot = null;
        bulbHeld = false;
        if (cb != null) {
            handler.post(new Runnable() {
                public void run() { cb.onShot(status == CameraEx.ShutterListener.STATUS_OK); }
            });
        }
    }

    /**
     * ⚠ To verify on the body: in BULB, burstableTakePicture() holds the shutter and
     * cancelTakePicture() releases it; onShutter then reports the frame.
     */
    public void bulbStart(ShotCallback cb) {
        pendingShot = cb;
        bulbHeld = true;
        cam.burstableTakePicture();
    }

    public void bulbStop() {
        if (!bulbHeld) return;
        bulbHeld = false;
        cam.cancelTakePicture();
    }

    /** Second line of defence: never reaches shiftFocusPosition on a body BodyQuirks blocks (a6000 freeze). */
    public boolean shiftFocus(int steps) {
        if (caps == null || !caps.focusShift) {
            Log.w(TAG, "shiftFocus blocked on " + name());
            return false;
        }
        return cam.shiftFocusPosition(steps);
    }

    public int getExposureCompensation() { return current().getExposureCompensation(); }

    public void setExposureCompensation(int index) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("exposure-compensation", String.valueOf(caps.expComp.clamp(index)));
        write(m);
    }

    public void adjustShutterSpeed(int thirds) { cam.adjustShutterSpeed(thirds); }

    public int[] getShutterSpeed() {
        try {
            Pair<?, ?> ss = cam.createParametersModifier(current()).getShutterSpeed();
            return new int[]{((Integer) ss.first).intValue(), ((Integer) ss.second).intValue()};
        } catch (RuntimeException e) {
            return null;
        }
    }

    public int inhibition() {
        try { return cam.getInhibitionInfo(); } catch (RuntimeException e) { return 0; }
    }

    public void setHistogramListener(final HistogramListener l) {
        if (l == null) { cam.setPreviewAnalizeListener(null); return; }
        cam.setPreviewAnalizeListener(new CameraEx.PreviewAnalizeListener() {
            public void onAnalizedData(CameraEx.AnalizedData d, CameraEx c) {
                l.onHistogram(d != null && d.hist != null ? d.hist.Y : null);
            }
        });
    }

    // ---------------------------------------------------------------- Holy Grail (pmca-timelapse ExposureBridge, MIT)

    public boolean setMeterListener(final MeterListener l) {
        if (cam == null) return false;
        try {
            if (l == null) { cam.setProgramLineRangeOverListener(null); return true; }
            cam.setProgramLineRangeOverListener(new CameraEx.ProgramLineRangeOverListener() {
                public void onAERange(boolean ae, boolean iris, boolean shutter, CameraEx c) {}
                public void onEVRange(final int ev, CameraEx c) {
                    handler.post(new Runnable() { public void run() { l.onEv(ev); } });
                }
                public void onMeteringRange(boolean outOfRange, CameraEx c) {}
            });
            return true;
        } catch (Throwable t) { // RuntimeException, or NoSuchMethodError on an older firmware
            Log.w(TAG, "meter listener: " + t);
            return false;
        }
    }

    public Boolean longExposureNr() {
        try {
            CameraEx.ParametersModifier pm = cam.createParametersModifier(current());
            return pm.isSupportedLongExposureNR() ? Boolean.valueOf(pm.getLongExposureNR()) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public boolean setLongExposureNr(boolean on) {
        Camera.Parameters p = cam.createEmptyParameters();
        cam.createParametersModifier(p).setLongExposureNR(on);
        Map<String, String> kv = Flat.split(p.flatten());
        return !kv.isEmpty() && write(kv) == kv.size();
    }

    public int getIso() {
        try { return Math.max(0, cam.createParametersModifier(current()).getISOSensitivity()); } catch (RuntimeException e) { return 0; }
    }

    public boolean setIso(int iso) {
        Camera.Parameters p = cam.createEmptyParameters();
        cam.createParametersModifier(p).setISOSensitivity(iso);
        Map<String, String> kv = Flat.split(p.flatten());
        return !kv.isEmpty() && write(kv) == kv.size();
    }

    // ---------------------------------------------------------------- lens

    public int focalLengthRaw() {
        if (focalRaw > 0) return focalRaw;
        try {
            CameraEx.LensInfo li = cam.getLensInfo();
            // A prime reports wide == tele; a zoom's position is only known from the listener.
            if (li != null && li.FocalLength != null && li.FocalLength.wide == li.FocalLength.tele) return Math.max(0, li.FocalLength.wide);
        } catch (RuntimeException ignored) {}
        return 0;
    }

    public void setLensListener(Runnable onChange) { lensListener = onChange; }

    /** ParametersModifier.getAperture() ("aperture" key), ×100 as BetterManual shows it (MIT). */
    public int apertureX100() {
        try { return Math.max(0, cam.createParametersModifier(current()).getAperture()); } catch (RuntimeException e) { return 0; }
    }

    // ---------------------------------------------------------------- built-in interval (a6500)

    public void startBuiltinInterval(int intervalMs, final IntervalListener l) {
        if (!caps.builtinInterval) throw new UnsupportedOperationException("builtin interval");
        Camera.Parameters p = cam.createEmptyParameters();
        ScalarCompat.setIntervalRecTime(cam.createParametersModifier(p), intervalMs);
        write(Flat.split(p.flatten()));
        ScalarCompat.setIntervalRecListener(cam, new ScalarCompat.IntervalRecCallback() {
            public void onStart(final boolean ok) { handler.post(new Runnable() { public void run() { l.onStarted(ok); } }); }
            public void onStop() { handler.post(new Runnable() { public void run() { l.onStopped(); } }); }
        });
        ScalarCompat.setIntervalRecMode(cam, true);
        ScalarCompat.startIntervalRec(cam);
    }

    public void stopBuiltinInterval() {
        if (cam == null || caps == null || !caps.builtinInterval) return;
        try { ScalarCompat.stopIntervalRec(cam); } catch (RuntimeException ignored) {}
        ScalarCompat.setIntervalRecMode(cam, false);
        ScalarCompat.setIntervalRecListener(cam, null);
    }

    public Map<String, String> debugParams() { return Flat.split(flatten()); }

    /**
     * One getParameters() read. Only MF is known: AF searching / locked / failed would need
     * CameraEx.AutoFocusDoneListener / AutoFocusStartListener, which are in the stub but not used or
     * verified yet ⚠, so AF stays UNKNOWN (icon hidden). Heat: didep.Temperature exists in the stub but is
     * not called ⚠, so {@code hot} stays null (icon hidden).
     */
    public void readStatus(pmca.superapp.core.StatusIcons.State s) {
        try {
            Camera.Parameters p = current();
            s.focus = "manual".equals(p.get("focus-mode")) ? pmca.superapp.core.StatusIcons.Focus.MANUAL
                    : pmca.superapp.core.StatusIcons.Focus.UNKNOWN; // ⚠ AF state needs the AF listeners
            s.storageFmt = p.get(pmca.superapp.core.BodyQuirks.STORAGE_FMT);
        } catch (RuntimeException e) {
            Log.w(TAG, "readStatus: " + e);
        }
    }

    public void dumpCaps(DumpOut out) { SonyCapsDump.dump(cam, out); }

    public byte[] liveFrame() { return live.frame(); }

    public void stopLiveFrames() { live.stop(); }

    // ---------------------------------------------------------------- capabilities

    private Caps readCaps() {
        Caps c = new Caps();
        c.sdk = ScalarCompat.sdk();
        String model = ScalarCompat.modelName();
        c.bodyName = model.length() > 0 ? model : ("Sony API " + c.sdk);
        c.sensorWidthMm = SensorTable.widthMm(model);
        c.sensorKnown = SensorTable.known(model);
        Camera.Parameters p = current();
        CameraEx.ParametersModifier pm = cam.createParametersModifier(p);
        c.colorModes = strings(safeList(pm, 0));
        c.pictureEffects = strings(safeList(pm, 1));
        c.droModes = strings(safeList(pm, 2));
        List<String> wb = p.getSupportedWhiteBalance();
        if (wb != null) c.whiteBalances = new ArrayList<String>(wb);
        try { c.contrast = new Caps.Range(pm.getMinContrast(), pm.getMaxContrast()); } catch (RuntimeException ignored) {}
        try { c.saturation = new Caps.Range(pm.getMinSaturation(), pm.getMaxSaturation()); } catch (RuntimeException ignored) {}
        try { c.sharpness = new Caps.Range(pm.getMinSharpness(), pm.getMaxSharpness()); } catch (RuntimeException ignored) {}
        try { c.wbLightAB = new Caps.Range(pm.getMinLightBalanceForWhiteBalance(), pm.getMaxLightBalanceForWhiteBalance()); } catch (RuntimeException ignored) {}
        try { c.wbLightGM = new Caps.Range(pm.getMinColorCompensationForWhiteBalance(), pm.getMaxColorCompensationForWhiteBalance()); } catch (RuntimeException ignored) {}
        try {
            c.wbShiftKeys = pm.isWhiteBalanceShiftModeSupported();
            c.wbShiftLB = new Caps.Range(pm.getMinWhiteBalanceShiftLB(), pm.getMaxWhiteBalanceShiftLB());
            c.wbShiftCC = new Caps.Range(pm.getMinWhiteBalanceShiftCC(), pm.getMaxWhiteBalanceShiftCC());
        } catch (RuntimeException ignored) {}
        if (c.wbShiftKeys && !c.wbShiftLB.ok()) c.wbShiftKeys = false;
        c.useWbShiftKeys(false); // the activity switches after open, from the saved setting
        try { c.colorTemp = new Caps.Range(pm.getMinColorTemperatureForWhiteBalance(), pm.getMaxColorTemperatureForWhiteBalance()); } catch (RuntimeException ignored) {}
        try { c.droLevel = new Caps.Range(1, pm.getMaxDROLevel()); } catch (RuntimeException ignored) {}
        try {
            c.focusShiftReported = pm.isSupportedFocusShift();
            c.focusShiftStep = new Caps.Range(pm.getMinFocusShift(), pm.getMaxFocusShift());
        } catch (RuntimeException ignored) {}
        c.focusShift = BodyQuirks.focusShiftAllowed(model, c.sdk, c.focusShiftReported);
        c.focusDriveParam = p.get("focus-drive-supported");
        c.maxFocusDriveSpeedParam = p.get("max-focus-drive-speed");
        try {
            c.expComp = new Caps.Range(p.getMinExposureCompensation(), p.getMaxExposureCompensation());
            c.expCompStep = p.getExposureCompensationStep();
        } catch (RuntimeException ignored) {}
        try {
            c.builtinInterval = ScalarCompat.supportsBuiltinInterval(pm);
            for (Object o : ScalarCompat.supportedIntervalRecTimes(pm)) {
                try { c.builtinIntervalMs.add(Integer.valueOf(String.valueOf(o))); } catch (NumberFormatException ignored) {}
            }
        } catch (RuntimeException ignored) {}
        readExtraCaps(c, pm);
        readHardwareCaps(c, pm);
        try { c.autoShutterLowLimit = pm.isSupportedAutoShutterSpeedLowLimit(); } catch (RuntimeException ignored) {}
        try {
            List<Camera.Size> sizes = p.getSupportedPictureSizes();
            if (sizes != null) for (Camera.Size s : sizes) c.pictureWidthPx = Math.max(c.pictureWidthPx, s.width);
        } catch (RuntimeException ignored) {}
        c.bulb = ScalarCompat.bulbSupported();
        c.silentShutter = ScalarCompat.has(pm.getClass(), "isSupportedSilentShutterMode");
        return c;
    }

    /** Ranges / option lists of the RecipeExtras, each read on its own so one refusal drops only that one. */
    private static void readExtraCaps(Caps c, CameraEx.ParametersModifier pm) {
        try {
            for (Object t : pm.getSupportedColorDepthTypes()) {
                String type = String.valueOf(t);
                try { c.extraRanges.put(RecipeExtras.depthKey(type), new Caps.Range(pm.getMinColorDepth(type), pm.getMaxColorDepth(type))); }
                catch (RuntimeException ignored) {}
            }
        } catch (RuntimeException ignored) {}
        try { c.extraRanges.put("pe-toy-camera-tuning", new Caps.Range(pm.getMinToyCameraTuning(), pm.getMaxToyCameraTuning())); } catch (RuntimeException ignored) {}
        try { c.extraRanges.put("pe-soft-focus-effect-level", new Caps.Range(pm.getMinPictureEffectSoftFocusEffectLevel(), pm.getMaxPictureEffectSoftFocusEffectLevel())); } catch (RuntimeException ignored) {}
        try { c.extraRanges.put("pe-rough-mono-effect-level", new Caps.Range(pm.getMinPictureEffectRoughMonoEffectLevel(), pm.getMaxPictureEffectRoughMonoEffectLevel())); } catch (RuntimeException ignored) {}
        try { c.extraRanges.put("pe-hdr-art-effect-level", new Caps.Range(pm.getMinPictureEffectHDRArtEffectLevel(), pm.getMaxPictureEffectHDRArtEffectLevel())); } catch (RuntimeException ignored) {}
        try { c.extraRanges.put("pe-watercolor-effect-level", new Caps.Range(pm.getMinPictureEffectWaterColorEffectLevel(), pm.getMaxPictureEffectWaterColorEffectLevel())); } catch (RuntimeException ignored) {}
        try { c.extraRanges.put("pe-illust-effect-level", new Caps.Range(pm.getMinPictureEffectIllustEffectLevel(), pm.getMaxPictureEffectIllustEffectLevel())); } catch (RuntimeException ignored) {}
        putList(c, "pe-toy-camera-effect", pm, 0);
        putList(c, "pe-soft-high-key-effect", pm, 1);
        putList(c, "pe-part-color-effect", pm, 2);
        putList(c, "pe-posterization-effect", pm, 3);
        putList(c, "pe-miniature-focus-area", pm, 4);
        // Drop ranges the body reports as empty (0..0 or min > max).
        java.util.Iterator<Map.Entry<String, Caps.Range>> it = c.extraRanges.entrySet().iterator();
        while (it.hasNext()) if (!it.next().getValue().ok()) it.remove();
    }

    private static final List<String> OFF_ON = java.util.Arrays.asList("false", "true");

    /** 07 G1 / G2: colour matrix, sharpness gain, lens correction levels, a6500 Pro colour. Each gated on its own. */
    private static void readHardwareCaps(Caps c, CameraEx.ParametersModifier pm) {
        try { c.rgbMatrix = pm.isRGBMatrixSupported(); } catch (RuntimeException ignored) {}
        if (c.rgbMatrix) c.extraValues.put(RgbMatrix.K_MODE, OFF_ON);
        try {
            if (pm.isSharpnessGainModeSupported()) {
                c.extraValues.put("sharpness-gain-mode", OFF_ON);
                Caps.Range r = new Caps.Range(pm.getMinSharpnessGain(), pm.getMaxSharpnessGain());
                if (r.ok()) c.extraRanges.put("sharpness-gain", r);
            }
        } catch (RuntimeException ignored) {}
        try {
            List<String> types = strings(pm.getSupportedLensCorrections());
            if (!types.isEmpty()) {
                c.extraValues.put("lens-correction", OFF_ON);
                for (String[] kt : RecipeExtras.LENS_LEVELS) {
                    if (!types.contains(kt[1])) continue;
                    try {
                        Caps.Range r = new Caps.Range(pm.getMinLensCorrectionLevel(kt[1]), pm.getMaxLensCorrectionLevel(kt[1]));
                        if (r.ok()) c.extraRanges.put(kt[0], r);
                    } catch (RuntimeException ignored) {}
                }
            }
        } catch (RuntimeException ignored) {}
        // a6500 only, not in the common stub: reflection
        try {
            List<String> pro = strings(ScalarCompat.supportedProColorModes(pm));
            if (!pro.isEmpty()) c.extraValues.put(RecipeExtras.K_PRO_COLOR, pro);
        } catch (RuntimeException ignored) {}
    }

    private static void putList(Caps c, String key, CameraEx.ParametersModifier pm, int which) {
        try {
            List<?> l;
            switch (which) {
                case 0: l = pm.getSupportedPictureEffectToyCameraEffects(); break;
                case 1: l = pm.getSupportedPictureEffectSoftHighKeyEffects(); break;
                case 2: l = pm.getSupportedPictureEffectPartColorEffects(); break;
                case 3: l = pm.getSupportedPictureEffectPosterizationEffects(); break;
                default: l = pm.getSupportedPictureEffectMiniatureFocusAreas(); break;
            }
            List<String> s = strings(l);
            if (!s.isEmpty()) c.extraValues.put(key, s);
        } catch (RuntimeException ignored) {}
    }

    private static List<?> safeList(CameraEx.ParametersModifier pm, int which) {
        try {
            switch (which) {
                case 0: return pm.getSupportedColorModes();
                case 1: return pm.getSupportedPictureEffects();
                default: return pm.getSupportedDROModes();
            }
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static List<String> strings(List<?> l) {
        List<String> out = new ArrayList<String>();
        if (l != null) for (Object o : l) out.add(String.valueOf(o));
        return out;
    }
}
