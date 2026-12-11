package pmca.superapp.test;

import pmca.superapp.camera.CameraMath;
import pmca.superapp.camera.Caps;
import pmca.superapp.core.BodyList;
import pmca.superapp.core.BodyQuirks;
import pmca.superapp.core.CardIndex;
import pmca.superapp.core.FilmMeta;
import pmca.superapp.core.FormatCheck;
import pmca.superapp.core.FrameNotes;
import pmca.superapp.core.Develop;
import pmca.superapp.core.DevelopGate;
import pmca.superapp.core.Grain;
import pmca.superapp.core.Lut3D;
import pmca.superapp.core.Json;
import pmca.superapp.core.Pairing;
import pmca.superapp.core.RemoteApi;
import pmca.superapp.core.GridSpec;
import pmca.superapp.core.LiveAnalysis;
import pmca.superapp.core.SettingsPack;
import pmca.superapp.core.MeterNeedle;
import pmca.superapp.core.Roll;
import pmca.superapp.core.Flat;
import pmca.superapp.core.GreyCardWb;
import pmca.superapp.core.ProfileStore;
import pmca.superapp.core.Recipe;
import pmca.superapp.core.RecipeExtras;
import pmca.superapp.core.Recipes;
import pmca.superapp.core.RecipeWriter;
import pmca.superapp.core.RgbMatrix;
import pmca.superapp.core.WbShift;
import pmca.superapp.core.Sequencer;
import pmca.superapp.core.SessionGuard;
import pmca.superapp.core.SensorTable;
import pmca.superapp.core.StatusIcons;
import pmca.superapp.ui.KeyMap;
import pmca.superapp.ui.Menu;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/** Plain-JVM tests for everything that needs no camera. Run with test/run.sh. */
public final class CoreTests {

    // ---------------------------------------------------------------- tiny harness

    static int failures;

    static void eq(Object exp, Object got, String what) {
        if (exp == null ? got != null : !exp.equals(got)) throw new AssertionError(what + ": expected <" + exp + "> got <" + got + ">");
    }

    static void ok(boolean c, String what) { if (!c) throw new AssertionError(what); }

    public static void main(String[] a) throws Exception {
        // The tests check the Turkish labels; testLanguage* switch to English and back.
        pmca.superapp.core.Lang.set(pmca.superapp.core.Lang.TR);
        pmca.superapp.ui.Strings.apply();
        int n = 0;
        for (Method m : CoreTests.class.getDeclaredMethods()) {
            if (!m.getName().startsWith("test")) continue;
            n++;
            try {
                m.invoke(null);
                System.out.println("  ok   " + m.getName());
            } catch (java.lang.reflect.InvocationTargetException e) {
                failures++;
                System.out.println("  FAIL " + m.getName() + ": " + e.getCause());
            }
        }
        System.out.println(n + " tests, " + failures + " failed");
        System.exit(failures == 0 ? 0 : 1);
    }

    static File tmp(String name) throws Exception {
        File d = new File(System.getProperty("java.io.tmpdir"), "superapp-test-" + System.nanoTime());
        d.mkdirs();
        return new File(d, name);
    }

    // ---------------------------------------------------------------- Recipe / Flat

    static void testRecipeRoundTrip() {
        Recipe r = new Recipe();
        r.colorMode = "neutral"; r.contrast = -2; r.wbAB = 3; r.wbGM = -1; r.pictureEffect = "off";
        Recipe back = Recipe.parse(r.serialize());
        eq(r, back, "round trip");
        eq("color-mode=neutral;contrast=-2;light-balance-for-white-balance=3;color-compensation-for-white-balance=-1;picture-effect=off",
                r.serialize(), "wire format + key order");
        ok(new Recipe().isEmpty(), "empty");
    }

    static void testSequencerCounterCountsFrames() {
        Sequencer.Program plain = new Sequencer.Program() {
            public Sequencer.Step next(int i) { return null; }
            public int total() { return 3; }
            public void cleanup() {}
        };
        eq("2 / 3", Sequencer.counter(plain, 1, 3), "plain program counts steps");
        Sequencer.Framed bulb = new Sequencer.Framed(2) {   // exposure, gap, exposure, ... (2n - 1 steps)
            public Sequencer.Step next(int i) { return null; }
            public int total() { return 9; }
            public void cleanup() {}
        };
        eq("1 / 5", Sequencer.counter(bulb, 0, 9), "first exposure");
        eq("1 / 5", Sequencer.counter(bulb, 1, 9), "gap after it");
        eq("3 / 5", Sequencer.counter(bulb, 4, 9), "third exposure");
        eq("5 / 5", Sequencer.counter(bulb, 8, 9), "last exposure");
        eq("5 / 5", Sequencer.counter(bulb, 12, 9), "never past the end");
        eq("4", Sequencer.counter(bulb, 6, -1), "endless: frame number only");
        eq("2 / 4", Sequencer.counter(new Sequencer.Framed(3) {   // focus stack: 3n - 2 steps
            public Sequencer.Step next(int i) { return null; }
            public int total() { return 10; }
            public void cleanup() {}
        }, 3, 10), "focus stack second frame");
    }

    static void testRecipeIgnoresJunk() {
        Recipe r = Recipe.parse("contrast=abc;saturation=2;=x;foo;whitebalance=");
        eq(null, r.contrast, "bad int dropped");
        eq(2, r.saturation, "good int");
        eq(null, r.whiteBalance, "empty string dropped");
    }

    static void testFlatDiffSkipsReadOnly() {
        Map<String, String> snap = Flat.split("contrast=0;max-contrast=3;color-mode-values=a,b;saturation=1;focus-shift-supported=true");
        Map<String, String> now = Flat.split("contrast=2;max-contrast=9;saturation=1");
        eq("{contrast=0}", Flat.diff(snap, now).toString(), "diff");
    }

    static void testRestoreOrderPutsWbBeforeTemperature() {
        Map<String, String> d = new LinkedHashMap<String, String>();
        d.put(Recipe.K_COLOR_TEMP, "5000");
        d.put("drive-mode", "single");
        d.put(Recipe.K_WB, "auto");
        eq(Arrays.asList("drive-mode", Recipe.K_WB, Recipe.K_COLOR_TEMP), Flat.restoreOrder(d), "order");
    }

    static void testExtrasRoundTripAndOrder() {
        Recipe r = new Recipe();
        r.pictureEffect = "toy-camera";
        r.setExtra("pe-toy-camera-effect", "warm");
        r.setExtra("pe-toy-camera-tuning", -2);
        r.setExtra(RecipeExtras.K_EXPOSURE, 3);
        r.setExtra("color-depth-red", 4);
        Recipe back = Recipe.parse(r.serialize());
        eq(r, back, "round trip with extras");
        eq(-2, back.extraInt("pe-toy-camera-tuning"), "int extra");
        ok(r.serialize().indexOf("picture-effect") < r.serialize().indexOf("pe-toy-camera-effect"), "effect before its options");
        eq(null, Recipe.parse("color-depth-red=abc;pe-unknown=1").extra.get("color-depth-red"), "bad int dropped");
        ok(!Recipe.parse("pe-unknown=1").extra.containsKey("pe-unknown"), "unknown key ignored");
        eq(2, RecipeExtras.forEffect("toy-camera").size(), "toy-camera options");
        eq(0, RecipeExtras.forEffect("off").size(), "off has none");
    }

    static void testSanitizeExtras() {
        Caps c = caps();
        c.expComp = new Caps.Range(-15, 15);
        c.extraRanges.put("color-depth-red", new Caps.Range(-7, 7));
        c.extraValues.put("pe-toy-camera-effect", Arrays.asList("normal", "warm"));
        Recipe r = new Recipe();
        r.setExtra(RecipeExtras.K_EXPOSURE, 20);
        r.setExtra("color-depth-red", -9);
        r.setExtra("color-depth-blue", 2);           // body reports no range
        r.setExtra("pe-toy-camera-effect", "warm");
        r.setExtra("pe-part-color-effect", "red");   // body reports no list
        List<String> w = new ArrayList<String>();
        Recipe s = Recipes.sanitize(r, c, w);
        eq(15, s.extraInt(RecipeExtras.K_EXPOSURE), "EV clamped");
        eq(-7, s.extraInt("color-depth-red"), "depth clamped");
        eq(null, s.extra.get("color-depth-blue"), "unsupported channel dropped");
        eq("warm", s.extra.get("pe-toy-camera-effect"), "option kept");
        eq(null, s.extra.get("pe-part-color-effect"), "unknown list dropped");
        eq(4, w.size(), "warnings " + w);
    }

    static void testMinShutterTable() {
        eq(CameraMath.SHUTTER.length, CameraMath.MIN_SHUTTER_RAW.length, "table aligned with SHUTTER");
        for (int i = 2; i < CameraMath.MIN_SHUTTER_RAW.length; i++)
            ok(CameraMath.MIN_SHUTTER_RAW[i] > CameraMath.MIN_SHUTTER_RAW[i - 1], "monotonic at " + i);
        eq(8459560, CameraMath.MIN_SHUTTER_RAW[45], "BetterManual typo fixed (8\")");
        eq("1/250", CameraMath.formatMinShutter(CameraMath.MIN_SHUTTER_RAW[12]), "label");
        eq(12, CameraMath.minShutterIndex(3500), "nearest on log scale");
        eq(-1, CameraMath.minShutterIndex(0), "unset");
    }

    static void testSanitizeMinShutter() {
        Caps c = caps();
        Recipe r = new Recipe();
        r.setExtra(RecipeExtras.K_MIN_SHUTTER, 3500);
        List<String> w = new ArrayList<String>();
        eq(null, Recipes.sanitize(r, c, w).extra.get(RecipeExtras.K_MIN_SHUTTER), "dropped when unsupported");
        eq(1, w.size(), "warned");
        c.autoShutterLowLimit = true;
        eq(CameraMath.MIN_SHUTTER_RAW[12], Recipes.sanitize(r, c, w).extraInt(RecipeExtras.K_MIN_SHUTTER), "snapped to table");
        Recipe back = Recipe.parse(r.serialize());
        eq(3500, back.extraInt(RecipeExtras.K_MIN_SHUTTER), "profile round trip");
    }

    static void testAstroRules() {
        eq(500.0 / (16 * 1.5), CameraMath.rule500(16, 1.5), "500 rule");
        double t = CameraMath.npf(16, 2.8, 3.9);
        ok(t > 13 && t < 14, "NPF 16mm f/2.8 ~13.4s: " + t);
        eq(0.0, CameraMath.npf(0, 2.8, 3.9), "no focal");
        int i = CameraMath.shutterIndexAtMost(13.4);
        eq("13\"", CameraMath.formatShutter(CameraMath.SHUTTER[i]), "slowest not longer");
        eq(0, CameraMath.shutterIndexAtMost(0.0001), "fastest when all longer");
        eq(16.0, CameraMath.focalMm(16), "mm");
        eq(16.0, CameraMath.focalMm(1600), "1/100 mm");
        eq(0.0, CameraMath.focalMm(0), "unknown");
        Caps c = new Caps();
        eq(3.9, c.pixelPitchUm(), "default pitch");
        c.pictureWidthPx = 6000;
        ok(Math.abs(c.pixelPitchUm() - 3.9167) < 0.001, "pitch from width");
    }

    // ---------------------------------------------------------------- sanitize

    static Caps caps() {
        Caps c = new Caps();
        c.colorModes.addAll(Arrays.asList("standard", "neutral", "mono"));
        c.whiteBalances.addAll(Arrays.asList("auto", "color-temp"));
        c.pictureEffects.add("off");
        c.droModes.addAll(Arrays.asList("off", "auto"));
        c.contrast = new Caps.Range(-3, 3);
        c.saturation = new Caps.Range(-3, 3);
        c.sharpness = new Caps.Range(-3, 3);
        c.wbAB = new Caps.Range(-7, 7);
        return c;
    }

    static void testSanitizeClampsAndDrops() {
        Recipe r = new Recipe();
        r.colorMode = "sepia"; r.contrast = 5; r.wbGM = 2; r.wbAB = -9;
        List<String> w = new ArrayList<String>();
        Recipe s = Recipes.sanitize(r, caps(), w);
        eq(null, s.colorMode, "unsupported style dropped");
        eq(3, s.contrast, "clamped");
        eq(-7, s.wbAB, "clamped AB");
        eq(null, s.wbGM, "unsupported range dropped");
        eq(4, w.size(), "warnings " + w);
    }

    static void testSanitizeTemperatureNeedsColorTempWb() {
        Caps c = caps();
        c.colorTemp = new Caps.Range(2500, 9900);
        Recipe r = new Recipe();
        r.whiteBalance = "auto"; r.colorTemp = 4000;
        eq(null, Recipes.sanitize(r, c, null).colorTemp, "temp without color-temp WB dropped");
        r.whiteBalance = "color-temp";
        eq(4000, Recipes.sanitize(r, c, null).colorTemp, "kept with color-temp");
    }

    static void testStartersAreValidAgainstFakeLikeCaps() {
        for (ProfileStore.Profile p : Recipes.starters()) ok(!p.recipe.isEmpty(), p.name);
    }

    /** Caps like FakeBackend's a6000-like body (FakeBackend itself needs android.os.Build). */
    static Caps fullCaps() {
        Caps c = new Caps();
        c.colorModes.addAll(Arrays.asList("standard", "vivid", "neutral", "clear", "deep", "light",
                "portrait", "landscape", "sunset", "night", "red-leaves", "mono", "sepia"));
        c.whiteBalances.addAll(Arrays.asList("auto", "daylight", "color-temp"));
        c.pictureEffects.addAll(Arrays.asList("off", "toy-camera", "soft-high-key"));
        c.droModes.addAll(Arrays.asList("off", "on", "auto"));
        c.contrast = new Caps.Range(-3, 3);
        c.saturation = new Caps.Range(-3, 3);
        c.sharpness = new Caps.Range(-3, 3);
        c.wbAB = new Caps.Range(-7, 7);
        c.wbGM = new Caps.Range(-7, 7);
        c.expComp = new Caps.Range(-15, 15);
        for (String t : RecipeExtras.DEPTH_TYPES) c.extraRanges.put(RecipeExtras.depthKey(t), new Caps.Range(-7, 7));
        c.extraRanges.put("pe-toy-camera-tuning", new Caps.Range(-3, 3));
        c.extraValues.put("pe-toy-camera-effect", Arrays.asList("normal", "cool", "warm", "green", "magenta"));
        return c;
    }

