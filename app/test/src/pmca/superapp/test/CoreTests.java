package pmca.superapp.test;

import pmca.superapp.camera.CameraMath;
import pmca.superapp.camera.Caps;
import pmca.superapp.core.BodyList;
import pmca.superapp.core.BodyQuirks;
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
}