    static void testStartersSanitizeCleanAndRoundTrip() {
        Caps c = fullCaps();
        for (ProfileStore.Profile p : Recipes.starters()) {
            List<String> w = new ArrayList<String>();
            Recipe s = Recipes.sanitize(p.recipe, c, w);
            eq(0, w.size(), p.name + " warnings " + w);
            eq(p.recipe, s, p.name + " unchanged by sanitize");
            eq(p.recipe, Recipe.parse(p.recipe.serialize()), p.name + " round trip");
        }
    }

    static void testStartersJpegOnlyIsMarked() {
        int jpeg = 0;
        for (ProfileStore.Profile p : Recipes.starters()) {
            boolean marked = p.name.contains("JPEG");
            eq(marked, p.recipe.jpegOnly(), p.name + ": JPEG-only iff named so");
            if (p.recipe.jpegOnly()) jpeg++;
            else if (p.recipe.colorMode == null) ok(false, p.name + ": RAW-friendly recipe needs a Creative Style");
        }
        ok(jpeg >= 1, "at least one JPEG-only starter");
        Recipe r = new Recipe();
        ok(!r.jpegOnly(), "no effect");
        r.pictureEffect = "off";
        ok(!r.jpegOnly(), "effect off");
        r.pictureEffect = "toy-camera";
        ok(r.jpegOnly(), "toy camera");
    }

    static void testInstantStartersCarryFilmDirection() {
        Recipe soft = null, warm = null;
        for (ProfileStore.Profile p : Recipes.starters()) {
            if (p.name.equals("Anlık (yumuşak)")) soft = p.recipe;
            if (p.name.equals("Polaroid sıcak")) warm = p.recipe;
        }
        ok(soft != null && warm != null, "instant starters present");
        ok(soft.extraInt("color-depth-yellow") > 0 && soft.extraInt("color-depth-blue") < 0, "FP-100c: yellow up, blue down");
        ok(soft.extraInt(RecipeExtras.K_EXPOSURE) > 0, "FP-100c: brighter");
        ok(warm.wbAB > 0 && warm.saturation < 0, "PX-70 warm: amber, desaturated");
    }

    // ---------------------------------------------------------------- SessionGuard

    // ---------------------------------------------------------------- 07 G1-G3, WB key set

    static void testRecipeWriterStagesStyleFirst() {
        Map<String, String> kv = new LinkedHashMap<String, String>();
        kv.put("contrast", "2"); kv.put("color-mode", "mono"); kv.put("saturation", "-1"); kv.put("picture-effect", "off");
        List<Map<String, String>> st = RecipeWriter.stages(kv);
        eq(Arrays.asList("color-mode", "picture-effect"), new ArrayList<String>(st.get(0).keySet()), "stage 1");
        eq(Arrays.asList("contrast", "saturation"), new ArrayList<String>(st.get(1).keySet()), "stage 2 keeps order");
    }

    /** A body that resets the fine settings when the style changes: a single call would lose them. */
    static void testRecipeWriterSurvivesStyleReset() {
        final Map<String, String> body = new LinkedHashMap<String, String>();
        body.put("color-mode", "standard"); body.put("contrast", "0"); body.put("sharpness", "0");
        final List<Integer> calls = new ArrayList<Integer>();
        RecipeWriter.Target t = new RecipeWriter.Target() {
            public int write(Map<String, String> kv) {
                calls.add(kv.size());
                body.putAll(kv);
                if (kv.containsKey("color-mode")) { body.put("contrast", "0"); body.put("sharpness", "0"); }
                return kv.size();
            }
            public Map<String, String> read() { return body; }
        };
        Map<String, String> kv = new LinkedHashMap<String, String>();
        kv.put("color-mode", "mono"); kv.put("contrast", "+2"); kv.put("sharpness", "-1");
        List<String> refused = RecipeWriter.apply(kv, t);
        eq(Arrays.asList(1, 2), calls, "two calls");
        eq("+2", body.get("contrast"), "fine setting survived");
        ok(refused.isEmpty(), "+2 equals 2: " + refused);
    }

    static void testRecipeWriterReportsRefused() {
        Map<String, String> want = new LinkedHashMap<String, String>();
        want.put("contrast", "3"); want.put("rgb-matrix", "1024, 0,0,0,1024,0,0,0,1024"); want.put("rgb-matrix-mode", "TRUE"); want.put("pro-color-mode", "x");
        Map<String, String> got = Flat.split("contrast=2;rgb-matrix=1024,0,0,0,1024,0,0,0,1024;rgb-matrix-mode=true");
        eq(Arrays.asList("contrast=3→2", "pro-color-mode=x→∅"), RecipeWriter.refused(want, got), "refused");
    }

    static void testWbShiftKeysRoundTrip() {
        Map<String, String> kv = new LinkedHashMap<String, String>();
        kv.put("whitebalance", "auto"); kv.put(Recipe.K_WB_AB, "3"); kv.put(Recipe.K_WB_GM, "-2"); kv.put("contrast", "1");
        Map<String, String> s = WbShift.toShiftKeys(kv);
        eq(Arrays.asList("whitebalance", WbShift.MODE, WbShift.LB, WbShift.CC, "contrast"), new ArrayList<String>(s.keySet()), "order");
        eq("true", s.get(WbShift.MODE), "mode on");
        eq("3", s.get(WbShift.LB), "A-B as is");
        eq(String.valueOf(-2 * WbShift.CC_SIGN), s.get(WbShift.CC), "G-M sign");
        Map<String, String> back = WbShift.fromShiftKeys(s);
        eq("3", back.get(Recipe.K_WB_AB), "A-B back");
        eq("-2", back.get(Recipe.K_WB_GM), "G-M back");
        Map<String, String> off = WbShift.fromShiftKeys(Flat.split(WbShift.MODE + "=false;" + WbShift.LB + "=5;" + WbShift.CC + "=4"));
        eq("0", off.get(Recipe.K_WB_AB), "mode off reads 0");
    }

    static void testCapsUseWbShiftKeysMirrorsGm() {
        Caps c = new Caps();
        c.wbLightAB = new Caps.Range(-7, 7); c.wbLightGM = new Caps.Range(-7, 7);
        c.wbShiftKeys = true;
        c.wbShiftLB = new Caps.Range(-9, 9); c.wbShiftCC = new Caps.Range(-4, 6);
        c.useWbShiftKeys(true);
        eq(-9, c.wbAB.min, "LB range");
        eq(-6, c.wbGM.min, "CC mirrored min");
        eq(4, c.wbGM.max, "CC mirrored max");
        c.useWbShiftKeys(false);
        eq(-7, c.wbGM.min, "back to light range");
    }

    static void testRgbMatrixParseClampPresets() {
        eq(null, RgbMatrix.parse("1,2,3"), "too short");
        eq(null, RgbMatrix.parse("1,2,3,4,5,6,7,8,x"), "not a number");
        eq("1024,0,0,0,1024,0,0,0,1024", RgbMatrix.format(RgbMatrix.parse(" 1024,0,0,0,1024,0,0,0,1024")), "round trip");
        eq(RgbMatrix.LIMIT, RgbMatrix.clamp(new int[]{9999, 0, 0, 0, 0, 0, 0, 0, -9999})[0], "clamp high");
        for (RgbMatrix.Preset p : RgbMatrix.PRESETS) {
            for (int i = 0; i < 9; i++) ok(Math.abs(p.m[i]) <= RgbMatrix.LIMIT, p.en + " in range");
        }
        for (double s : new double[]{0, 0.7, 1, 1.25, 2}) {
            int[] m = RgbMatrix.saturation(s);
            for (int r = 0; r < 3; r++) eq(RgbMatrix.ONE, RgbMatrix.rowSum(m, r), "grey stays grey s=" + s + " row " + r);
        }
        eq(RgbMatrix.format(RgbMatrix.IDENTITY), RgbMatrix.format(RgbMatrix.saturation(1)), "s=1 is identity");
    }

    static void testSanitizeMatrixAndHardwareKeys() {
        Caps c = caps();
        c.rgbMatrix = true;
        c.extraValues.put(RgbMatrix.K_MODE, Arrays.asList("false", "true"));
        c.extraRanges.put("sharpness-gain", new Caps.Range(-7, 7));
        Recipe r = new Recipe();
        r.setExtra(RgbMatrix.K_MODE, "true");
        r.setExtra(RgbMatrix.K_MATRIX, "5000,0,0,0,1024,0,0,0,1024");
        r.setExtra("sharpness-gain", 12);
        r.setExtra("lens-correction-distotion", 3);   // body reports no range
        List<String> w = new ArrayList<String>();
        Recipe s = Recipes.sanitize(r, c, w);
        eq("2048,0,0,0,1024,0,0,0,1024", s.extra.get(RgbMatrix.K_MATRIX), "matrix clamped");
        eq("true", s.extra.get(RgbMatrix.K_MODE), "mode kept");
        eq(7, s.extraInt("sharpness-gain"), "gain clamped");
        eq(null, s.extra.get("lens-correction-distotion"), "unsupported level dropped");
        c.rgbMatrix = false;
        eq(null, Recipes.sanitize(r, c, new ArrayList<String>()).extra.get(RgbMatrix.K_MATRIX), "no matrix on this body");
        r.setExtra(RgbMatrix.K_MATRIX, "1,2");
        c.rgbMatrix = true;
        eq(null, Recipes.sanitize(r, c, new ArrayList<String>()).extra.get(RgbMatrix.K_MATRIX), "bad matrix dropped");
    }

    static void testSessionRestoresMatrixKeys() throws Exception {
        MemCam cam = new MemCam();
        cam.p.put(RgbMatrix.K_MODE, "false"); cam.p.put(RgbMatrix.K_MATRIX, "0,0,0,0,0,0,0,0,0");
        SessionGuard g = new SessionGuard(tmp("m.txt"));
        g.begin(cam);
        Map<String, String> w = new LinkedHashMap<String, String>();
        w.put(RgbMatrix.K_MODE, "true"); w.put(RgbMatrix.K_MATRIX, "1080,0,0,0,1024,0,0,0,960");
        cam.write(w);
        g.noteWrites(cam);
        eq(2, g.end(cam, false), "both restored");
        eq("false", cam.p.get(RgbMatrix.K_MODE), "mode off again");
        eq("0,0,0,0,0,0,0,0,0", cam.p.get(RgbMatrix.K_MATRIX), "matrix back");
    }

    static void testHandheldLimit() {
        eq(1.0 / 75, CameraMath.handheldLimit(50, 1.5, 0), "1/(1.5·50)");
        eq(1.0 / 300, CameraMath.handheldLimit(50, 1.5, 2), "+2 stops");
        eq(0.0, CameraMath.handheldLimit(0, 1.5, 0), "unknown focal");
        eq(CameraMath.MIN_SHUTTER_RAW[17], CameraMath.minShutterRawFor(1.0 / 75), "1/80 is the slowest not longer than 1/75");
    }

    // ---------------------------------------------------------------- SNTP offset (OM-Kamera, MIT)

    /** A server whose clock is ahead of ours by 'ahead' ms, 'oneWay' ms away, 'proc' ms to answer. */
    static byte[] sntpReply(byte[] req, long t1, long ahead, long oneWay, long proc, int stratum) {
        byte[] r = new byte[48];
        r[0] = 0x1C; r[1] = (byte) stratum;
        System.arraycopy(req, 40, r, 24, 8);                      // originate = our transmit
        pmca.superapp.core.Sntp.writeTs(r, 32, t1 + oneWay + ahead);
        pmca.superapp.core.Sntp.writeTs(r, 40, t1 + oneWay + proc + ahead);
        return r;
    }

    static void testSntpOffsetAndRoundTrip() {
        long t1 = 1796310000123L;
        byte[] req = pmca.superapp.core.Sntp.request(t1);
        eq(t1, pmca.superapp.core.Sntp.readTs(req, 40), "timestamp round trip (ms)");
        byte[] rep = sntpReply(req, t1, 93000, 40, 5, 2);
        long t4 = t1 + 40 + 5 + 40;
        pmca.superapp.core.Sntp.Result r = pmca.superapp.core.Sntp.parse(rep, t1, t4);
        ok(Math.abs(r.offsetMs - 93000) <= 1, "offset " + r.offsetMs);
        ok(Math.abs(r.rttMs - 80) <= 1, "rtt " + r.rttMs);
        byte[] other = sntpReply(req, t1, 0, 40, 5, 2);
        pmca.superapp.core.Sntp.writeTs(other, 24, t1 - 5000);   // answers an older request
        for (Object[] bad : new Object[][]{{sntpReply(req, t1, 0, 40, 5, 0), "stratum 0"}, {other, "other request"},
                {sntpReply(req, t1, 0, 3000, 5, 2), "slow"}}) {
            try {
                pmca.superapp.core.Sntp.parse((byte[]) bad[0], t1, bad[1].equals("slow") ? t1 + 6005 : t4);
                throw new AssertionError("accepted: " + bad[1]);
            } catch (IllegalArgumentException expected) {}
        }
    }

    static void testOffsetWallClockKeepsZoneAndMarksSource() {
        final pmca.superapp.core.WallTime cam = new pmca.superapp.core.WallTime(1000000L, 3 * 3600000, pmca.superapp.core.WallTime.SOURCE_CAMERA);
        pmca.superapp.core.OffsetWallClock c = new pmca.superapp.core.OffsetWallClock(new pmca.superapp.core.WallClock() {
            public pmca.superapp.core.WallTime now() { return cam; }
        });
        eq(pmca.superapp.core.WallTime.SOURCE_CAMERA, c.now().source, "uncorrected: camera");
        c.setOffset(-61000);
        eq(939000L, c.now().epochMs, "offset applied");
        eq(3 * 3600000, c.now().utcOffsetMs, "zone kept");
        eq(pmca.superapp.core.WallTime.SOURCE_NTP, c.now().source, "marked");
        ok(c.now().fromCamera(), "still a real wall time");
    }

    // ---------------------------------------------------------------- 07 G6 grey card

    /** Frame with a uniform grey card whose linear mean is (r, g, b); 8-bit sRGB like a live JPEG. */
    static int[] card(int w, int h, double r, double g, double b) {
        int[] f = new int[w * h];
        int c = 0xFF000000 | (srgb(r) << 16) | (srgb(g) << 8) | srgb(b);
        java.util.Arrays.fill(f, c);
        return f;
    }

    static int srgb(double lin) {
        double v = lin <= 0.0031308 ? 12.92 * lin : 1.055 * Math.pow(lin, 1 / 2.4) - 0.055;
        return (int) Math.max(0, Math.min(255, Math.round(v * 255)));
    }

    /** A body whose real response is 1.6× the assumed amber-blue scale and 0.6× the G-M one. */
    static int[] greyLoop(int sceneK, int sceneGm, int startK, int startGm) {
        int k = startK, gm = startGm;
        for (int round = 1; round <= 8; round++) {
            double ab = (1e6 / sceneK - 1e6 / k) / (GreyCardWb.MIRED_PER_LN * 1.6);
            double green = (gm - sceneGm) / (GreyCardWb.GM_PER_LN * 0.6);
            double y = 0.18;
            int[] f = card(64, 48, y * Math.exp(ab / 2), y * Math.exp(green), y * Math.exp(-ab / 2));
            GreyCardWb.Patch p = GreyCardWb.measure(f, 64, 48);
            ok(p.problem == null, "usable patch: " + p.problem);
            GreyCardWb.Step s = GreyCardWb.next(k, gm, p, 2500, 9900, 100, -7, 7);
            if (s.done || GreyCardWb.stuck(k, gm, s)) return new int[]{k, gm, round};
            k = s.kelvin; gm = s.gm;
        }
        return new int[]{k, gm, 99};
    }

    static void testGreyCardConvergesUnderTungstenAndShade() {
        int[] t = greyLoop(3200, 0, 5500, 0);
        ok(Math.abs(t[0] - 3200) <= 200 && t[2] <= 6, "tungsten: " + Arrays.toString(t));
        int[] s = greyLoop(7500, 2, 5500, 0);
        ok(Math.abs(s[0] - 7500) <= 400 && Math.abs(s[1] - 2) <= 1 && s[2] <= 6, "shade + green: " + Arrays.toString(s));
        int[] n = greyLoop(5500, 0, 5500, 0);
        eq(1, n[2], "already neutral: one round");
    }

    static void testGreyCardRejectsBadPatches() {
        ok(GreyCardWb.measure(card(40, 40, 1, 1, 1), 40, 40).problem != null, "clipped");
        ok(GreyCardWb.measure(card(40, 40, 0.005, 0.005, 0.005), 40, 40).problem != null, "too dark");
        ok(GreyCardWb.measure(card(40, 40, 0.4, 0.05, 0.05), 40, 40).problem != null, "red object, not grey");
        GreyCardWb.Step st = GreyCardWb.next(9900, 0, GreyCardWb.measure(card(40, 40, 0.1, 0.18, 0.3), 40, 40), 2500, 9900, 100, -7, 7);
        ok(st.kelvin == 9900, "clamped to the range");
    }

    /** In-memory stand-in for a backend. */
    static final class MemCam implements SessionGuard.Writer {
        final Map<String, String> p = new LinkedHashMap<String, String>();
        final Set<String> touched = new HashSet<String>();
        final Set<String> refuse = new HashSet<String>();
        public String flatten() { return Flat.join(p); }
        public Set<String> touchedKeys() { return touched; }
        public int write(Map<String, String> kv) {
            int n = 0;
            for (Map.Entry<String, String> e : kv.entrySet()) {
                if (refuse.contains(e.getKey())) continue;
                p.put(e.getKey(), e.getValue()); touched.add(e.getKey()); n++;
            }
            return n;
        }
    }

    static void testSessionRestoresOnlyTouchedKeys() throws Exception {
        MemCam cam = new MemCam();
        cam.p.put("contrast", "0"); cam.p.put("iso", "100"); cam.p.put("whitebalance", "auto");
        File f = tmp("backup.txt");
        SessionGuard g = new SessionGuard(f);
        g.begin(cam);
        Map<String, String> w = new LinkedHashMap<String, String>();
        w.put("contrast", "2");
        cam.write(w);
        g.noteWrites(cam);
        cam.p.put("iso", "3200"); // changed by the user on the body, not by us
        ok(f.exists(), "backup written after a write");
        eq(1, g.end(cam, false), "keys restored");
        eq("0", cam.p.get("contrast"), "our change undone");
        eq("3200", cam.p.get("iso"), "user change kept");
        ok(!f.exists(), "backup removed");
    }

    static void testSessionKeepLeavesChanges() throws Exception {
        MemCam cam = new MemCam();
        cam.p.put("contrast", "0");
        SessionGuard g = new SessionGuard(tmp("b.txt"));
        g.begin(cam);
        Map<String, String> w = new LinkedHashMap<String, String>();
        w.put("contrast", "2");
        cam.write(w);
        eq(0, g.end(cam, true), "nothing restored");
        eq("2", cam.p.get("contrast"), "kept");
    }

    static void testCrashRecovery() throws Exception {
        File f = tmp("crash.txt");
        MemCam cam = new MemCam();
        cam.p.put("contrast", "0"); cam.p.put("saturation", "0");
        SessionGuard g1 = new SessionGuard(f);
        g1.begin(cam);
        Map<String, String> w = new LinkedHashMap<String, String>();
        w.put("contrast", "3"); w.put("saturation", "-2");
        cam.write(w);
        g1.noteWrites(cam);
        // ... app dies here: end() never runs. Next start:
        MemCam after = new MemCam();
        after.p.putAll(cam.p);
        SessionGuard g2 = new SessionGuard(f);
        eq(2, g2.recoverCrashedSession(after), "recovered keys");
        eq("0", after.p.get("contrast"), "contrast back");
        eq("0", after.p.get("saturation"), "saturation back");
        ok(!f.exists(), "backup consumed");
        eq(0, new SessionGuard(f).recoverCrashedSession(after), "second recovery is a no-op");
    }

    static void testRestoreSkipsRefusedKey() throws Exception {
        MemCam cam = new MemCam();
        cam.p.put("contrast", "0"); cam.p.put("drive-mode", "single");
        SessionGuard g = new SessionGuard(tmp("r.txt"));
        g.begin(cam);
        Map<String, String> w = new LinkedHashMap<String, String>();
        w.put("contrast", "1"); w.put("drive-mode", "burst");
        cam.write(w);
        cam.refuse.add("drive-mode");
        eq(1, g.end(cam, false), "one key refused, the other restored");
        eq("0", cam.p.get("contrast"), "contrast restored");
    }

    // ---------------------------------------------------------------- ProfileStore

    static void testProfileStorePersists() throws Exception {
        File f = tmp("profiles.txt");
        ProfileStore s = new ProfileStore(f);
        Recipe r = new Recipe();
        r.colorMode = "mono"; r.contrast = 2;
        eq("Profil 1", s.nextName("Profil"), "first name");
        s.put("Profil 1", r);
        s.put("Gece\tisim", r); // tab must not break the file
        r.contrast = 0;          // store keeps a copy
        ProfileStore again = new ProfileStore(f);
        eq(2, again.size(), "two profiles");
        eq(2, again.get(0).recipe.contrast, "copy stored");
        eq("Gece isim", again.get(1).name, "tab cleaned");
        again.put("Profil 1", new Recipe());
        eq(2, new ProfileStore(f).size(), "same name replaces");
        again.remove(0);
        eq(1, new ProfileStore(f).size(), "removed");
    }

    // ---------------------------------------------------------------- Sequencer with a fake clock

    static final class FakeClock implements Sequencer.Clock {
        long t;
        final PriorityQueue<long[]> q = new PriorityQueue<long[]>(11, new java.util.Comparator<long[]>() {
            public int compare(long[] a, long[] b) { return a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]); }
        });
        final Map<Long, Runnable> tasks = new LinkedHashMap<Long, Runnable>();
        final Map<Runnable, Long> ids = new LinkedHashMap<Runnable, Long>();
        long seq;
        public long now() { return t; }
        public void post(Runnable r, long d) {
            long id = seq++;
            q.add(new long[]{t + Math.max(0, d), id});
            tasks.put(id, r);
            ids.put(r, id);
        }
        public void cancel(Runnable r) { Long id = ids.remove(r); if (id != null) tasks.remove(id); }
        /** Runs everything due up to (and including) until. */
        void runUntil(long until) {
            while (!q.isEmpty() && q.peek()[0] <= until) {
                long[] e = q.poll();
                Runnable r = tasks.remove(e[1]);
                if (r == null) continue;
                t = e[0];
                r.run();
            }
            t = until;
        }
    }

    static final class Rec implements Sequencer.Listener {
        final List<String> log = new ArrayList<String>();
        Boolean ok; String msg;
        public void onProgress(int i, int total, String label) { log.add(i + "/" + total + ":" + label); }
        public void onFinished(boolean ok, String message) { this.ok = ok; this.msg = message; }
    }

    /** Interval-like program: shoot at absolute times 0, 1000, 2000 (shot takes 300 ms). */
    static void testIntervalTimingHasNoDrift() {
        final FakeClock clk = new FakeClock();
        final List<Long> shots = new ArrayList<Long>();
        final boolean[] cleaned = {false};
        Sequencer s = new Sequencer(clk);
        Rec rec = new Rec();
        s.start(new Sequencer.Program() {
            public Sequencer.Step next(int i) {
                if (i >= 6) return null;
                int k = i / 2;
                if (i % 2 == 0) return Sequencer.until("bekle", k * 1000L);
                return new Sequencer.SimpleStep("çek") {
                    public void run(final Sequencer.Ctx ctx) {
                        shots.add(ctx.now());
                        ctx.after(300, new Runnable() { public void run() { ctx.done(); } });
                    }
                };
            }
            public int total() { return 6; }
            public void cleanup() { cleaned[0] = true; }
        }, rec);
        clk.runUntil(10000);
        eq(Arrays.asList(0L, 1000L, 2000L), shots, "shot times");
        eq(Boolean.TRUE, rec.ok, "finished ok");
        ok(cleaned[0], "cleanup ran");
        ok(!s.isRunning(), "stopped");
    }

    static void testRetryThenSuccess() {
        FakeClock clk = new FakeClock();
        final int[] attempts = {0};
        Sequencer s = new Sequencer(clk).retries(2, 100);
        Rec rec = new Rec();
        s.start(new Sequencer.Program() {
            public Sequencer.Step next(int i) {
                if (i > 0) return null;
                return new Sequencer.SimpleStep("çek") {
                    public void run(Sequencer.Ctx ctx) {
                        if (++attempts[0] < 3) throw new RuntimeException("takePicture() failed");
                        ctx.done();
                    }
                };
            }
            public int total() { return 1; }
            public void cleanup() {}
        }, rec);
        clk.runUntil(5000);
        eq(3, attempts[0], "two retries");
        eq(Boolean.TRUE, rec.ok, "ok after retries");
    }

    static void testGivesUpAfterRetriesAndTimeout() {
        FakeClock clk = new FakeClock();
        final int[] attempts = {0};
        Sequencer s = new Sequencer(clk).retries(1, 100).stepTimeout(500);
        Rec rec = new Rec();
        s.start(new Sequencer.Program() {
            public Sequencer.Step next(int i) {
                return new Sequencer.SimpleStep("çek") {
                    public void run(Sequencer.Ctx ctx) { attempts[0]++; /* never calls back */ }
                };
            }
            public int total() { return -1; }
            public void cleanup() {}
        }, rec);
        clk.runUntil(10000);
        eq(2, attempts[0], "attempts");
        eq(Boolean.FALSE, rec.ok, "failed");
        ok(rec.msg.contains("zaman aşımı"), rec.msg);
    }

    static void testStopCancelsStepAndIgnoresLateCallback() {
        FakeClock clk = new FakeClock();
        final boolean[] cancelled = {false}, cleaned = {false};
        final Sequencer.Ctx[] held = {null};
        final int[] ran = {0};
        Sequencer s = new Sequencer(clk);
        Rec rec = new Rec();
        s.start(new Sequencer.Program() {
            public Sequencer.Step next(int i) {
                return new Sequencer.Step() {
                    public String label() { return "bulb"; }
                    public void run(Sequencer.Ctx ctx) { ran[0]++; held[0] = ctx; }
                    public void cancel() { cancelled[0] = true; }
                };
            }
            public int total() { return -1; }
            public void cleanup() { cleaned[0] = true; }
        }, rec);
        clk.runUntil(100);
        s.stop();
        held[0].done(); // late callback from the camera
        clk.runUntil(5000);
        ok(cancelled[0] && cleaned[0], "cancel + cleanup");
        eq(1, ran[0], "no further steps after stop");
        eq(Boolean.FALSE, rec.ok, "reported as stopped");
    }

    // ---------------------------------------------------------------- CameraMath / Menu

    static void testBracketOffsets() {
        eq("[0, -1, 1, -2, 2]", Arrays.toString(CameraMath.bracketOffsets(5)), "order");
        eq("[0]", Arrays.toString(CameraMath.bracketOffsets(1)), "single");
    }

    static void testShutterFormatting() {
        eq("1/60", CameraMath.formatShutter(new int[]{1, 60}), "fast");
        eq("2\"", CameraMath.formatShutter(new int[]{2, 1}), "slow");
        eq("BULB", CameraMath.formatShutter(new int[]{65535, 1}), "bulb");
        eq(18, CameraMath.shutterIndex(new int[]{1, 60}), "index");
        eq(500L, CameraMath.shutterMs(new int[]{1, 2}), "ms");
        eq("01:05", CameraMath.formatDuration(65000), "duration");
    }

    static void testMenuSkipsDisabledAndWraps() {
        Menu.Page p = new Menu.Page("t");
        p.add(new Menu.ActionItem("a", null, new Runnable() { public void run() {} }));
        p.add(new Menu.InfoItem("info", "x"));
        p.add(new Menu.ActionItem("b", null, new Runnable() { public void run() {} }));
        p.move(1);
        eq(2, p.cursor, "skips info line");
        p.move(1);
        eq(0, p.cursor, "wraps");
        p.move(-1);
        eq(2, p.cursor, "wraps backwards");
    }

    static void testIntItemClamps() {
        final int[] v = {2};
        Menu.IntItem it = new Menu.IntItem("x", -3, 3, 1, null,
                new Menu.IntGetter() { public int get() { return v[0]; } },
                new Menu.IntSetter() { public void set(int n) { v[0] = n; } });
        ok(it.adjust(1), "up");
        ok(!it.adjust(1), "at max");
        eq(3, v[0], "max");
        eq("+3", it.value(), "signed display");
    }

    // ---------------------------------------------------------------- P0 (06 §1)

    static void testLanguageSwitch() {
        try {
            pmca.superapp.core.Lang.set("xx");
            ok(!pmca.superapp.core.Lang.isTurkish(), "unknown code falls back to English");
            pmca.superapp.core.Lang.set(pmca.superapp.core.Lang.EN);
            pmca.superapp.ui.Strings.apply();
            eq("Start", pmca.superapp.ui.Strings.START, "English start");
            eq("Off", pmca.superapp.core.LiveAnalysis.zebraLabel(0), "English zebra off");
            eq("90 %", pmca.superapp.core.LiveAnalysis.zebraLabel(3), "English zebra level");
            eq("High", pmca.superapp.core.LiveAnalysis.peakLabel(3), "English peaking");
            eq("Colour depth: Red", pmca.superapp.core.RecipeExtras.ALL[2].label(), "English depth label");
            eq("Red", pmca.superapp.core.RecipeExtras.ALL[2].shortLabel(), "English short label");
            pmca.superapp.core.Lang.set(pmca.superapp.core.Lang.TR);
            pmca.superapp.ui.Strings.apply();
            eq("Başlat", pmca.superapp.ui.Strings.START, "Turkish start");
            eq("Renk derinliği: Kırmızı", pmca.superapp.core.RecipeExtras.ALL[2].label(), "Turkish depth label");
            eq("tr", pmca.superapp.core.Lang.code(), "code");
        } finally {
            pmca.superapp.core.Lang.set(pmca.superapp.core.Lang.TR);
            pmca.superapp.ui.Strings.apply();
        }
    }

    static void testBodyQuirks() {
        ok(BodyQuirks.isGen1("ILCE-6000", 10), "a6000 by name");
        ok(BodyQuirks.isGen1("", 10), "a6000 by API 10 when the name is missing");
        ok(!BodyQuirks.isGen1("ILCE-6500", 16), "a6500");
        ok(!BodyQuirks.focusShiftAllowed("ILCE-6000", 10, true), "a6000 blocked even if it reports support");
        ok(BodyQuirks.focusShiftAllowed("ILCE-6500", 16, true), "a6500 allowed");
        ok(!BodyQuirks.focusShiftAllowed("ILCE-6500", 16, false), "body says no");
        ok(BodyQuirks.rawOnlyRisk("ILCE-6000", 10, "raw"), "a6000 RAW only");
        ok(!BodyQuirks.rawOnlyRisk("ILCE-6000", 10, "rawjpeg"), "RAW+JPEG fine");
        ok(!BodyQuirks.rawOnlyRisk("ILCE-6000", 10, null), "key absent");
        ok(!BodyQuirks.rawOnlyRisk("ILCE-6500", 16, "raw"), "a6500 not affected");
    }

    static void testSensorTable() {
        eq(23.5, SensorTable.widthMm("ILCE-6000"), "a6000 APS-C");
        eq(23.5, SensorTable.widthMm("ILCE-6500"), "a6500 APS-C");
        eq(35.8, SensorTable.widthMm("ILCE-7"), "a7 full frame");
        eq(35.9, SensorTable.widthMm("ILCE-7RM2"), "a7R II: exact match, not ILCE-7");
        eq(35.6, SensorTable.widthMm("ILCE-7SM2"), "a7S II");
        eq(13.2, SensorTable.widthMm("DSC-RX100M4"), "RX100 IV 1-inch");
        eq(6.17, SensorTable.widthMm("DSC-HX90V"), "HX90V 1/2.3-inch");
        eq(35.8, SensorTable.widthMm("  ilce-7m2 "), "trimmed, case-insensitive");
        ok(SensorTable.known("NEX-6"), "NEX-6 known");
        ok(!SensorTable.known("ILCE-6400"), "a6400 has no PMCA, not in the table");
        ok(!SensorTable.known("ILCE-7X"), "no prefix match");
        eq(SensorTable.APSC_WIDTH_MM, SensorTable.widthMm("ILCE-6400"), "unknown -> APS-C");
        eq(SensorTable.APSC_WIDTH_MM, SensorTable.widthMm(""), "empty -> APS-C");
        eq(SensorTable.APSC_WIDTH_MM, SensorTable.widthMm(null), "null -> APS-C");
        eq(28, SensorTable.size(), "every PMCA body in docs/BODIES.md");

        Caps c = new Caps();
        eq(3.9, c.pixelPitchUm(), "APS-C default stays 3.9");
        c.sensorWidthMm = SensorTable.widthMm("ILCE-7");
        c.pictureWidthPx = 6000;
        ok(Math.abs(c.pixelPitchUm() - 5.9667) < 0.001, "a7 24 MP pitch ~5.97: " + c.pixelPitchUm());
        c.sensorWidthMm = SensorTable.widthMm("DSC-RX100M4");
        c.pictureWidthPx = 5472;
        ok(Math.abs(c.pixelPitchUm() - 2.4123) < 0.001, "RX100 IV 20 MP pitch ~2.41: " + c.pixelPitchUm());
        c.pictureWidthPx = 0;
        ok(Math.abs(c.pixelPitchUm() - 3.9 * 13.2 / 23.5) < 1e-9, "no width: default scaled to the sensor");
        // NPF on full frame allows a longer exposure than the APS-C default at the same focal length.
        double ff = CameraMath.npf(16, 2.8, SensorTable.widthMm("ILCE-7") * 1000.0 / 6000);
        double apsc = CameraMath.npf(16, 2.8, 3.9);
        ok(ff > apsc, "NPF longer on larger pixels: " + ff + " > " + apsc);
    }

    static void testBodyList() {
        eq("a6000, a6500", BodyList.names(BodyList.Status.TARGET), "targets");
        eq(26, BodyList.withStatus(BodyList.Status.UNTESTED).size(), "untested bodies");
        eq("a7 II", BodyList.find(" ilce-7m2 ").name, "find trims and upper-cases");
        ok(BodyList.find("ILCE-6400") == null, "no PMCA, not listed");
        ok(BodyList.find(null) == null, "null");
        eq("ILCE-6500 = a6500, target, sensor 23.5 mm", BodyList.describe("ILCE-6500"), "describe target");
        eq("DSC-RX100M4 = RX100 IV, untested, sensor 13.2 mm", BodyList.describe("DSC-RX100M4"), "describe untested");
        ok(BodyList.describe("ILCE-7M3").startsWith("unknown model \"ILCE-7M3\""), "describe unknown");
        eq(23.2, SensorTable.widthMm("ILCE-5000"), "a5000 is 23.2 mm (Sony spec)");
        Set<String> models = new HashSet<String>();
        for (BodyList.Body b : BodyList.all()) {
            ok(models.add(b.model), "model listed once: " + b.model);
            eq(b.model, b.model.trim().toUpperCase(java.util.Locale.ROOT), "model stored normalised: " + b.model);
        }
        // Turkish default locale: "i".toUpperCase() is "İ"; lookups must not depend on it.
        java.util.Locale was = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(new java.util.Locale("tr", "TR"));
            ok(BodyList.find("ilce-7m2") != null, "lower-case model found under tr locale");
            eq(35.8, SensorTable.widthMm("ilce-7m2"), "sensor under tr locale");
        } finally {
            java.util.Locale.setDefault(was);
        }
        // docs/BODIES.md table: exactly these models with the same sensor widths (run.sh passes the path).
        String md = System.getProperty("bodies.md");
        if (md == null) {
            System.out.println("       (docs/BODIES.md check skipped: no -Dbodies.md)");
            return;
        }
        Map<String, Double> doc = bodiesTable(md);
        Map<String, Double> app = new LinkedHashMap<String, Double>();
        for (BodyList.Body b : BodyList.all()) app.put(b.model, b.sensorMm);
        eq(new java.util.TreeSet<String>(app.keySet()), new java.util.TreeSet<String>(doc.keySet()), "BODIES.md models = BodyList models");
        for (Map.Entry<String, Double> e : app.entrySet()) eq(e.getValue(), doc.get(e.getKey()), "BODIES.md sensor of " + e.getKey());
    }

    /**
     * Model name → sensor width from the "## 1. Bodies" table of docs/BODIES.md. Columns: Body, Model
     * name, Sensor, …; "DSC-HX60(V)" stands for DSC-HX60 and DSC-HX60V.
     */
    static Map<String, Double> bodiesTable(String path) {
        List<String> lines;
        try {
            lines = java.nio.file.Files.readAllLines(new File(path).toPath(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new AssertionError("cannot read " + path + ": " + e);
        }
        Map<String, Double> out = new LinkedHashMap<String, Double>();
        boolean in = false;
        for (String l : lines) {
            if (l.startsWith("## ")) in = l.startsWith("## 1. Bodies");
            if (!in || !l.startsWith("|")) continue;
            String[] c = l.split("\\|");
            if (c.length < 4) continue;
            String model = c[2].trim(), sensor = c[3].trim();
            if (!model.matches("(ILCE|NEX|DSC)-[A-Z0-9]+(\\(V\\))?")) continue;
            double w = Double.parseDouble(sensor.split(" ")[0]);
            if (model.endsWith("(V)")) {
                String base = model.substring(0, model.length() - 3);
                ok(out.put(base, w) == null, "listed once: " + base);
                ok(out.put(base + "V", w) == null, "listed once: " + base + "V");
            } else {
                ok(out.put(model, w) == null, "listed once: " + model);
            }
        }
        return out;
    }

    static void testMenuBrowseAllScrollsInfoPages() {
        Menu.Page info = new Menu.Page("info");
        Menu.Page plain = new Menu.Page("plain");
        info.browseAll = true;
        for (int i = 0; i < 26; i++) {
            info.add(new Menu.InfoItem("row " + i, "x"));
            plain.add(new Menu.InfoItem("row " + i, "x"));
        }
        for (int i = 0; i < 25; i++) { info.move(1); plain.move(1); }
        eq(25, info.cursor, "info page reaches the last row");
        eq(0, plain.cursor, "ordinary page still skips disabled rows");
        info.move(1);
        eq(0, info.cursor, "wraps");
        info.move(-1);
        eq(25, info.cursor, "wraps back");
        info.clampCursor();
        eq(25, info.cursor, "clamp keeps a disabled row on an info page");
    }

    static Map<String, Integer> a6500Keys() {
        Map<String, Integer> k = new LinkedHashMap<String, Integer>();
        String[] names = {"ISV_KEY_UP", "ISV_KEY_DOWN", "ISV_KEY_LEFT", "ISV_KEY_RIGHT", "ISV_KEY_ENTER", "ISV_KEY_MENU",
                "ISV_KEY_DELETE", "ISV_DIAL_KURU_CLOCKWISE", "ISV_DIAL_KURU_COUNTERCW", "ISV_KEY_S1_1", "ISV_KEY_S2",
                "ISV_KEY_CUSTOM1", "ISV_KEY_CUSTOM2", "ISV_KEY_CUSTOM3", "ISV_KEY_FN", "ISV_KEY_DISP", "ISV_KEY_ISO"};
        for (int i = 0; i < names.length; i++) k.put(names[i], 500 + i);
        return k;
    }

    static void testKeyMapFollowsBody() {
        KeyMap full = KeyMap.forConstants(a6500Keys());
        ok(full.has(KeyMap.Action.C1) && full.has(KeyMap.Action.C2) && full.has(KeyMap.Action.DISP), "a6500-like keys");
        eq("Izgara (C1)", full.withKey("Izgara", KeyMap.Action.C1), "label keeps the key");
        ok(full.liveHint().contains("C1") && full.liveHint().contains("C2") && full.liveHint().contains("DISP"), "full hint");

        Map<String, Integer> fewer = a6500Keys();   // a5000/a5100-like: no C1, C2, C3, Fn
        fewer.remove("ISV_KEY_CUSTOM1"); fewer.remove("ISV_KEY_CUSTOM2"); fewer.remove("ISV_KEY_CUSTOM3"); fewer.remove("ISV_KEY_FN");
        KeyMap k = KeyMap.forConstants(fewer);
        ok(!k.has(KeyMap.Action.C1) && !k.has(KeyMap.Action.FN), "missing keys reported");
        ok(k.has(KeyMap.Action.DISP) && k.has(KeyMap.Action.MENU), "present keys kept");
        eq("Izgara", k.withKey("Izgara", KeyMap.Action.C1), "no key name for an absent key");
        ok(!k.liveHint().contains("C1") && !k.liveHint().contains("C2"), "hint without C1/C2: " + k.liveHint());
        ok(k.liveHint().contains("MENU") && k.liveHint().contains("DISP"), "hint keeps MENU and DISP");
        List<String> table = k.keyTable();
        ok(table.contains("ISV_KEY_CUSTOM1 absent"), "dump lists absent keys: " + table);
        ok(table.contains("ISV_KEY_DISP=" + fewer.get("ISV_KEY_DISP") + " DISP"), "dump lists code and action");

        KeyMap kb = new KeyMap(false);
        ok(kb.has(KeyMap.Action.C1), "keyboard map has C1 (key 1)");
        ok(kb.keyTable().isEmpty(), "no ScalarInput table off a body");

        KeyMap noScalar = KeyMap.forConstants(new LinkedHashMap<String, Integer>());
        ok(noScalar.has(KeyMap.Action.C1), "Sony runtime without ScalarInput falls back to the keyboard map");
    }

    static void testUnknownKeyLog() {
        KeyMap k = new KeyMap(false);
        eq("yok", k.unknownSummary(), "empty");
        k.noteUnknown(1080, 0);
        k.noteUnknown(1080, 0);
        k.noteUnknown(1099, 0);
        eq("scan=1080 code=0 ×2; scan=1099 code=0 ×1", k.unknownSummary(), "counted in order");
        for (int i = 0; i < 40; i++) k.noteUnknown(2000 + i, 0);
        int n = k.unknownSummary().split("; ").length;
        eq(16, n, "bounded");
        k.noteUnknown(1080, 0);
        ok(k.unknownSummary().startsWith("scan=1080 code=0 ×3"), "known code still counted when full");
    }

    // ---------------------------------------------------------------- 0.5.0: film shelf + roll core (prd/09 §8)

    static void testFilmMetaRoundTrip() {
        FilmMeta m = FilmMeta.of(FilmMeta.NEG, 400, 36, "warm", "skin;tone", "warm");
        eq("{film.kind=neg, film.iso=400, film.frames=36, film.tags=warm,skin tone}", m.toMap().toString(), "map, duplicate tag dropped, ; cleaned");
        eq(m, FilmMeta.from(Flat.split("contrast=1" + m.serialize())), "round trip");
        eq("c41", m.processOrDefault(), "negative process");
        eq(FilmMeta.EMPTY, FilmMeta.from(Flat.split("contrast=1;film.kind=nonsense")), "unknown kind = empty");
        eq(FilmMeta.MINE, FilmMeta.EMPTY.shelf(), "no kind = mine");
        eq("", FilmMeta.EMPTY.serialize(), "empty writes nothing");
    }

    static void testProfileStoreMetaColumn() throws Exception {
        File f = tmp("profiles-meta.txt");
        ProfileStore s = new ProfileStore(f);
        Recipe r = new Recipe();
        r.colorMode = "standard"; r.contrast = -1; r.pictureEffect = "off";
        s.put("Portra-ish", r, FilmMeta.of(FilmMeta.NEG, 400, 36, "warm"));
        s.put("Plain", r);
        String text = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        ok(text.contains("Portra-ish\tcolor-mode=standard;contrast=-1;picture-effect=off;film.kind=neg;film.iso=400;film.frames=36;film.tags=warm\n"), "meta after the recipe: " + text);
        ok(text.contains("Plain\tcolor-mode=standard;contrast=-1;picture-effect=off\n"), "no meta, no keys");
        // What 0.4.0 does with such a line: Recipe.parse on the whole column. The film keys must not leak in.
        eq(r, Recipe.parse("color-mode=standard;contrast=-1;picture-effect=off;film.kind=neg;film.iso=400;film.tags=warm"), "old reader sees the same recipe");
        ProfileStore again = new ProfileStore(f);
        eq(400, again.get(0).meta.iso, "meta read back");
        eq(r, again.get(0).recipe, "recipe read back");
        again.put("Portra-ish", new Recipe());
        eq(FilmMeta.NEG, new ProfileStore(f).get(0).meta.kind, "updating the recipe keeps the meta");
        eq(FilmMeta.EMPTY, again.get(1).meta, "plain profile has no meta");
        eq(1, again.indexOf("Plain"), "indexOf");
    }

    static void testProfileStoreOldFileUnchanged() throws Exception {
        File f = tmp("profiles-old.txt");
        java.nio.file.Files.write(f.toPath(), ("# pmca.superapp profiles: name<TAB>wire-key=value;...\nGece\tcolor-mode=mono;contrast=2\nBoş\t\n").getBytes("UTF-8"));
        ProfileStore s = new ProfileStore(f);
        eq(2, s.size(), "both lines");
        eq(2, s.get(0).recipe.contrast, "recipe");
        eq(FilmMeta.EMPTY, s.get(0).meta, "no meta");
        ok(s.get(1).recipe.isEmpty(), "empty recipe line kept");
    }

    static void testStarterShelves() {
        List<ProfileStore.Profile> st = Recipes.starters();
        List<String> shelves = FilmMeta.shelves(st, null);
        eq(Arrays.asList(FilmMeta.NEG, FilmMeta.SLIDE, FilmMeta.BW, FilmMeta.INSTANT, FilmMeta.MINE), shelves, "no recent shelf without history");
        for (int i : FilmMeta.shelf(st, FilmMeta.NEG, null)) ok(st.get(i).meta.iso > 0, st.get(i).name + " has a box ISO");
        eq(3, FilmMeta.shelf(st, FilmMeta.INSTANT, null).size(), "three instant films");
        List<String> recent = FilmMeta.recentAdd(null, st.get(3).name, 5);
        recent = FilmMeta.recentAdd(recent, st.get(0).name, 5);
        eq(FilmMeta.RECENT, FilmMeta.shelves(st, recent).get(0), "recent shelf first");
        eq(Arrays.asList(0, 3), FilmMeta.shelf(st, FilmMeta.RECENT, recent), "newest first");
    }

    static void testRecentList() {
        List<String> r = FilmMeta.recentAdd(null, "A", 2);
        r = FilmMeta.recentAdd(r, "B", 2);
        r = FilmMeta.recentAdd(r, "A", 2);
        eq(Arrays.asList("A", "B"), r, "A moves to the front, no duplicate");
        r = FilmMeta.recentAdd(r, "C", 2);
        eq(Arrays.asList("C", "A"), r, "capped");
        eq(r, FilmMeta.recentSplit(FilmMeta.recentJoin(r)), "prefs round trip");
        List<ProfileStore.Profile> ps = new ArrayList<ProfileStore.Profile>();
        ps.add(new ProfileStore.Profile("A", new Recipe()));
        eq(Arrays.asList("A"), FilmMeta.recentPrune(r, ps), "deleted profile dropped");
    }

    static void testRollCounting() {
        Roll r = new Roll("R0001", "Portre filmi", 3, "2026-12-08T14:02");
        eq(Roll.COUNTED, r.onFrame(), "1");
        eq("1 / 3", r.counter(), "counter");
        eq(Roll.COUNTED, r.onFrame(), "2");
        eq(Roll.LAST, r.onFrame(), "3 is the last");
        ok(r.full(), "full");
        eq(Roll.OVER, r.onFrame(), "4th not counted");
        eq(3, r.shot, "still 3");
        eq(Roll.DONE, r.endedHow(), "done");
        Roll u = new Roll("R0002", "x", Roll.UNLIMITED, "");
        eq(Roll.COUNTED, u.onFrames(40), "unlimited never ends");
        eq("40", u.counter(), "unlimited counter");
        eq(-1, u.framesLeft(), "no frames left on unlimited");
        eq(Roll.EARLY, u.endedHow(), "user ended unlimited = early");
    }

    static void testRollPushAndIds() {
        Roll r = new Roll("R0009", "x", 36, "");
        r.setPush(1);
        eq(800, r.isoFor(400), "push +1");
        r.setPush(-2);
        eq(100, r.isoFor(400), "pull -2");
        r.setPush(5);
        eq(2, r.push, "clamped");
        eq(0, r.isoFor(0), "unknown ISO stays unknown");
        eq("R0001", Roll.nextId(null), "first id");
        eq("R0010", Roll.nextId("R0009"), "next id");
        eq("R0001", Roll.nextId("junk"), "bad id");
        eq(12, Roll.nextLength(Roll.UNLIMITED, 1), "unlimited → 12");
        eq(Roll.UNLIMITED, Roll.nextLength(36, 1), "36 wraps to unlimited");
        eq(36, Roll.nextLength(Roll.UNLIMITED, -1), "back");
    }

    static void testRollFileRoundTrip() {
        Roll r = new Roll("R0012", "Film; name=odd %", 36, "2026-12-08T14:02");
        r.onFrames(12); r.setPush(1); r.blind = true; r.viewed = 2; r.edited = true;
        r.rec0 = 4711; r.firstFile = "100MSDCF/DSC01234"; r.lastFile = "100MSDCF/DSC01245";
        String line = r.toLine();
        ok(line.startsWith("id=R0012;film=Film%3B name%3Dodd %25;frames=36;shot=12;push=1;blind=1;lock=0;viewed=2;edited=1;start=2026-12-08T14:02"), line);
        Roll b = Roll.parse(line);
        eq(r.toLine(), b.toLine(), "round trip");
        eq("Film; name=odd %", b.film, "escaped name");
        eq(null, Roll.parse(""), "empty file = no roll");
        eq(null, Roll.parse("film=x"), "no id = no roll");
        eq(12, Roll.parse("id=R1;shot=12;frames=abc").shot, "damaged number ignored");
    }

    static void testRollCsvRow() {
        Roll r = new Roll("R0012", "Portrait, warm", 36, "2026-12-08T14:02");
        r.onFrames(30); r.setPush(1); r.firstFile = "100MSDCF/DSC01234"; r.lastFile = "100MSDCF/DSC01263";
        eq("R0012,\"Portrait, warm\",1,800,36,30,2026-12-08T14:02,2026-12-08T15:10,100MSDCF/DSC01234,100MSDCF/DSC01263,early,0,0",
                r.csvRow("2026-12-08T15:10", r.endedHow(), 400), "row");
        eq(13, Roll.CSV_HEADER.split(",").length, "13 columns");
        eq(13, r.csvRow("e", Roll.DROPPED, 0).split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)").length, "row has 13 columns");
    }

    static void testCardIndexCursorAndRange() {
        List<CardIndex.Entry> card = new ArrayList<CardIndex.Entry>();
        card.add(new CardIndex.Entry(100, 9998, 10, true, true, "/mnt/sdcard/DCIM/100MSDCF/DSC09998.JPG"));
        card.add(new CardIndex.Entry(100, 9999, 11, true, true, "/mnt/sdcard/DCIM/100MSDCF/DSC09999.JPG"));
        long cursor = CardIndex.cursor(card);
        eq(11L, cursor, "cursor");
        card.add(new CardIndex.Entry(101, 1, 13, true, false, null));            // folder rolled over
        card.add(new CardIndex.Entry(101, 2, 12, false, true, "/x/DCIM/101ABCDE/ABC00002.ARW")); // listed out of order
        List<CardIndex.Entry> fresh = CardIndex.newSince(card, cursor);
        eq(2, fresh.size(), "two new shots");
        eq(12L, fresh.get(0).recOrder, "oldest first");
        eq("101ABCDE/ABC00002", CardIndex.first(fresh).dcfName(), "first from path, custom prefix kept");
        eq("101MSDCF/DSC00001", CardIndex.last(fresh).dcfName(), "last from DCF numbers");
        eq("100MSDCF/DSC09999", card.get(1).dcfName(), "path name");
        eq(-1L, CardIndex.cursor(new ArrayList<CardIndex.Entry>()), "empty card");
        eq(null, CardIndex.first(new ArrayList<CardIndex.Entry>()), "no first");
    }

    static void testCardIndexPairs() {
        List<CardIndex.Entry> l = new ArrayList<CardIndex.Entry>();
        l.add(new CardIndex.Entry(100, 1, 1, true, true, null));
        l.add(new CardIndex.Entry(100, 2, 2, true, true, null));
        l.add(new CardIndex.Entry(100, 3, 3, false, true, null));
        l.add(new CardIndex.Entry(100, 4, 4, true, false, null));
        CardIndex.Pairs p = CardIndex.pairs(l);
        eq(2, p.both, "pairs");
        eq(1, p.rawOnly, "raw only");
        eq(1, p.jpegOnly, "jpeg only");
        eq(3, p.noJpeg.get(0).file, "which has no JPEG");
        eq(4, p.noRaw.get(0).file, "which has no RAW");
    }

    static void testFormatCheck() {
        eq(0, FormatCheck.check("ILCE-6500", 16, null, FormatCheck.ROLL | FormatCheck.RECIPE).size(), "unknown quality: quiet");
        eq(0, FormatCheck.check("ILCE-6500", 16, "jpeg", FormatCheck.ROLL | FormatCheck.RECIPE).size(), "JPEG: fine");
        List<String> raw = FormatCheck.check("ILCE-6000", 10, "raw", FormatCheck.ROLL | FormatCheck.APP_SHUTTER);
        eq(3, raw.size(), "a6000 RAW only: shutter risk, no look, no contact sheet");
        ok(raw.get(0).contains("yeniden başlatabilir"), "risk first: " + raw.get(0));
        eq(2, FormatCheck.check("ILCE-6500", 16, "raw", FormatCheck.ROLL | FormatCheck.APP_SHUTTER).size(), "a6500: no shutter risk");
        eq(1, FormatCheck.check("ILCE-6500", 16, "rawjpeg", FormatCheck.RECIPE).size(), "RAW+JPEG note");
        ok(FormatCheck.hasJpeg("rawjpeg") && FormatCheck.hasRaw("rawjpeg") && !FormatCheck.hasRaw("jpeg"), "flags");
    }

    static void testMeterNeedle() {
        MeterNeedle n = new MeterNeedle(0.5f);
        eq(0f, n.target(0), "centre");
        eq(MeterNeedle.MAX_DEG, n.target(6), "+2 EV full right");
        eq(-MeterNeedle.MAX_DEG, n.target(-99), "clamped");
        ok(MeterNeedle.offScale(7) && !MeterNeedle.offScale(6), "off scale");
        eq(30f, n.update(3), "first reading taken as is");
        eq(15f, n.update(0), "then half way");
        n.invert(true);
        eq(-MeterNeedle.MAX_DEG, n.target(6), "inverted");
        eq("+1.3", MeterNeedle.evText(4), "ev text");
        eq("−0.7", MeterNeedle.evText(-2), "negative");
        eq("0.0", MeterNeedle.evText(0), "zero");
    }

    // ---------------------------------------------------------------- 0.6 core (prd/10 D-2…D-5)

    static void testElZoneStops() {
        eq(0, LiveAnalysis.elStop(118), "sRGB 18 % grey is stop 0");
        eq(-1, LiveAnalysis.elStop(86), "about one stop under");
        eq(1, LiveAnalysis.elStop(160), "about one stop over");
        eq(-6, LiveAnalysis.elStop(0), "black floors at -6");
        eq(99, LiveAnalysis.elStop(252), "clipped");
        eq(LiveAnalysis.EL_CLIPPED, LiveAnalysis.elZone(255), "clipped colour");
        int prev = -99;
        for (int y = 0; y < 250; y++) { int st = LiveAnalysis.elStop(y); ok(st >= prev, "monotonic at " + y); prev = st; }
        LiveAnalysis.Settings s = LiveAnalysis.Settings.of(0, 0, 0, LiveAnalysis.MAP_EL_ZONE);
        ok(s.elZone && !s.falseColor && s.any(), "EL Zone setting");
        int[] px = {0xFF767676}, luma = new int[1], out = new int[1];
        LiveAnalysis.analyse(px, luma, out, 1, 1, s);
        eq(LiveAnalysis.elZone(0x76), out[0], "analyse uses the EL map");
        eq("EL Zone", LiveAnalysis.mapLabel(LiveAnalysis.MAP_EL_ZONE), "label");
    }

    static void testFrameNotes() {
        eq(FrameNotes.KEEP, FrameNotes.next(null), "first press");
        eq(FrameNotes.OK, FrameNotes.next(FrameNotes.KEEP), "cycle");
        eq(FrameNotes.CLEAR, FrameNotes.next(FrameNotes.NG), "back to none");
        List<String> lines = new ArrayList<String>();
        lines.add(FrameNotes.CSV_HEADER);
        lines.add(FrameNotes.row("R0001", 3, "100MSDCF/DSC00003", FrameNotes.KEEP, "2026-12-08T14:05"));
        lines.add(FrameNotes.row("R0001", 4, "", FrameNotes.NG, "t"));
        lines.add(FrameNotes.row("R0002", 3, "", FrameNotes.OK, "t"));
        lines.add(FrameNotes.row("R0001", 3, "", FrameNotes.OK, "t"));    // newer mark wins
        lines.add(FrameNotes.row("R0001", 4, "", FrameNotes.CLEAR, "t")); // cleared
        lines.add("R0001,x,,keep,t");                                     // damaged row
        Map<Integer, String> m = FrameNotes.marks(lines, "R0001");
        eq("{3=ok}", m.toString(), "marks");
        eq(FrameNotes.KEEP, FrameNotes.marks(java.util.Collections.singletonList("\"R,1\",1,,keep,t"), "R,1").get(1), "quoted roll id");
    }

    /** docs/specs/fixtures/card (app/tools/mkcard.py): the open roll and the frame marks read as expected.json says. */
    static void testSpecFixture() throws Exception {
        String dir = System.getProperty("specs.dir");
        if (dir == null) {
            System.out.println("       (docs/specs fixture check skipped: no -Dspecs.dir)");
            return;
        }
        java.nio.file.Path card = java.nio.file.Paths.get(dir, "fixtures", "card", "DARKROOM");
        java.nio.charset.Charset utf8 = java.nio.charset.Charset.forName("UTF-8");
        Roll open = Roll.parse(java.nio.file.Files.readAllLines(card.resolve("ROLL.TXT"), utf8).get(0));
        eq("R0003", open.id, "open roll id");
        eq("Mono 400; pushed=1", open.film, "escaped film name");
        eq(24, open.frames, "frames");
        eq(1, open.shot, "shot");
        ok(open.blind && !open.lock, "blind, not locked");
        eq(9L, open.rec0, "rec0");
        eq("101MSDCF/DSC00004", open.firstFile, "first");
        eq(open.toLine(), java.nio.file.Files.readAllLines(card.resolve("ROLL.TXT"), utf8).get(0), "ROLL.TXT round trip");
        List<String> frames = java.nio.file.Files.readAllLines(card.resolve("FRAMES.CSV"), utf8);
        eq(FrameNotes.CSV_HEADER, frames.get(0), "FRAMES.CSV header");
        eq("{1=ok, 3=ng}", new java.util.TreeMap<Integer, String>(FrameNotes.marks(frames, "R0001")).toString(), "R0001 marks");
        eq("{1=keep}", FrameNotes.marks(frames, "R0003").toString(), "R0003 marks");
        List<String> rolls = java.nio.file.Files.readAllLines(card.resolve("ROLLS.CSV"), utf8);
        eq(Roll.CSV_HEADER, rolls.get(0), "ROLLS.CSV header");
        Roll r1 = new Roll("R0001", "Portrait, warm", 12, "2026-12-08T14:02");
        r1.onFrames(6); r1.setPush(1); r1.viewed = 2; r1.edited = true;
        r1.firstFile = "100MSDCF/DSC09997"; r1.lastFile = "101MSDCF/DSC00003";
        eq(rolls.get(1), r1.csvRow("2026-12-08T15:00", r1.endedHow(), 400), "ROLLS.CSV row as the camera writes it");
    }

    /** docs/specs/fixtures/develop/vectors.json: Lut3D and Grain give exactly the reference values (mkcard.py). */
    static void testDevelopVectors() throws Exception {
        String dir = System.getProperty("specs.dir");
        if (dir == null) {
            System.out.println("       (develop vectors skipped: no -Dspecs.dir)");
            return;
        }
        java.nio.file.Path d = java.nio.file.Paths.get(dir, "fixtures", "develop");
        java.nio.charset.Charset utf8 = java.nio.charset.Charset.forName("UTF-8");
        Map<?, ?> v = (Map<?, ?>) new MiniJson(new String(java.nio.file.Files.readAllBytes(d.resolve("vectors.json")), utf8)).value();
        int checked = 0;
        for (Object o : (List<?>) v.get("luts")) {
            Map<?, ?> c = (Map<?, ?>) o;
            Lut3D lut = Lut3D.parse(new String(java.nio.file.Files.readAllBytes(d.resolve((String) c.get("lut"))), utf8));
            int strength = ((Number) c.get("strength")).intValue();
            List<?> in = (List<?>) c.get("pixels"), out = (List<?>) c.get("out");
            for (int i = 0; i < in.size(); i++) {
                int got = lut.apply(packed((List<?>) in.get(i)), strength) & 0xFFFFFF;
                eq(packed((List<?>) out.get(i)), got, c.get("lut") + " @" + strength + " pixel " + in.get(i));
                checked++;
            }
        }
        for (Object o : (List<?>) v.get("grain")) {
            Map<?, ?> g = (Map<?, ?>) o;
            int w = ((Number) g.get("width")).intValue(), amount = ((Number) g.get("amount")).intValue();
            int seed = (int) ((Number) g.get("seed")).longValue();
            List<?> out = (List<?>) g.get("out");
            for (int i = 0; i < out.size(); i++) {
                int x = i % w, y = i / w;
                int in = (((x * 8) % 256) << 16) | (((y * 32) % 256) << 8) | 128;
                eq(packed((List<?>) out.get(i)), Grain.apply(in, x, y, amount, seed) & 0xFFFFFF, "grain " + amount + "/" + seed + " at " + x + "," + y);
                checked++;
            }
        }
        ok(checked > 1000, "vectors checked: " + checked);
        // a row through Develop.row = LUT then grain, alpha kept
        Lut3D warm = Lut3D.parse(new String(java.nio.file.Files.readAllBytes(d.resolve("warm.cube")), utf8));
        int[] row = {0xFF808080, 0xFF102030};
        Develop.row(row, 0, 2, 5, warm, new Develop.Settings("warm.cube", 60, 40, 9));
        eq(Grain.apply(warm.apply(0xFF808080, 60), 0, 5, 40, 9), row[0], "row = lut then grain");
        eq(0xFF, row[1] >>> 24, "alpha kept");
    }

    static int packed(List<?> rgb) {
        return (((Number) rgb.get(0)).intValue() << 16) | (((Number) rgb.get(1)).intValue() << 8) | ((Number) rgb.get(2)).intValue();
    }

    static void testLutParseErrors() {
        String[] bad = {
            "LUT_3D_SIZE 2\n0 0 0\n",                       // too few
            "LUT_3D_SIZE 1\n0 0 0\n",                       // size out of range
            "LUT_1D_SIZE 4\n0 0 0\n",                       // 1D
            "0 0 0\nLUT_3D_SIZE 2\n",                       // data first
            "LUT_3D_SIZE 2\nDOMAIN_MAX 0 1 1\n" + ident2(), // max <= min
            "LUT_3D_SIZE 2\n" + ident2().replace("1 1 1", "1 x 1"),
            "LUT_3D_SIZE 2\n" + ident2() + "0 0 0\n",       // too many
        };
        for (String b : bad) {
            try { Lut3D.parse(b); throw new AssertionError("accepted: " + b); } catch (IllegalArgumentException expected) { /* ok */ }
        }
        Lut3D ok = Lut3D.parse("# c\nTITLE \"Id\"\nLUT_IN_VIDEO_RANGE\r\nLUT_3D_SIZE 2\r\n" + ident2());
        eq("Id", ok.title, "title");
        eq(0x123456, ok.apply(0x123456, 100), "identity");
        eq(0x123456, Lut3D.parse("LUT_3D_SIZE 2\n" + ident2().replace("0 0 0", "1 1 1")).apply(0x123456, 0), "strength 0 = original");
    }

    static String ident2() {
        StringBuilder sb = new StringBuilder();
        for (int b = 0; b < 2; b++) for (int g = 0; g < 2; g++) for (int r = 0; r < 2; r++) sb.append(r).append(' ').append(g).append(' ').append(b).append('\n');
        return sb.toString();
    }

    static void testDevelopSettings() {
        Develop.Settings s = Develop.Settings.from(Flat.split("develop.lut=warm.cube;develop.grain=150;develop.seed=3735928559"));
        eq("warm.cube", s.lut, "lut");
        eq(100, s.strength, "default strength");
        eq(100, s.grain, "grain clamped");
        eq(0xDEADBEEF, s.seed, "seed as uint32 bits");
        ok(Develop.Settings.from(Flat.split("develop.lut=../x.cube")).lut == null, "no path in LUT name");
        ok(Develop.Settings.from(Flat.split("develop.lut=")).isNoop(), "nothing to do");
        eq("DSC01234_D.JPG", Develop.copyName("DSC01234.JPG"), "copy name");
        eq(1, Develop.bandRows(6000, 10), "at least one row");
        eq(174, Develop.bandRows(6000, 4L * 1024 * 1024), "4 MB band of a 6000 px row");
    }

    static void testDevelopGate() {
        DevelopGate g = new DevelopGate(300, 5000);
        eq(DevelopGate.WAIT, g.poll("100MSDCF/DSC00010", 10, false, 0), "not armed");
        g.arm("100MSDCF/DSC00010", 1000);
        eq(DevelopGate.WAIT, g.poll("100MSDCF/DSC00010", 10, false, 1100), "baseline only");
        eq(DevelopGate.WAIT, g.poll("100MSDCF/DSC00011", 100, false, 1200), "new file seen");
        eq(DevelopGate.WAIT, g.poll("100MSDCF/DSC00011", 200, false, 1400), "still growing");
        eq(DevelopGate.WAIT, g.poll("100MSDCF/DSC00011", 200, false, 1600), "stable < 300 ms");
        eq(DevelopGate.READY, g.poll("100MSDCF/DSC00011", 200, false, 1700), "stable");
        eq("100MSDCF/DSC00011", g.file(), "ready file");
        g.arm("100MSDCF/DSC09999", 0);
        eq(DevelopGate.WAIT, g.poll("101MSDCF/DSC00001", 5, false, 100), "next folder is newer");
        eq(DevelopGate.DROPPED, g.poll("101MSDCF/DSC00001", 5, true, 200), "shutter pressed");
        ok(!g.armed(), "disarmed");
        g.arm(null, 0);
        eq(DevelopGate.TIMEOUT, g.poll(null, -1, false, 5000), "timeout");
    }

    /** Just enough JSON for the fixture vectors: objects, arrays, strings without escapes, numbers. */
    static final class MiniJson {
        private final String s;
        private int i;
        MiniJson(String s) { this.s = s; }
        Object value() {
            ws();
            char c = s.charAt(i);
            if (c == '{') {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                i++; ws();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    String k = (String) value(); ws(); i++; // ':'
                    m.put(k, value()); ws();
                    if (s.charAt(i++) == '}') return m;
                }
            }
            if (c == '[') {
                List<Object> l = new ArrayList<Object>();
                i++; ws();
                if (s.charAt(i) == ']') { i++; return l; }
                while (true) {
                    l.add(value()); ws();
                    if (s.charAt(i++) == ']') return l;
                }
            }
            if (c == '"') { int e = s.indexOf('"', i + 1); String r = s.substring(i + 1, e); i = e + 1; return r; }
            int st = i;
            while (i < s.length() && "-+0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            String num = s.substring(st, i);
            if (num.indexOf('.') >= 0 || num.indexOf('e') >= 0) return Double.valueOf(num);
            return Long.valueOf(num);
        }
        private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
    }

    static void testJsonWriter() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("s", "a\"b\\c\n\u0001");
        m.put("n", 3);
        m.put("l", 5L);
        m.put("d", Double.NaN);
        m.put("b", true);
        m.put("z", null);
        m.put("a", new String[] {"x"});
        m.put("c", java.util.Arrays.asList(1, "y"));
        eq("{\"s\":\"a\\\"b\\\\c\\n\\u0001\",\"n\":3,\"l\":5,\"d\":null,\"b\":true,\"z\":null,\"a\":[\"x\"],\"c\":[1,\"y\"]}",
                Json.write(m), "json");
        eq("{\"darkroom\":1,\"port\":8080,\"model\":\"ILCE-6500\",\"ver\":\"0.5.1\"}", RemoteApi.beacon("ILCE-6500", "0.5.1", 8080), "beacon");
    }

    static void testPairing() {
        Pairing p = new Pairing(new java.util.Random(1));
        eq(Pairing.NO_CODE, p.pair("123456", 0), "no code shown");
        String code = p.newCode(0);
        eq(6, code.length(), "6 digits");
        eq(Pairing.WRONG, p.pair("000000".equals(code) ? "111111" : "000000", 10), "wrong");
        eq(Pairing.OK, p.pair(code, 20), "right");
        ok(p.authorized("Bearer " + p.lastToken()) && p.lastToken().length() == 32, "token");
        eq(Pairing.NO_CODE, p.pair(code, 30), "a code works once");
        code = p.newCode(0);
        eq(Pairing.NO_CODE, p.pair(code, Pairing.CODE_MS + 1), "expired");
        code = p.newCode(0);
        String wrong = "000000".equals(code) ? "111111" : "000000";
        for (int i = 0; i < Pairing.MAX_WRONG - 1; i++) eq(Pairing.WRONG, p.pair(wrong, 100), "wrong " + i);
        eq(Pairing.LOCKED, p.pair(wrong, 100), "locked on the 5th");
        eq(Pairing.LOCKED, p.pair(code, 100 + Pairing.LOCK_MS - 1), "still locked");
        eq(Pairing.NO_CODE, p.pair(code, 100 + Pairing.LOCK_MS), "code dropped by the lock");
        ok(!p.authorized("Bearer nope") && !p.authorized(null), "bad tokens");
        p.forgetAll();
        eq(0, p.paired(), "forgotten");
    }

    static void testRemoteApi() {
        FakeBackend cam = new FakeBackend();
        Pairing pairing = new Pairing(new java.util.Random(7));
        RemoteApi api = new RemoteApi(cam, pairing);
        eq(200, api.handle("GET", "/api/system/", null, null, null, 0).status, "system without token, trailing slash");
        eq(401, api.handle("GET", "/api/status", null, null, null, 0).status, "status needs a token");
        eq(404, api.handle("GET", "/api/format", null, null, null, 0).status, "no such endpoint, even before auth");
        eq(405, api.handle("GET", "/api/pair", null, null, null, 0).status, "pair is POST");
        String code = pairing.newCode(0);
        RemoteApi.Response pr = api.handle("POST", "/api/pair", null, "code=" + code, null, 1);
        eq(200, pr.status, "paired");
        String auth = "Bearer " + pairing.lastToken();
        ok(pr.body.contains(pairing.lastToken()), "token in the answer");
        eq(405, api.handle("POST", "/api/status", null, null, auth, 2).status, "status is GET");
        String props = api.handle("GET", "/api/props", null, null, auth, 2).body;
        ok(props.contains("\"iso-sensitivity\"") && !props.contains("storage-fmt") && !props.contains("preview-size"), "white list: " + props);
        RemoteApi.Response set = api.handle("POST", "/api/set", null, "whitebalance=daylight;iso-sensitivity=800;storage-fmt=jpeg;color-mode=velvet;contrast=0", auth, 3);
        eq("{\"written\":[\"iso-sensitivity\",\"whitebalance\"],\"unchanged\":[\"contrast\"],\"refused\":[\"storage-fmt\",\"color-mode\"]}", set.body, "set");
        eq("[iso-sensitivity, whitebalance]", cam.writes.toString(), "restore order: shooting keys, then recipe keys");
        eq("jpeg".equals(cam.params.get("storage-fmt")), false, "quality never written");
        cam.failing.add("drive-mode");
        ok(api.handle("POST", "/api/set", null, "drive-mode=burst", auth, 4).body.contains("\"refused\":[\"drive-mode\"]"), "failed write is refused");
        eq(400, api.handle("POST", "/api/action", null, "format", auth, 5).status, "only capture");
        String c1 = api.handle("GET", "/api/contents", null, null, auth, 6).body;
        ok(c1.contains("\"cursor\":9") && c1.contains("\"id\":\"cam:100-9995\""), "all contents: " + c1.substring(0, 80));
        ok(c1.contains("{\"kind\":\"raw\",\"path\":\"DCIM/101MSDCF/DSC00003.ARW\",\"size\":null}"), "raw-only path");
        String c2 = api.handle("GET", "/api/contents", "since=8", null, auth, 7).body;
        ok(c2.startsWith("{\"items\":[{\"id\":\"cam:101-0004\"") && c2.endsWith("\"cursor\":9}"), "since: " + c2);
        eq("{\"items\":[],\"cursor\":9}", api.handle("GET", "/api/contents", "since=9", null, auth, 8).body, "nothing new");
        eq(200, api.handle("POST", "/api/action", null, "capture\n", auth, 9).status, "capture");
        ok(api.handle("GET", "/api/status", null, null, auth, 10).body.contains("\"shots\":10"), "one more shot");
        String rolls = api.handle("GET", "/api/rolls", null, null, auth, 11).body;
        ok(rolls.contains("\"film\":\"Portrait, warm\"") && rolls.contains("\"iso\":800") && rolls.contains("\"ended\":\"dropped\""), rolls);
        ok(rolls.contains("\"shot\":2,"), "open roll counted the capture: " + rolls);
        String prof = api.handle("GET", "/api/profiles", null, null, auth, 12).body;
        ok(prof.contains("\"shelf\":\"neg\"") && prof.contains("\"process\":\"c41\"") && prof.contains("\"shelf\":\"mine\""), prof);
    }

    static void testSettingsPackWhiteList() {
        Map<String, String> cam = Flat.split("color-mode=mono;contrast=2;exposure-compensation=-3;storage-fmt=raw;iso-sensitivity=800;preview-size=640x480;drive-mode=single");
        Map<String, String> pack = SettingsPack.capture(cam);
        ok(!pack.containsKey("storage-fmt") && !pack.containsKey("preview-size"), "only white-listed keys: " + pack);
        eq("mono", pack.get("color-mode"), "recipe key");
        eq("800", pack.get("iso-sensitivity"), "shooting key");
        Map<String, String> now = Flat.split("color-mode=standard;contrast=2;exposure-compensation=0;storage-fmt=jpeg;iso-sensitivity=800;drive-mode=single");
        Map<String, String> plan = SettingsPack.plan(pack, now);
        eq("{color-mode=mono, exposure-compensation=-3}", plan.toString(), "only differences, in Flat.restoreOrder (EV is a recipe extra)");
        Map<String, String> noIso = Flat.split("color-mode=standard");
        eq("{color-mode=mono}", SettingsPack.plan(pack, noIso).toString(), "keys the body lacks are skipped");
        Object[] back = SettingsPack.parse(SettingsPack.serialize("Gece\tpaketi", pack));
        eq("Gece paketi", back[0], "name cleaned");
        eq(pack, back[1], "round trip");
        eq(null, SettingsPack.parse("# comment"), "comment");
        eq("{contrast=1}", SettingsPack.parse("x\tcontrast=1;storage-fmt=raw;format=1")[1].toString(), "hand-edited junk dropped");
    }

    static void testGridSpec() {
        GridSpec g = GridSpec.parse("# golden\nv 0.382\nh 0.618 # comment\nl 0 0 1 1\nc 0.5 0.5 0.1\nv 1.5\nx 1\nl 0 0 1\n\n");
        eq(4, g.elements.size(), "four good lines");
        eq(3, g.skipped, "three bad lines");
        eq("l 0.382 0.0 0.382 1.0", g.elements.get(0).toString(), "vertical");
        eq('c', g.elements.get(3).kind, "circle");
        ok(GridSpec.parse(null).isEmpty(), "no file");
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 70; i++) many.append("h 0.5\n");
        GridSpec m = GridSpec.parse(many.toString());
        eq(GridSpec.MAX, m.elements.size(), "capped");
        eq(70 - GridSpec.MAX, m.skipped, "over the cap counted");
    }
    // ---------------------------------------------------------------- status icons (prd/10 D-9)

    static void testStatusIconsHiddenWhenUnknown() {
        StatusIcons.State s = new StatusIcons.State();
        eq("[]", StatusIcons.compute(s).toString(), "nothing known: no icons");
        s.card = StatusIcons.Card.OK; // mounted, free space unknown, nothing being written
        s.focus = StatusIcons.Focus.UNKNOWN;
        s.hot = Boolean.FALSE;
        s.bulbTotalMs = 30000;        // a set time but no exposure held
        eq("[]", StatusIcons.compute(s).toString(), "normal or unknown states stay hidden");
    }

    static void testStatusIconsOrderAndText() {
        StatusIcons.State s = new StatusIcons.State();
        s.bulbElapsedMs = 42000; s.bulbTotalMs = 120000;
        s.focus = StatusIcons.Focus.LOCKED;
        s.hot = Boolean.TRUE;
        s.card = StatusIcons.Card.OK; s.freeBytes = 412L * StatusIcons.BYTES_JPEG + 5; s.storageFmt = "jpeg";
        s.writing = true;
        s.battery = 76;
        List<StatusIcons.Icon> l = StatusIcons.compute(s);
        eq("[BULB:NORMAL:0:42 / 2:00, FOCUS:GOOD:AF:LOCKED, TEMP:ALERT*:SICAK, CARD:NORMAL:412:write, BATTERY:NORMAL:76%]",
                l.toString(), "order bulb, focus, heat, card, battery");
        eq(0.35f, l.get(0).fill, "bulb pie");
        eq(0.76f, l.get(4).fill, "battery bar");
        ok(StatusIcons.anyBlink(l), "heat blinks");
        pmca.superapp.core.Lang.set(pmca.superapp.core.Lang.EN);
        try {
            eq("TEMP:ALERT*:HOT", StatusIcons.compute(s).get(2).toString(), "English");
            s.card = StatusIcons.Card.NONE;
            eq("CARD:ALERT*:NO CARD:NONE", StatusIcons.compute(s).get(3).toString(), "English no card");
        } finally {
            pmca.superapp.core.Lang.set(pmca.superapp.core.Lang.TR);
        }
    }

    static void testStatusIconsUrgentRules() {
        StatusIcons.State s = new StatusIcons.State();
        s.focus = StatusIcons.Focus.SEARCHING;
        eq("[FOCUS:WARN*:AF:SEARCHING]", StatusIcons.compute(s).toString(), "searching blinks amber");
        s.focus = StatusIcons.Focus.FAILED;
        eq("[FOCUS:ALERT*:AF:FAILED]", StatusIcons.compute(s).toString(), "failed blinks red");
        s.focus = StatusIcons.Focus.MANUAL;
        eq("[FOCUS:NORMAL:MF:MANUAL]", StatusIcons.compute(s).toString(), "MF plain");
        s.focus = null;
        s.card = StatusIcons.Card.NONE;
        eq("[CARD:ALERT*:KART YOK:NONE]", StatusIcons.compute(s).toString(), "no card");
        s.card = StatusIcons.Card.FULL;
        eq("[CARD:ALERT*:DOLU:FULL]", StatusIcons.compute(s).toString(), "full");
        s.card = StatusIcons.Card.OK; s.storageFmt = "raw";
        s.freeBytes = StatusIcons.BYTES_RAW - 1;
        eq("[CARD:ALERT*:DOLU:FULL]", StatusIcons.compute(s).toString(), "not one more frame fits: full");
        s.freeBytes = StatusIcons.LOW_SHOTS * StatusIcons.BYTES_RAW;
        eq("[CARD:WARN:20]", StatusIcons.compute(s).toString(), "few shots: amber");
        s.freeBytes = (StatusIcons.LOW_SHOTS + 1) * StatusIcons.BYTES_RAW;
        eq("[CARD:NORMAL:21]", StatusIcons.compute(s).toString(), "enough shots: plain");
        s.freeBytes = 1L << 40;
        eq("[CARD:NORMAL:9999]", StatusIcons.compute(s).toString(), "capped at 9999");
        s.card = StatusIcons.Card.UNKNOWN;
        s.battery = StatusIcons.LOW_BATTERY + 1;
        eq("[BATTERY:NORMAL:26%]", StatusIcons.compute(s).toString(), "battery fine");
        s.battery = StatusIcons.LOW_BATTERY;
        eq("[BATTERY:WARN:25%]", StatusIcons.compute(s).toString(), "battery low");
        s.battery = StatusIcons.EMPTY_BATTERY;
        eq("[BATTERY:ALERT*:10%]", StatusIcons.compute(s).toString(), "battery nearly empty");
        s.battery = -1;
        s.bulbTotalMs = 10000; s.bulbElapsedMs = 10000 + StatusIcons.BULB_OVERRUN_MS;
        eq("[BULB:NORMAL:0:15 / 0:10]", StatusIcons.compute(s).toString(), "release grace");
        s.bulbElapsedMs++;
        eq("[BULB:ALERT*:0:15 / 0:10]", StatusIcons.compute(s).toString(), "still held long after the set time");
        eq(1f, StatusIcons.compute(s).get(0).fill, "pie full");
    }

    static void testStatusIconsHelpers() {
        eq(-1, StatusIcons.shotsLeft(-1, "jpeg"), "unknown free space");
        eq(2, StatusIcons.shotsLeft(2 * StatusIcons.BYTES_RAW_JPEG, null), "unknown quality: largest frame");
        eq(2, StatusIcons.shotsLeft(2 * StatusIcons.BYTES_RAW_JPEG, "rawjpeg"), "RAW+JPEG");
        eq(3, StatusIcons.shotsLeft(3 * StatusIcons.BYTES_JPEG, "jpeg"), "JPEG");
        eq("0:00", StatusIcons.clock(-5), "negative");
        eq("0:09", StatusIcons.clock(9999), "seconds");
        eq("12:05", StatusIcons.clock(725000), "minutes");
        eq("1:02:03", StatusIcons.clock(3723000), "hours");
        StatusIcons.State s = new StatusIcons.State();
        s.hot = Boolean.TRUE; s.focus = StatusIcons.Focus.MANUAL;
        List<StatusIcons.Icon> l = StatusIcons.compute(s);
        ok(StatusIcons.visible(l.get(0), 0) && StatusIcons.visible(l.get(0), StatusIcons.BLINK_MS), "steady icon always shown");
        ok(StatusIcons.visible(l.get(1), 0) && !StatusIcons.visible(l.get(1), StatusIcons.BLINK_MS)
                && StatusIcons.visible(l.get(1), 2 * StatusIcons.BLINK_MS), "blinking icon: on, off, on");
        StatusIcons.BulbTimer t = new StatusIcons.BulbTimer();
        t.fill(s, 100);
        eq(-1L, s.bulbElapsedMs, "timer idle");
        t.start(1000, 30000);
        t.fill(s, 4000);
        ok(t.active() && s.bulbElapsedMs == 3000 && s.bulbTotalMs == 30000, "timer running");
        t.stop();
        t.fill(s, 5000);
        ok(!t.active() && s.bulbElapsedMs == -1, "timer stopped");
    }

    static File card() {
        return new File(System.getProperty("specs.dir", "../docs/specs"), "fixtures/card");
    }

    static void testEmbeddedJpegOnTheTestCard() throws Exception {
        File arwFile = new File(card(), "DCIM/101MSDCF/DSC00001.ARW");
        byte[] arw = java.nio.file.Files.readAllBytes(arwFile.toPath());
        java.util.List<pmca.superapp.core.EmbeddedJpeg> all = pmca.superapp.core.EmbeddedJpeg.all(arw);
        eq(2, all.size(), "preview and thumbnail");
        pmca.superapp.core.EmbeddedJpeg t = pmca.superapp.core.EmbeddedJpeg.smallest(arw);
        eq("40x27", t.width + "x" + t.height, "thumbnail = mkcard THUMB");
        byte[] tb = t.bytes(arw);
        ok((tb[0] & 0xFF) == 0xFF && (tb[1] & 0xFF) == 0xD8, "starts with SOI");
        byte[] tbFile = pmca.superapp.core.EmbeddedJpeg.readSmallest(arwFile);
        ok(java.util.Arrays.equals(tb, tbFile), "RandomAccessFile readSmallest matches byte[]");
        eq(2, pmca.superapp.core.EmbeddedJpeg.all(arwFile).size(), "RandomAccessFile all count");
        File jpgFile = new File(card(), "DCIM/101MSDCF/DSC00002.JPG");
        byte[] jpg = java.nio.file.Files.readAllBytes(jpgFile.toPath());
        eq(null, pmca.superapp.core.EmbeddedJpeg.smallest(jpg), "card JPEGs have no Exif thumbnail");
        eq(null, pmca.superapp.core.EmbeddedJpeg.readSmallest(jpgFile), "RandomAccessFile null when no Exif thumbnail");
        eq(0, pmca.superapp.core.EmbeddedJpeg.all(new byte[] {1, 2, 3}).size(), "junk");
        eq(0, pmca.superapp.core.EmbeddedJpeg.all(java.util.Arrays.copyOf(arw, 60)).size(), "cut short");
        // A JPEG with an Exif IFD1 thumbnail: SOI, APP1 "Exif" (TIFF: empty IFD0 -> IFD1 with 0x0201/0x0202), then the rest.
        java.io.ByteArrayOutputStream tiff = new java.io.ByteArrayOutputStream();
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(8 + 6 + 2 + 24 + 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[] {'I', 'I', 42, 0}).putInt(8);
        b.putShort((short) 0).putInt(14);
        b.putShort((short) 2);
        b.putShort((short) 0x0201).putShort((short) 4).putInt(1).putInt(44);
        b.putShort((short) 0x0202).putShort((short) 4).putInt(1).putInt(tb.length);
        b.putInt(0);
        tiff.write(b.array());
        tiff.write(tb);
        byte[] tf = tiff.toByteArray();
        java.io.ByteArrayOutputStream j = new java.io.ByteArrayOutputStream();
        j.write(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1});
        int len = 2 + 6 + tf.length;
        j.write(len >> 8);
        j.write(len & 0xFF);
        j.write(new byte[] {'E', 'x', 'i', 'f', 0, 0});
        j.write(tf);
        j.write(jpg, 2, jpg.length - 2);
        byte[] withExif = j.toByteArray();
        pmca.superapp.core.EmbeddedJpeg e = pmca.superapp.core.EmbeddedJpeg.smallest(withExif);
        ok(e != null && java.util.Arrays.equals(tb, e.bytes(withExif)), "Exif thumbnail found");
    }

    static void testRemoteEventsRing() {
        pmca.superapp.core.RemoteEvents ev = new pmca.superapp.core.RemoteEvents(3);
        pmca.superapp.core.RemoteEvents.Page p = ev.since(0);
        ok(p.events.isEmpty() && p.cursor == 0 && !p.reset, "empty log");
        for (int i = 1; i <= 5; i++) ev.add("prop", "key", "k" + i, "value", String.valueOf(i));
        eq(3L, ev.oldest(), "ring keeps the last 3");
        p = ev.since(0);
        ok(p.reset && p.events.size() == 3 && p.cursor == 5, "fell behind: reset with what is left");
        eq("{\"seq\":3,\"type\":\"prop\",\"key\":\"k3\",\"value\":\"3\"}", Json.write(p.events.get(0)), "event shape");
        p = ev.since(2);
        ok(!p.reset && p.events.size() == 3, "since = oldest - 1 is not behind");
        p = ev.since(4);
        ok(!p.reset && p.events.size() == 1 && p.cursor == 5, "one new");
        p = ev.since(5);
        ok(!p.reset && p.events.isEmpty(), "up to date");
        p = ev.since(9);
        ok(p.reset && p.events.isEmpty() && p.cursor == 5, "ahead of the camera (app restarted)");
        p = ev.since(-1);
        ok(!p.reset && p.events.isEmpty() && p.cursor == 5, "from now on");
    }

    static void testRemoteEventsLongPollInVirtualTime() {
        final pmca.superapp.core.RemoteEvents ev = new pmca.superapp.core.RemoteEvents();
        final long[] now = {0};
        final int[] parks = {0};
        pmca.superapp.core.RemoteEvents.Clock idle = new pmca.superapp.core.RemoteEvents.Clock() {
            public long now() { return now[0]; }

            public void park(Object lock, long ms) { parks[0]++; now[0] += ms; }
        };
        pmca.superapp.core.RemoteEvents.Page p = ev.await(0, 5000, idle);
        ok(p.events.isEmpty() && now[0] == 5000 && parks[0] == 1, "waits the whole time, then answers empty");
        p = ev.await(0, 0, idle);
        ok(p.events.isEmpty() && parks[0] == 1, "wait 0 answers at once");
        pmca.superapp.core.RemoteEvents.Clock shot = new pmca.superapp.core.RemoteEvents.Clock() {
            public long now() { return now[0]; }

            public void park(Object lock, long ms) { now[0] += 700; ev.add("shot", "name", "101MSDCF/DSC00005"); }
        };
        p = ev.await(-1, 5000, shot);
        ok(p.events.size() == 1 && p.cursor == 1 && now[0] == 5700, "woken by the event after 700 ms");
        p = ev.await(0, 5000, idle);
        ok(p.events.size() == 1 && now[0] == 5700, "an event already there: no wait");
    }

    static void testRemoteApiThumbApplyEvents() {
        FakeBackend cam = new FakeBackend();
        Pairing pairing = new Pairing(new java.util.Random(7));
        final long[] now = {0};
        RemoteApi api = new RemoteApi(cam, pairing, new pmca.superapp.core.RemoteEvents.Clock() {
            public long now() { return now[0]; }

            public void park(Object lock, long ms) { now[0] += ms; }
        });
        eq(401, api.handle("GET", "/api/thumb", "file=101MSDCF/DSC00001", null, null, 0).status, "thumb needs a token");
        eq(401, api.handle("GET", "/api/events", null, null, null, 0).status, "events need a token");
        api.handle("POST", "/api/pair", null, "code=" + pairing.newCode(0), null, 1);
        String auth = "Bearer " + pairing.lastToken();
        ok(api.handle("GET", "/api/system", null, null, null, 1).body.contains("\"thumb\",\"recipe_apply\",\"events\""), "caps");

        RemoteApi.Response t = api.handle("GET", "/api/thumb", "file=101MSDCF%2FDSC00001", null, auth, 2);
        eq(200, t.status, "thumb");
        eq("image/jpeg", t.contentType, "JPEG");
        ok(t.body == null && (t.data[0] & 0xFF) == 0xFF && (t.data[1] & 0xFF) == 0xD8, "JPEG bytes, percent-decoded name");
        eq(java.util.Arrays.toString(t.data), java.util.Arrays.toString(t.bytes()), "bytes() = data");
        eq(200, api.handle("GET", "/api/thumb", "file=101MSDCF/DSC00003", null, auth, 2).status, "RAW-only");
        RemoteApi.Response none = api.handle("GET", "/api/thumb", "file=101MSDCF/DSC00002", null, auth, 2);
        eq(404, none.status, "JPEG-only card file: no thumbnail");
        eq("{\"error\":\"no thumbnail\"}", none.body, "why");
        eq(404, api.handle("GET", "/api/thumb", "file=101MSDCF/DSC00099", null, auth, 2).status, "not a picture on the card");
        for (String bad : new String[] {null, "", "file=", "file=../DARKROOM/ROLL", "file=101MSDCF/DSC00001.JPG", "file=/etc/passwd", "name=101MSDCF/DSC00001"})
            eq(400, api.handle("GET", "/api/thumb", bad, null, auth, 2).status, "bad name " + bad);
        eq(405, api.handle("POST", "/api/thumb", "file=101MSDCF/DSC00001", null, auth, 2).status, "thumb is GET");

        cam.params.remove("saturation");
        RemoteApi.Response ap = api.handle("POST", "/api/recipe/apply", null, "name=Portrait, warm\n", auth, 3);
        eq("{\"profile\":\"Portrait, warm\",\"written\":[\"color-mode\",\"contrast\"],\"unchanged\":[],\"refused\":[\"saturation\"]}",
                ap.body, "apply: differing keys in restore order, a key the body lacks is refused");
        eq("[color-mode, contrast]", cam.writes.toString(), "only differing keys written");
        cam.writes.clear();
        eq("{\"profile\":\"Portrait, warm\",\"written\":[],\"unchanged\":[\"color-mode\",\"contrast\"],\"refused\":[\"saturation\"]}",
                api.handle("POST", "/api/recipe/apply", null, "name=Portrait, warm", auth, 4).body, "twice: nothing to write");
        eq(0, cam.writes.size(), "no writes the second time");
        eq(404, api.handle("POST", "/api/recipe/apply", null, "name=Velvia", auth, 4).status, "unknown profile");
        eq(400, api.handle("POST", "/api/recipe/apply", null, "name=", auth, 4).status, "empty name");
        eq(400, api.handle("POST", "/api/recipe/apply", null, null, auth, 4).status, "no body");
        eq(405, api.handle("GET", "/api/recipe/apply", null, null, auth, 4).status, "apply is POST");
        cam.failing.add("contrast");
        ok(api.handle("POST", "/api/recipe/apply", null, "name=Mono 400", auth, 4).body.endsWith("\"refused\":[\"contrast\"]}"), "failed write is refused");
        ok(!cam.params.containsValue("raw") || "raw+jpeg".equals(cam.params.get("storage-fmt")), "quality untouched");

        String all = api.handle("GET", "/api/events", "since=0", null, auth, 5).body;
        ok(all.startsWith("{\"events\":[{\"seq\":1,\"type\":\"prop\",\"key\":\"color-mode\",\"value\":\"portrait\"}"), all);
        ok(all.endsWith("\"cursor\":3,\"reset\":false}"), "prop events for the 3 written keys: " + all);
        eq("{\"events\":[],\"cursor\":3,\"reset\":false}", api.handle("GET", "/api/events", null, null, auth, 5).body, "no since: from now on");
        api.handle("POST", "/api/action", null, "capture", auth, 6);
        String cap = api.handle("GET", "/api/events", "since=3", null, auth, 7).body;
        ok(cap.contains("{\"seq\":4,\"type\":\"shot\",\"name\":\"101MSDCF/DSC00005\",\"rec_order\":10}")
                && cap.contains("{\"seq\":5,\"type\":\"contents_changed\",\"cursor\":10}")
                && cap.contains("{\"seq\":6,\"type\":\"roll\",\"roll\":{\"roll_id\":\"R0003\""), cap);
        cam.setBattery(9);
        cam.setBattery(8);
        ok(api.handle("GET", "/api/events", "since=6", null, auth, 8).body.contains("{\"seq\":7,\"type\":\"warn\",\"code\":\"battery_low\",\"text\":\"Battery 9 %\"}],\"cursor\":7"), "one warning");
        now[0] = 0;
        eq("{\"events\":[],\"cursor\":7,\"reset\":false}", api.handle("GET", "/api/events", "since=7&wait=60000", null, auth, 9).body, "long-poll times out empty");
        eq(RemoteApi.MAX_WAIT_MS, now[0], "wait capped");
        ok(api.handle("GET", "/api/events", "since=70", null, auth, 9).body.endsWith("\"reset\":true}"), "ahead: reset");
        eq(400, api.handle("GET", "/api/events", "since=x", null, auth, 9).status, "bad since");
        eq(400, api.handle("GET", "/api/events", "since=-1", null, auth, 9).status, "negative since");
        eq(400, api.handle("GET", "/api/events", "since=1&wait=soon", null, auth, 9).status, "bad wait");
        eq(400, api.handle("GET", "/api/events", "since=1&wait=-5", null, auth, 9).status, "negative wait");
        eq(405, api.handle("POST", "/api/events", null, null, auth, 9).status, "events is GET");
        eq(404, api.handle("GET", "/api/screennail", "file=101MSDCF/DSC00001", null, auth, 9).status, "screennail reserved");
    }
}
