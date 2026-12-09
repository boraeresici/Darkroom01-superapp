package pmca.superapp.modes;

import android.view.SurfaceHolder;

import pmca.superapp.camera.CameraBackend;
import pmca.superapp.camera.CameraMath;
import pmca.superapp.camera.Caps;
import pmca.superapp.core.Flat;
import pmca.superapp.core.ProfileStore;
import pmca.superapp.core.Recipe;
import pmca.superapp.core.Sequencer;
import pmca.superapp.platform.DisplayControl;
import pmca.superapp.ui.CleanHdmi;
import pmca.superapp.ui.KeyMap.Action;
import pmca.superapp.ui.Menu;
import pmca.superapp.ui.Navigator;
import pmca.superapp.ui.Strings;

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

/**
 * Key-flow and sequence tests on the plain JVM: the real menu pages and programs, driven through
 * the Navigator with key actions, against an in-memory camera and a virtual clock.
 * (android.jar is on the classpath only so SurfaceHolder resolves; nothing android runs.)
 */
public final class ModeTests {

    // ---------------------------------------------------------------- virtual clock

    static final class Clock implements Sequencer.Clock {
        long t, seq;
        final PriorityQueue<long[]> q = new PriorityQueue<long[]>(11, new java.util.Comparator<long[]>() {
            public int compare(long[] a, long[] b) { return a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]); }
        });
        final Map<Long, Runnable> tasks = new LinkedHashMap<Long, Runnable>();
        final Map<Runnable, Long> ids = new LinkedHashMap<Runnable, Long>();
        public long now() { return t; }
        public void post(Runnable r, long d) { long id = seq++; q.add(new long[]{t + Math.max(0, d), id}); tasks.put(id, r); ids.put(r, id); }
        public void cancel(Runnable r) { Long id = ids.remove(r); if (id != null) tasks.remove(id); }
        void runFor(long ms) {
            long until = t + ms;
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

    // ---------------------------------------------------------------- in-memory camera

    static final class MemCam implements CameraBackend {
        final Clock clk;
        final Caps caps = new Caps();
        final Map<String, String> p = new LinkedHashMap<String, String>();
        final Set<String> touched = new HashSet<String>();
        final List<String> log = new ArrayList<String>();
        int shutterIdx = 18, focus = 50, focusMax = 100, shutterApplied;
        boolean held, builtinRunning;
        ShotCallback bulbCb;
        long bulbStartedAt;

        MemCam(Clock c) {
            clk = c;
            p.put("color-mode", "standard"); p.put("contrast", "0"); p.put("saturation", "0");
            p.put("whitebalance", "auto"); p.put("light-balance-for-white-balance", "0");
            p.put("exposure-compensation", "0"); p.put("focus-mode", "auto");
            caps.colorModes.addAll(Arrays.asList("standard", "neutral", "mono"));
            caps.whiteBalances.addAll(Arrays.asList("auto", "color-temp"));
            caps.pictureEffects.addAll(Arrays.asList("off", "toy-camera"));
            caps.expComp = new Caps.Range(-15, 15);
            caps.extraRanges.put("pe-toy-camera-tuning", new Caps.Range(-3, 3));
            caps.extraRanges.put("color-depth-red", new Caps.Range(-7, 7));
            caps.extraValues.put("pe-toy-camera-effect", Arrays.asList("normal", "cool", "warm"));
            p.put("picture-effect", "off");
            p.put("pe-toy-camera-effect", "normal");
            caps.droModes.addAll(Arrays.asList("off", "auto"));
            caps.contrast = new Caps.Range(-3, 3);
            caps.saturation = new Caps.Range(-3, 3);
            caps.wbAB = new Caps.Range(-7, 7);
            caps.focusShift = true;
            caps.focusShiftStep = new Caps.Range(-7, 7);
        }
        public String name() { return "mem"; }
        public void open() {}
        public void attachPreview(SurfaceHolder h) {}
        public void close() {}
        public Caps caps() { return caps; }
        public void setDirectShutter(boolean on) {}
        public String flatten() { return Flat.join(p); }
        public int write(Map<String, String> kv) { p.putAll(kv); touched.addAll(kv.keySet()); return kv.size(); }
        public Set<String> touchedKeys() { return touched; }
        public Recipe readRecipe() {
            Map<String, String> m = new LinkedHashMap<String, String>();
            for (String k : Recipe.KEYS) if (p.containsKey(k)) m.put(k, p.get(k));
            return Recipe.fromMap(m);
        }
        public void applyRecipe(Recipe r) { write(r.toMap()); }
        List<String> refused = new ArrayList<String>();
        boolean wbShift;
        public List<String> lastRefused() { return refused; }
        public void setWbShiftKeys(boolean on) { wbShift = on && caps.wbShiftKeys; }
        public boolean wbShiftKeys() { return wbShift; }
        public void takePicture(final ShotCallback cb) {
            log.add("shot t=" + clk.now() + " ev=" + p.get("exposure-compensation") + " ss=" + CameraMath.formatShutter(getShutterSpeed()) + " f=" + focus);
            inFlight = true;
            clk.post(new Runnable() { public void run() { inFlight = false; cb.onShot(true); } }, 300);
        }
        boolean inFlight;
        public void bulbStart(ShotCallback cb) { held = true; bulbCb = cb; bulbStartedAt = clk.now(); }
        public void bulbStop() {
            if (!held) return;
            held = false;
            log.add("bulb " + (clk.now() - bulbStartedAt) + "ms");
            final ShotCallback cb = bulbCb;
            clk.post(new Runnable() { public void run() { cb.onShot(true); } }, 100);
        }
        public boolean shiftFocus(int s) {
            if (focus + s < 0 || focus + s > focusMax) return false;
            focus += s;
            return true;
        }
        public int getExposureCompensation() { return Integer.parseInt(p.get("exposure-compensation")); }
        public void setExposureCompensation(int i) { Map<String, String> m = new LinkedHashMap<String, String>(); m.put("exposure-compensation", String.valueOf(i)); write(m); }
        public void adjustShutterSpeed(int th) { shutterIdx = Math.min(CameraMath.SHUTTER.length, Math.max(0, shutterIdx + th)); }
        public int[] getShutterSpeed() { return shutterIdx >= CameraMath.SHUTTER.length ? new int[]{CameraMath.BULB_NUM, 1} : CameraMath.SHUTTER[shutterIdx]; }
        public int inhibition() { return 0; }
        public void setHistogramListener(HistogramListener l) {}
        public void startBuiltinInterval(int ms, IntervalListener l) { builtinRunning = true; log.add("builtin start " + ms); l.onStarted(true); }
        public void stopBuiltinInterval() { if (builtinRunning) log.add("builtin stop t=" + clk.now()); builtinRunning = false; }
        public Map<String, String> debugParams() { return p; }
        public void readStatus(pmca.superapp.core.StatusIcons.State s) {
            if ("manual".equals(p.get("focus-mode"))) s.focus = pmca.superapp.core.StatusIcons.Focus.MANUAL;
            s.storageFmt = p.get("storage-fmt");
        }
        public void dumpCaps(DumpOut out) { out.line("mem"); }
        public byte[] liveFrame() { return null; }
        public void stopLiveFrames() {}
        // Holy Grail: a scene that darkens sunsetEvPerMin per (virtual) minute; meter every 500 ms
        MeterListener meter;
        boolean meterSupported = true;
        double sunsetEvPerMin = 1.0, scene0;
        long meterT0;
        int iso = 100;
        final List<String> isoWrites = new ArrayList<String>();
        double exposureStops() {
            int[] ss = getShutterSpeed();
            double sec = (double) ss[0] / ss[1];
            return Math.log(sec) / Math.log(2) + Math.log(iso / 100.0) / Math.log(2);
        }
        int meterThirds() {
            return (int) Math.round(3 * (scene0 - sunsetEvPerMin * (clk.now() - meterT0) / 60000.0 + exposureStops()));
        }
        public boolean setMeterListener(MeterListener l) {
            if (!meterSupported) return false;
            meter = l;
            if (l != null) {
                meterT0 = clk.now();
                scene0 = -exposureStops();
                clk.post(new Runnable() { public void run() {
                    if (meter == null) return;
                    meter.onEv(meterThirds());
                    clk.post(this, 500);
                } }, 0);
            }
            return true;
        }
        public int getIso() { return iso; }
        Boolean lenr;           // null = body has no LENR (the default for older tests)
        final List<String> lenrWrites = new ArrayList<String>();
        public Boolean longExposureNr() { return lenr; }
        public boolean setLongExposureNr(boolean on) { lenr = on; lenrWrites.add(on + "@" + clk.now()); touched.add("long-exposure-nr"); return true; }
        public boolean setIso(int v) { iso = v; isoWrites.add(v + "@" + CameraMath.formatShutter(getShutterSpeed())); p.put("iso-sensitivity", String.valueOf(v)); touched.add("iso-sensitivity"); return true; }
        int focalRaw = 16, apX100 = 280;
        public int focalLengthRaw() { return focalRaw; }
        public void setLensListener(Runnable r) {}
        public int apertureX100() { return apX100; }
    }

    // ---------------------------------------------------------------- host

    static final class TestHost implements Host {
        final Clock clk = new Clock();
        final MemCam cam = new MemCam(clk);
        final ProfileStore profiles;
        final pmca.superapp.core.SettingsPack.Store packs;
        final Sequencer seq = new Sequencer(clk);
        final List<String> toasts = new ArrayList<String>();
        final Navigator nav = new Navigator(new Navigator.View() {
            public void show(Menu.Page p) {}
            public void setPanelVisible(boolean v) {}
        });
        String finished;
        boolean keep, lastDim;

        TestHost() throws Exception {
            File d = new File(System.getProperty("java.io.tmpdir"), "superapp-mt-" + System.nanoTime());
            d.mkdirs();
            profiles = new ProfileStore(new File(d, "p.txt"));
            packs = new pmca.superapp.core.SettingsPack.Store(new File(d, "packs.txt"));
            Menu.Page root = new Menu.Page("root");
            final Host h = this;
            root.add(new Menu.ActionItem("Recipe", null, new Runnable() { public void run() { h.push(RecipeMode.page(h)); } }));
            root.add(new Menu.ActionItem("Profiller", null, new Runnable() { public void run() { h.push(ProfilesMode.page(h)); } }));
            SequenceModes.addTo(root, this, cam.caps);
            nav.reset(root);
        }
        public CameraBackend camera() { return cam; }
        public ProfileStore profiles() { return profiles; }
        public pmca.superapp.core.SettingsPack.Store packs() { return packs; }
        public void settingsWritten() {}
        public void push(Menu.Page p) { nav.push(p); }
        public void pop() { nav.pop(); }
        public void refresh() {}
        public void toast(String m) { toasts.add(m); }
        public void run(String title, Sequencer.Program p, long timeout, boolean dim) {
            finished = null;
            lastDim = dim;
            seq.stepTimeout(timeout).start(p, new Sequencer.Listener() {
                public void onProgress(int i, int t, String l) {}
                public void onFinished(boolean ok, String m) { finished = (ok ? "ok: " : "fail: ") + m; }
            });
        }
        // 2026-12-03 18:00:00 local (UTC+3) at virtual time 0
        long wallEpoch0 = 1796310000000L;
        int wallOffset = 3 * 3600000;
        public pmca.superapp.core.WallTime wallNow() {
            return new pmca.superapp.core.WallTime(wallEpoch0 + clk.now(), wallOffset, pmca.superapp.core.WallTime.SOURCE_CAMERA);
        }
        public long uptimeMs() { return clk.now(); }
        final List<String> card = new ArrayList<String>();
        boolean shotInFlightAtWrite;
        public void appendCard(String rel, String first, String text) {
            card.add(rel + "|" + first + "|" + text);
            if (cam.inFlight) shotInFlightAtWrite = true;
        }
        public boolean keepOnExit() { return keep; }
        public void setKeepOnExit(boolean k) { keep = k; }
        public void setWbShiftKeys(boolean on) { cam.setWbShiftKeys(on); }
        final pmca.superapp.core.StatusIcons.BulbTimer bulb = new pmca.superapp.core.StatusIcons.BulbTimer();
        public pmca.superapp.core.StatusIcons.BulbTimer bulbTimer() { return bulb; }

        void keys(Action... as) { for (Action a : as) nav.handle(a); }

        /** Moves the cursor to the item with this label (via DOWN presses). */
        void select(String label) {
            Menu.Page p = nav.top();
            for (int i = 0; i < p.items.size() + 1; i++) {
                if (p.selected() != null && p.selected().label.equals(label)) return;
                nav.handle(Action.DOWN);
            }
            throw new AssertionError("no item '" + label + "' on " + p.title);
        }
    }

    // ---------------------------------------------------------------- harness

    static void eq(Object exp, Object got, String what) {
        if (exp == null ? got != null : !exp.equals(got)) throw new AssertionError(what + ": expected <" + exp + "> got <" + got + ">");
    }

    static void ok(boolean c, String what) { if (!c) throw new AssertionError(what); }

    public static void main(String[] a) throws Exception {
        // The tests check the Turkish labels; testLanguage* switch to English and back.
        pmca.superapp.core.Lang.set(pmca.superapp.core.Lang.TR);
        pmca.superapp.ui.Strings.apply();
        int n = 0, fail = 0;
        for (Method m : ModeTests.class.getDeclaredMethods()) {
            if (!m.getName().startsWith("test")) continue;
            n++;
            resetStatics();
            try {
                m.invoke(null);
                System.out.println("  ok   " + m.getName());
            } catch (java.lang.reflect.InvocationTargetException e) {
                fail++;
                System.out.println("  FAIL " + m.getName() + ": " + e.getCause());
            }
        }
        System.out.println(n + " tests, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    static void resetStatics() {
        SequenceModes.ivInterval = 4; SequenceModes.ivCount = 6; SequenceModes.ivDelay = 0; SequenceModes.ivBuiltin = false;
        SequenceModes.fsCount = 3; SequenceModes.fsStep = 1; SequenceModes.fsSettle = 2; SequenceModes.fsFar = true; SequenceModes.fsSetMf = true;
        SequenceModes.brCount = 0; SequenceModes.brStep = 2; SequenceModes.brShutter = false;
        SequenceModes.buDur = 4; SequenceModes.buRepeat = 0; SequenceModes.buGap = 1;
        SequenceModes.dimScreen = false;
        SequenceModes.ivAtMin = -1; SequenceModes.ivLenrOff = true; SequenceModes.ivCsv = false;
        SequenceModes.ivHolyGrail = false; SequenceModes.ivHgMaxIso = pmca.superapp.core.ExposureRamp.DEFAULT_MAX_ISO_INDEX;
        AstroMode.focalIdx = 0; AstroMode.fIdx = 0; AstroMode.npfRule = true;
    }

    // ---------------------------------------------------------------- tests: key flow

    static void testRecipeEditByKeys() throws Exception {
        TestHost h = new TestHost();
        h.select("Recipe");
        h.keys(Action.ENTER);
        eq("Recipe (renk)", h.nav.top().title, "opened recipe page");
        h.select("Kontrast");
        h.keys(Action.RIGHT, Action.DIAL_CW, Action.RIGHT, Action.RIGHT); // +4 requested, max is 3
        eq("3", h.cam.p.get("contrast"), "contrast clamped at max via keys");
        h.select("Creative Style");
        h.keys(Action.RIGHT);
        eq("neutral", h.cam.p.get("color-mode"), "style cycled");
        h.select("WB kaydırma A-B");
        h.keys(Action.LEFT, Action.LEFT);
        eq("-2", h.cam.p.get("light-balance-for-white-balance"), "AB shift");
        h.keys(Action.MENU);
        eq(1, h.nav.depth(), "back to root");
        h.keys(Action.MENU);
        ok(!h.nav.isVisible(), "MENU at root hides the panel");
        h.keys(Action.LEFT);
        eq("-2", h.cam.p.get("light-balance-for-white-balance"), "keys ignored while hidden");
        h.keys(Action.MENU);
        ok(h.nav.isVisible(), "MENU shows it again");
    }

    static void testProfileSaveAndLoadByKeys() throws Exception {
        TestHost h = new TestHost();
        h.cam.p.put("color-mode", "mono");
        h.cam.p.put("contrast", "2");
        h.select("Profiller");
        h.keys(Action.ENTER);
        h.select("+ Şu anki ayarları kaydet");
        h.keys(Action.ENTER);
        eq(1, h.profiles.size(), "saved");
        h.cam.p.put("color-mode", "standard");
        h.cam.p.put("contrast", "0");
        h.select("Profil 1");
        h.keys(Action.ENTER);
        eq("mono", h.cam.p.get("color-mode"), "loaded style");
        eq("2", h.cam.p.get("contrast"), "loaded contrast");
        h.keys(Action.RIGHT); // actions page
        h.select("Sil");
        h.keys(Action.ENTER);
        eq(0, h.profiles.size(), "deleted");
        eq("Profiller", h.nav.top().title, "back on list");
    }

    static void testSettingsPackSaveAndLoad() throws Exception {
        TestHost h = new TestHost();
        h.cam.p.put("color-mode", "mono");
        h.cam.p.put("exposure-compensation", "-3");
        h.cam.p.put("storage-fmt", "rawjpeg");
        h.select("Profiller");
        h.keys(Action.ENTER);
        h.select("+ Ayar paketi kaydet");
        h.keys(Action.ENTER);
        eq(1, h.packs.size(), "pack saved");
        eq(null, h.packs.packs.get(0).get("storage-fmt"), "quality never in a pack");
        h.cam.p.put("color-mode", "standard");
        h.cam.p.put("exposure-compensation", "0");
        h.cam.p.put("storage-fmt", "raw");
        h.select("Paket: Paket 1");
        h.keys(Action.ENTER);
        eq("mono", h.cam.p.get("color-mode"), "recipe back");
        eq("-3", h.cam.p.get("exposure-compensation"), "EV back");
        eq("raw", h.cam.p.get("storage-fmt"), "quality untouched");
        h.keys(Action.ENTER);
        ok(h.toasts.get(h.toasts.size() - 1).startsWith("Zaten ayarlı"), "second load writes nothing: " + h.toasts);
        h.keys(Action.RIGHT);
        h.select("Sil");
        h.keys(Action.ENTER);
        eq(0, h.packs.size(), "pack deleted");
    }

    static void testStartersSkipUnsupportedValues() throws Exception {
        TestHost h = new TestHost();
        h.select("Profiller");
        h.keys(Action.ENTER);
        h.select("+ Başlangıç tariflerini ekle");
        h.keys(Action.ENTER);
        eq(pmca.superapp.core.Recipes.starters().size(), h.profiles.size(), "starters added");
        h.select("Sıcak Portre"); // "portrait" not supported by this body
        h.keys(Action.ENTER);
        eq("standard", h.cam.p.get("color-mode"), "unsupported style not written");
        eq("2", h.cam.p.get("light-balance-for-white-balance"), "rest applied");
        ok(h.toasts.get(h.toasts.size() - 1).contains("yok"), "warned: " + h.toasts);
    }

    static void testRecipeExtrasByKeys() throws Exception {
        TestHost h = new TestHost();
        h.select("Recipe");
        h.keys(Action.ENTER);
        h.select("Pozlama telafisi");
        h.keys(Action.RIGHT, Action.RIGHT, Action.RIGHT);
        eq("3", h.cam.p.get("exposure-compensation"), "+1 EV");
        eq("+1.0 EV", h.nav.top().selected().value(), "shown in EV");
        Menu.Page recipe = h.nav.top();
        Menu.Item fx = null;
        for (Menu.Item it : recipe.items) if (it.label.equals("Efekt ayarları")) fx = it;
        ok(fx != null && !fx.enabled(), "effect options disabled while effect is off");
        h.select("Picture Effect");
        h.keys(Action.RIGHT);
        eq("toy-camera", h.cam.p.get("picture-effect"), "effect on");
        ok(fx.enabled(), "options enabled for toy-camera");
        h.select("Efekt ayarları");
        h.keys(Action.ENTER);
        eq("Efekt: toy-camera", h.nav.top().title, "options page");
        h.select("Ton");
        h.keys(Action.RIGHT, Action.RIGHT);
        eq("warm", h.cam.p.get("pe-toy-camera-effect"), "tone chosen");
        h.select("Ayar");
        h.keys(Action.LEFT);
        eq("-1", h.cam.p.get("pe-toy-camera-tuning"), "tuning");
        h.keys(Action.MENU);
        h.select("Renk derinliği");
        h.keys(Action.ENTER);
        h.select("Kırmızı");
        h.keys(Action.RIGHT);
        eq("1", h.cam.p.get("color-depth-red"), "red depth");
        eq(1, h.nav.top().items.size(), "only channels the body reports");
    }

    // ---------------------------------------------------------------- tests: 03 §4 additions

    static void testMinShutterByKeys() throws Exception {
        TestHost h = new TestHost();
        h.cam.caps.autoShutterLowLimit = true;
        h.cam.p.put("auto-shutter-low-limit", String.valueOf(CameraMath.MIN_SHUTTER_RAW[18])); // 1/60
        h.keys(Action.ENTER);                       // Recipe
        h.select("ISO AUTO min. enstantane");
        eq("1/60", h.nav.top().selected().value(), "shown as shutter");
        h.keys(Action.LEFT, Action.LEFT, Action.LEFT, Action.LEFT, Action.LEFT, Action.LEFT); // 6 thirds faster
        eq(String.valueOf(CameraMath.MIN_SHUTTER_RAW[12]), h.cam.p.get("auto-shutter-low-limit"), "raw table value written");
        eq("1/250", h.nav.top().selected().value(), "label follows");
        ok(h.cam.touched.contains("auto-shutter-low-limit"), "SessionGuard will restore it");
    }

    static void testMinShutterFollowsFocalLength() throws Exception {
        TestHost h = new TestHost();
        h.cam.caps.autoShutterLowLimit = true;
        h.cam.p.put("auto-shutter-low-limit", String.valueOf(CameraMath.MIN_SHUTTER_RAW[18]));
        h.cam.focalRaw = 50;
        h.keys(Action.ENTER);
        h.select("Odağa göre min. enstantane");
        h.keys(Action.RIGHT, Action.RIGHT, Action.RIGHT);   // Off → -2 → -1 → 1/(1.5·f)
        eq("1/(1.5·f)", h.nav.top().selected().value(), "rule chosen");
        eq(String.valueOf(CameraMath.MIN_SHUTTER_RAW[17]), h.cam.p.get("auto-shutter-low-limit"), "50 mm → 1/75 → 1/80");
        h.cam.focalRaw = 200;
        RecipeMode.onLensChanged(h);                        // zoom listener
        eq(String.valueOf(CameraMath.MIN_SHUTTER_RAW[11]), h.cam.p.get("auto-shutter-low-limit"), "200 mm → 1/300 → 1/320");
        h.cam.focalRaw = 0;
        RecipeMode.onLensChanged(h);
        eq(String.valueOf(CameraMath.MIN_SHUTTER_RAW[11]), h.cam.p.get("auto-shutter-low-limit"), "unknown focal: unchanged");
        h.select("ISO AUTO min. enstantane");
        h.keys(Action.RIGHT);
        h.select("Odağa göre min. enstantane");
        eq("Kapalı", h.nav.top().selected().value(), "hand-set limit ends the focal mode");
        RecipeMode.focalStops = null;
    }

    static void testMinShutterHiddenWhenUnsupported() throws Exception {
        TestHost h = new TestHost();
        h.keys(Action.ENTER);
        for (Menu.Item it : h.nav.top().items) ok(!it.label.startsWith("ISO AUTO"), "hidden without support");
    }

    static final class SaverUi implements pmca.superapp.ui.ScreenSaver.Ui {
        int wakes, unavailable;
        public void onWake() { wakes++; }
        public void onUnavailable() { unavailable++; }
    }

    static void testScreenSaverDarkWakeAndRestore() {
        Clock clk = new Clock();
        Disp d = new Disp();
        SaverUi ui = new SaverUi();
        pmca.superapp.ui.ScreenSaver s = new pmca.superapp.ui.ScreenSaver(clk, d, ui);
        eq(false, s.onKey(), "idle: key not consumed");
        s.start();
        clk.runFor(4000);
        eq(false, d.off, "still lit before 5 s");
        eq(false, s.onKey(), "lit: key not consumed, countdown restarts");
        clk.runFor(4000);
        eq(false, d.off, "countdown restarted");
        clk.runFor(1500);
        eq(true, d.off, "dark after 5 s");
        eq(true, s.onKey(), "dark: key consumed (must not stop the sequence)");
        eq(false, d.off, "woke");
        eq(1, ui.wakes, "status shown");
        clk.runFor(5001);
        eq(true, d.off, "dark again");
        s.stop();
        eq(false, d.off, "stop always turns the screen on");
        clk.runFor(10000);
        eq(false, d.off, "no late off after stop");
    }

    static void testScreenSaverSkipsHdmi() {
        Clock clk = new Clock();
        Disp d = new Disp();
        d.hdmi = true;
        SaverUi ui = new SaverUi();
        pmca.superapp.ui.ScreenSaver s = new pmca.superapp.ui.ScreenSaver(clk, d, ui);
        s.start();
        clk.runFor(6000);
        eq(0, d.offCalls, "HDMI picture kept");
        eq(1, ui.unavailable, "user told");
        eq(false, s.onKey(), "disarmed");
    }

    static void testDimFlagReachesRun() throws Exception {
        TestHost h = new TestHost();
        h.keys(Action.DOWN, Action.DOWN, Action.ENTER); // Interval page (root: Recipe, Profiller, Interval)
        h.select(pmca.superapp.ui.Strings.DIM_SCREEN);
        h.keys(Action.RIGHT);
        eq(true, SequenceModes.dimScreen, "toggled");
        h.select(pmca.superapp.ui.Strings.START);
        h.keys(Action.ENTER);
        eq(true, h.lastDim, "interval runs dimmed");
        h.seq.stop();
        SequenceModes.startBracket(h, h.cam.caps);
        eq(false, h.lastDim, "bracket never dims");
        h.seq.stop();
    }

    static void testHolyGrailKeepsScreenOn() throws Exception {
        TestHost h = new TestHost();
        SequenceModes.dimScreen = true;
        SequenceModes.ivHolyGrail = true;
        SequenceModes.ivInterval = 6; SequenceModes.ivCount = 1;
        SequenceModes.startInterval(h, h.cam.caps);
        eq(false, h.lastDim, "not dimmed with Holy Grail");
        ok(h.toasts.size() == 1 && h.toasts.get(0).contains("ekran açık"), "told why: " + h.toasts);
        h.seq.stop();
        SequenceModes.ivHolyGrail = false;
        SequenceModes.startInterval(h, h.cam.caps);
        eq(true, h.lastDim, "plain interval still dims");
        h.seq.stop();
        SequenceModes.dimScreen = false;
    }

    // ---------------------------------------------------------------- tests: 07 G1-G3 (recipe hardware)

    static void hwCaps(MemCam c) {
        c.caps.rgbMatrix = true;
        c.caps.extraValues.put(pmca.superapp.core.RgbMatrix.K_MODE, Arrays.asList("false", "true"));
        c.p.put(pmca.superapp.core.RgbMatrix.K_MODE, "false");
        c.p.put(pmca.superapp.core.RgbMatrix.K_MATRIX, "0,0,0,0,0,0,0,0,0");
        c.caps.extraValues.put("lens-correction", Arrays.asList("false", "true"));
        c.caps.extraRanges.put("sharpness-gain", new Caps.Range(-7, 7));
        c.p.put("lens-correction", "false");
    }

    static void testMatrixPresetAndCellByKeys() throws Exception {
        TestHost h = new TestHost();
        hwCaps(h.cam);
        h.select("Recipe");
        h.keys(Action.ENTER);
        h.select("Renk matrisi");
        h.keys(Action.ENTER);
        eq("Renk matrisi", h.nav.top().title, "matrix page");
        eq("Kapalı", h.nav.top().items.get(0).value(), "off at start (nine zeros = firmware default)");
        h.select("Hazır ayar");
        h.keys(Action.RIGHT);   // first preset after 'Neutral' (identity is shown while off)
        eq("true", h.cam.p.get(pmca.superapp.core.RgbMatrix.K_MODE), "mode on");
        eq(pmca.superapp.core.RgbMatrix.format(pmca.superapp.core.RgbMatrix.PRESETS[1].m), h.cam.p.get(pmca.superapp.core.RgbMatrix.K_MATRIX), "preset written");
        h.select("Çıkış R ← G");
        h.keys(Action.RIGHT);
        eq(16, pmca.superapp.core.RgbMatrix.parse(h.cam.p.get(pmca.superapp.core.RgbMatrix.K_MATRIX))[1], "one cell, one step");
        ok(h.nav.top().selected().hint().contains("griyi"), "row no longer neutral: " + h.nav.top().selected().hint());
        h.select("Matris");
        h.keys(Action.RIGHT);
        eq("false", h.cam.p.get(pmca.superapp.core.RgbMatrix.K_MODE), "off again");
        ok(h.cam.touched.contains(pmca.superapp.core.RgbMatrix.K_MATRIX), "through write(): restored on exit");
    }

    static void testHardwarePageListsOnlyReportedKeys() throws Exception {
        TestHost h = new TestHost();
        hwCaps(h.cam);
        h.select("Recipe");
        h.keys(Action.ENTER);
        h.select("Gelişmiş (donanım)");
        h.keys(Action.ENTER);
        eq(2, h.nav.top().items.size(), "sharpness gain + lens correction only: " + h.nav.top().items.size());
        h.select("Lens düzeltme (özel)");
        eq("Kapalı", h.nav.top().selected().value(), "booleans read as on/off");
        h.keys(Action.RIGHT);
        eq("true", h.cam.p.get("lens-correction"), "written");
    }

    static void testHardwareItemsHiddenWithoutCaps() throws Exception {
        TestHost h = new TestHost();
        h.select("Recipe");
        h.keys(Action.ENTER);
        for (Menu.Item it : h.nav.top().items) {
            ok(!it.label.equals("Renk matrisi") && !it.label.equals("Gelişmiş (donanım)") && !it.label.equals("WB kaydırma anahtarı"), "hidden: " + it.label);
        }
    }

    static void testWbKeySetToggleRebuildsPage() throws Exception {
        TestHost h = new TestHost();
        h.cam.caps.wbShiftKeys = true;
        h.select("Recipe");
        h.keys(Action.ENTER);
        h.select("WB kaydırma anahtarı");
        h.keys(Action.RIGHT);
        ok(h.cam.wbShiftKeys(), "camera switched");
        eq(pmca.superapp.ui.Strings.RECIPE, h.nav.top().title, "recipe page again");
        eq(2, h.nav.depth(), "rebuilt in place, not stacked");
    }

    static void testRefusedKeyIsToasted() throws Exception {
        TestHost h = new TestHost();
        h.cam.refused.add("contrast=3→2");
        h.select("Recipe");
        h.keys(Action.ENTER);
        h.select("Kontrast");
        h.keys(Action.RIGHT);
        ok(h.toasts.size() > 0 && h.toasts.get(h.toasts.size() - 1).startsWith("Kamera almadı: contrast=3→2"), "toast: " + h.toasts);
    }

    static void testAstroRulesAndTransfer() throws Exception {
        TestHost h = new TestHost();
        h.cam.caps.pictureWidthPx = 6000;
        double npf = AstroMode.maxSeconds(h.cam);            // 16 mm f/2.8 from the lens
        ok(npf > 13 && npf < 14, "NPF " + npf);
        AstroMode.npfRule = false;
        ok(Math.abs(AstroMode.maxSeconds(h.cam) - 500.0 / 24) < 1e-9, "500 rule");
        AstroMode.npfRule = true;
        h.cam.apX100 = 0;                                    // no aperture: 500 rule fallback
        ok(Math.abs(AstroMode.maxSeconds(h.cam) - 500.0 / 24) < 1e-9, "fallback");
        h.cam.apX100 = 280;
        h.cam.focalRaw = 0;                                  // manual lens
        eq(0.0, AstroMode.maxSeconds(h.cam), "needs focal length");
        AstroMode.toBulb(h);
        ok(h.toasts.get(h.toasts.size() - 1).contains("odak"), "asks for focal length");
        AstroMode.focalIdx = java.util.Arrays.binarySearch(new int[]{0, 7, 8, 10, 12, 14}, 14); // 14 mm by hand
        eq(14, AstroMode.FOCAL_MM[AstroMode.focalIdx], "manual focal");
        AstroMode.toBulb(h);                                 // NPF 14 mm f/2.8 ≈ 15.4 s → 15 s
        eq(15, SequenceModes.BULB_S[SequenceModes.buDur], "bulb duration");
        eq(pmca.superapp.ui.Strings.BULB, h.nav.top().title, "bulb page opened");
        AstroMode.toInterval(h);                             // camera 1/60 → 15"
        eq("15\"", CameraMath.formatShutter(h.cam.getShutterSpeed()), "shutter set");
        eq(20, SequenceModes.INTERVAL_S[SequenceModes.ivInterval], "interval ≥ exposure + 2 s");
    }

    static void testAstroFocusFar() throws Exception {
        TestHost h = new TestHost();
        AstroMode.focusFar(h);
        h.clk.runFor(60000);
        eq("manual", h.cam.p.get("focus-mode"), "MF");
        eq(h.cam.focusMax, h.cam.focus, "far end");
        ok(h.finished != null && h.finished.startsWith("ok"), "finished " + h.finished);
    }

    // ---------------------------------------------------------------- tests: clean HDMI

    static final class Disp implements DisplayControl {
        boolean hdmi, graphics = true, refuse, off, refuseOff;
        int offCalls;
        public String activeDevice() { return hdmi ? HDMI : (off ? NONE : PANEL); }
        public boolean hdmiConnected() { return hdmi; }
        public boolean setHdmiGraphics(boolean on) { if (refuse) return false; graphics = on; return true; }
        public void setListener(Listener l) {}
        public boolean setScreenOff(boolean o) {
            if (o && (hdmi || refuseOff)) return false;
            if (o) offCalls++;
            off = o;
            return true;
        }
        public boolean isScreenOff() { return off; }
        public boolean setRollListener(RollListener l) { return false; }
        public void release() { off = false; }
    }

    static final class Layers implements CleanHdmi.Ui {
        boolean hud = true, menu = true, toasts = true, apo = true;
        final List<String> msgs = new ArrayList<String>();
        public void setHudVisible(boolean v) { hud = v; }
        public void setMenuVisible(boolean v) { menu = v; }
        public void setToastsEnabled(boolean v) { toasts = v; }
        public void setAutoPowerOff(boolean e) { apo = e; }
        public void toast(String m) { msgs.add(m); }
    }

    static void testCleanHdmiAutoAndKeys() {
        Disp d = new Disp();
        Layers ui = new Layers();
        CleanHdmi c = new CleanHdmi(ui, d);
        c.onDisplayChanged(true);
        ok(!c.isActive(), "nothing without HDMI");
        d.hdmi = true;
        c.onDisplayChanged(true);
        ok(c.isActive(), "auto on plug-in");
        ok(!ui.hud && !ui.menu && !ui.toasts && !ui.apo, "everything hidden, APO off");
        ok(c.onKey(Action.C1) && c.isActive(), "other keys swallowed");
        ok(c.onKey(Action.MENU), "MENU consumed");
        ok(!c.isActive() && ui.hud && ui.menu && ui.toasts && ui.apo, "restored, menu back");
        c.enter(false);
        d.hdmi = false;
        c.onDisplayChanged(false);
        ok(!c.isActive() && !ui.menu, "unplug exits, menu stays hidden as before");
        c.auto = false;
        d.hdmi = true;
        c.onDisplayChanged(true);
        ok(!c.isActive(), "auto off respected");
    }

    static void testCleanHdmiOnlyAndFallback() {
        Disp d = new Disp();
        Layers ui = new Layers();
        CleanHdmi c = new CleanHdmi(ui, d);
        c.method = CleanHdmi.Method.HDMI_ONLY;
        c.enter(true);
        ok(!d.graphics && ui.hud && ui.menu, "HDMI layer off, LCD UI kept");
        ok(!c.onKey(Action.UP), "LCD menu keeps working");
        c.exit();
        ok(d.graphics, "HDMI layer back on");
        d.refuse = true;
        c.enter(true);
        eq(CleanHdmi.Method.ALL, c.activeMethod(), "falls back to ALL");
        ok(!ui.hud, "hidden in fallback");
    }

    // ---------------------------------------------------------------- tests: sequences

    static void testIntervalSoftware() throws Exception {
        TestHost h = new TestHost();
        SequenceModes.ivInterval = 1;  // 2 s
        SequenceModes.ivCount = 1;     // 5 frames
        SequenceModes.ivDelay = 2;     // 5 s
        h.select("Interval / time-lapse");
        h.keys(Action.ENTER);
        h.select("Başlat");
        h.keys(Action.ENTER);
        h.clk.runFor(60000);
        eq(5, h.cam.log.size(), "5 shots " + h.cam.log);
        ok(h.cam.log.get(0).startsWith("shot t=5000 "), "first after delay: " + h.cam.log.get(0));
        ok(h.cam.log.get(4).startsWith("shot t=13000 "), "no drift: " + h.cam.log.get(4));
        eq("ok: Tamamlandı", h.finished, "finished");
    }

    static void testIntervalStopRunsCleanly() throws Exception {
        TestHost h = new TestHost();
        SequenceModes.ivInterval = 1; SequenceModes.ivCount = 0; // endless
        SequenceModes.startInterval(h, h.cam.caps);
        h.clk.runFor(7000);
        h.seq.stop();
        int n = h.cam.log.size();
        h.clk.runFor(20000);
        eq(n, h.cam.log.size(), "no shots after stop");
        eq("fail: Durduruldu", h.finished, "reported stopped");
    }

    static void testIntervalBuiltin() throws Exception {
        TestHost h = new TestHost();
        h.cam.caps.builtinInterval = true;
        h.cam.caps.builtinIntervalMs.addAll(Arrays.asList(1000, 5000, 10000));
        SequenceModes.ivInterval = 6; // 10 s → nearest supported 10000
        SequenceModes.ivCount = 1;    // 5 frames
        SequenceModes.ivBuiltin = true;
        SequenceModes.startInterval(h, h.cam.caps);
        h.clk.runFor(100000);
        eq("builtin start 10000", h.cam.log.get(0), "started with supported time");
        eq("builtin stop t=50000", h.cam.log.get(1), "stopped after 5 x 10 s");
        eq("ok: Tamamlandı", h.finished, "finished");
    }

    static void testFocusStackStopsAtLensEnd() throws Exception {
        TestHost h = new TestHost();
        SequenceModes.fsCount = 3; // 10 frames
        SequenceModes.fsStep = 4;
        h.cam.focusMax = 62;       // from 50: 54, 58, 62, then refused
        SequenceModes.startFocusStack(h);
        h.clk.runFor(60000);
        eq("manual", h.cam.p.get("focus-mode"), "MF set");
        eq(4, h.cam.log.size(), "stops one frame after the lens end " + h.cam.log);
        ok(h.cam.log.get(3).endsWith("f=62"), h.cam.log.get(3));
        eq("ok: Tamamlandı", h.finished, "ok");
    }

    static void testFocusStackFullRun() throws Exception {
        TestHost h = new TestHost();
        SequenceModes.fsCount = 1; // 5 frames
        SequenceModes.fsStep = 2;
        SequenceModes.fsFar = false;
        SequenceModes.startFocusStack(h);
        h.clk.runFor(60000);
        eq(5, h.cam.log.size(), "5 frames");
        ok(h.cam.log.get(4).endsWith("f=42"), "moved near: " + h.cam.log.get(4));
    }

    static void testBracketEvRestoresBase() throws Exception {
        TestHost h = new TestHost();
        h.cam.p.put("exposure-compensation", "1");
        SequenceModes.brCount = 1; // 5 frames
        SequenceModes.brStep = 2;  // 1 EV = 3 index units
        SequenceModes.startBracket(h, h.cam.caps);
        h.clk.runFor(30000);
        List<String> evs = new ArrayList<String>();
        for (String s : h.cam.log) evs.add(s.replaceAll(".* ev=(-?\\d+).*", "$1"));
        eq(Arrays.asList("1", "-2", "4", "-5", "7"), evs, "EV order around base");
        eq("1", h.cam.p.get("exposure-compensation"), "base restored");
    }

    static void testBracketShutterRestores() throws Exception {
        TestHost h = new TestHost();
        SequenceModes.brShutter = true;
        SequenceModes.brStep = 2; // 1 EV
        SequenceModes.startBracket(h, h.cam.caps);
        h.clk.runFor(30000);
        List<String> ss = new ArrayList<String>();
        for (String s : h.cam.log) ss.add(s.replaceAll(".* ss=(\\S+).*", "$1"));
        eq(Arrays.asList("1/60", "1/125", "1/30"), ss, "shutter order");
        eq(18, h.cam.shutterIdx, "shutter restored");
    }

    static void testBulbNeedsBulbThenRuns() throws Exception {
        TestHost h = new TestHost();
        SequenceModes.startBulb(h);
        eq(null, h.finished, "not started outside BULB");
        ok(h.toasts.get(0).contains("BULB"), "told the user");
        h.select("Bulb zamanlayıcı");
        h.keys(Action.ENTER);
        h.select("Enstantane");
        for (int i = 0; i < 40; i++) h.keys(Action.RIGHT);
        ok(CameraMath.isBulb(h.cam.getShutterSpeed()), "reached BULB with keys");
        SequenceModes.buDur = 1;    // 10 s
        SequenceModes.buRepeat = 2; // 3 frames
        SequenceModes.buGap = 1;    // 2 s
        SequenceModes.startBulb(h);
        pmca.superapp.core.StatusIcons.State st = new pmca.superapp.core.StatusIcons.State();
        h.clk.runFor(4000);
        h.bulb.fill(st, h.clk.now());
        eq(4000L, st.bulbElapsedMs, "HUD timer runs with the exposure");
        eq(10000L, st.bulbTotalMs, "HUD timer total");
        h.clk.runFor(7000); // 10 s exposure ended at 10.1 s, now in the 2 s gap
        ok(!h.bulb.active(), "HUD timer off in the gap");
        h.clk.runFor(109000);
        eq(Arrays.asList("bulb 10000ms", "bulb 10000ms", "bulb 10000ms"), h.cam.log, "three timed exposures");
        ok(!h.bulb.active(), "HUD timer off at the end");
        eq("ok: Tamamlandı", h.finished, "ok");
    }

    static void testBulbStopReleasesShutter() throws Exception {
        TestHost h = new TestHost();
        h.cam.shutterIdx = CameraMath.SHUTTER.length;
        SequenceModes.buDur = 18; // 1 h
        SequenceModes.startBulb(h);
        h.clk.runFor(5000);
        ok(h.cam.held, "holding");
        ok(h.bulb.active(), "HUD timer running");
        h.seq.stop();
        ok(!h.cam.held, "released on stop");
        ok(!h.bulb.active(), "HUD timer stopped with the sequence");
    }

    // ---------------------------------------------------------------- tests: P0 guards (06 §1)

    static TestHost rawOnlyA6000() throws Exception {
        TestHost h = new TestHost();
        h.cam.caps.bodyName = "ILCE-6000";
        h.cam.caps.sdk = 10;
        h.cam.p.put("storage-fmt", "raw");
        SequenceModes.ivInterval = 1; SequenceModes.ivCount = 1; // 2 s, 5 frames
        h.select("Interval / time-lapse");
        h.keys(Action.ENTER);
        h.select("Başlat");
        h.keys(Action.ENTER);
        return h;
    }

    static void testRawOnlyGuardAsksFirst() throws Exception {
        TestHost h = rawOnlyA6000();
        eq(ShotGuard.title(), h.nav.top().title, "asks before shooting");
        eq(ShotGuard.switchLabel(), h.nav.top().selected().label, "cursor on the safe choice");
        h.clk.runFor(30000);
        eq(0, h.cam.log.size(), "no shot while asking");
        eq("raw", h.cam.p.get("storage-fmt"), "quality not changed silently");
    }

    static void testRawOnlyGuardSwitchesThenRuns() throws Exception {
        TestHost h = rawOnlyA6000();
        h.keys(Action.ENTER);
        eq("rawjpeg", h.cam.p.get("storage-fmt"), "switched to RAW+JPEG");
        ok(h.cam.touched.contains("storage-fmt"), "touched, so SessionGuard restores it on exit");
        eq(Strings.INTERVAL, h.nav.top().title, "question page closed");
        h.clk.runFor(60000);
        eq(5, h.cam.log.size(), "then shoots " + h.cam.log);
    }

    static void testRawOnlyGuardCancel() throws Exception {
        TestHost h = rawOnlyA6000();
        h.select(ShotGuard.cancel());
        h.keys(Action.ENTER);
        h.clk.runFor(60000);
        eq(0, h.cam.log.size(), "cancelled");
        eq("raw", h.cam.p.get("storage-fmt"), "untouched");
        ok(!h.cam.touched.contains("storage-fmt"), "nothing to restore");
    }

    static void testRawOnlyGuardAnyway() throws Exception {
        TestHost h = rawOnlyA6000();
        h.select(ShotGuard.anyway());
        h.keys(Action.ENTER);
        h.clk.runFor(60000);
        eq(5, h.cam.log.size(), "user chose to shoot");
        eq("raw", h.cam.p.get("storage-fmt"), "quality kept");
    }

    static void testRawOnlyNoQuestionOnA6500OrJpeg() throws Exception {
        TestHost h = new TestHost();
        h.cam.caps.bodyName = "ILCE-6500"; h.cam.caps.sdk = 16;
        h.cam.p.put("storage-fmt", "raw");
        SequenceModes.ivInterval = 1; SequenceModes.ivCount = 1;
        SequenceModes.startInterval(h, h.cam.caps);
        h.clk.runFor(60000);
        eq(5, h.cam.log.size(), "a6500 shoots directly");
        TestHost j = new TestHost();
        j.cam.caps.bodyName = "ILCE-6000"; j.cam.caps.sdk = 10;
        j.cam.p.put("storage-fmt", "rawjpeg");
        SequenceModes.startInterval(j, j.cam.caps);
        j.clk.runFor(60000);
        eq(5, j.cam.log.size(), "a6000 RAW+JPEG shoots directly");
    }

    // ---------------------------------------------------------------- Holy Grail (pmca-timelapse ramp)

    static void testHolyGrailSunsetLengthensShutterThenIso() throws Exception {
        TestHost h = new TestHost();
        h.cam.shutterIdx = 18;         // 1/60
        h.cam.sunsetEvPerMin = 0.15;   // a real sunset: ~1 EV in 5-10 min
        SequenceModes.ivHolyGrail = true;
        SequenceModes.ivInterval = 6;  // 10 s: shutter may grow to 5 s (half the interval)
        SequenceModes.ivCount = 0;     // endless
        h.select("Interval / time-lapse");
        h.keys(Action.ENTER);
        h.select("Başlat");
        h.keys(Action.ENTER);
        h.clk.runFor(120 * 60000);     // 2 h: 18 EV darker, more than shutter (8.2 EV) + ISO (5 EV) can follow
        h.seq.stop();
        ok(h.cam.meter == null, "meter listener removed on stop");
        double sec = (double) h.cam.getShutterSpeed()[0] / h.cam.getShutterSpeed()[1];
        eq("5\"", CameraMath.formatShutter(h.cam.getShutterSpeed()), "shutter ramped up to half the 10 s interval");
        eq(3200, h.cam.iso, "then ISO up to the default cap");
        for (String w : h.cam.isoWrites) ok(w.endsWith("@5\""), "ISO only after the shutter hit its limit: " + h.cam.isoWrites);
        ok(h.cam.log.size() >= 700, "kept shooting every 10 s: " + h.cam.log.size());
        ok(h.cam.touched.contains("iso-sensitivity"), "ISO written through write path (restored on exit)");
    }

    static void testHolyGrailOffChangesNothing() throws Exception {
        TestHost h = new TestHost();
        SequenceModes.ivInterval = 6; SequenceModes.ivCount = 1;
        SequenceModes.startInterval(h, h.cam.caps);
        h.clk.runFor(5 * 60000);
        ok(h.cam.meter == null, "no meter without Holy Grail");
        eq(18, h.cam.shutterIdx, "shutter untouched");
        eq(5, h.cam.log.size(), "5 shots");
    }

    static void testHolyGrailWithoutMeterStillShoots() throws Exception {
        TestHost h = new TestHost();
        h.cam.meterSupported = false;
        SequenceModes.ivHolyGrail = true;
        SequenceModes.ivInterval = 6; SequenceModes.ivCount = 1;
        SequenceModes.startInterval(h, h.cam.caps);
        h.clk.runFor(5 * 60000);
        eq(5, h.cam.log.size(), "shots continue");
        eq(18, h.cam.shutterIdx, "no ramp without a meter");
        ok(h.cam.log.get(0).length() > 0, "ok");
    }

    // ---------------------------------------------------------------- start time, LENR, LOG.CSV (pmca-timelapse)

    static void testIntervalStartsAtWallClockTime() throws Exception {
        TestHost h = new TestHost();                 // camera clock 18:00:00
        SequenceModes.ivAtMin = 18 * 60 + 30;        // start 18:30
        SequenceModes.ivInterval = 1; SequenceModes.ivCount = 1; // 2 s, 5 frames
        SequenceModes.startInterval(h, h.cam.caps);
        h.clk.runFor(29 * 60000);
        eq(0, h.cam.log.size(), "nothing before 18:30");
        h.clk.runFor(2 * 60000);
        eq(5, h.cam.log.size(), "5 shots after 18:30");
        ok(h.cam.log.get(0).startsWith("shot t=1800000 "), "first exactly at 18:30: " + h.cam.log.get(0));
    }

    static void testStartTimeItemPicksNextFiveMinutes() throws Exception {
        TestHost h = new TestHost();                 // 18:00:00
        h.select("Interval / time-lapse");
        h.keys(Action.ENTER);
        h.select("Başlangıç saati");
        h.keys(Action.ENTER);
        eq("18:10", h.nav.top().selected().value(), "next 5-min mark at least 5 min away");
        h.keys(Action.RIGHT, Action.RIGHT);
        eq("18:20", h.nav.top().selected().value(), "5-min steps");
        h.keys(Action.ENTER);
        eq(Strings.OFF, h.nav.top().selected().value(), "ENTER turns it off");
    }

    static void testLenrTurnedOffForTheRunAndRestored() throws Exception {
        TestHost h = new TestHost();
        h.cam.lenr = Boolean.TRUE;
        h.cam.shutterIdx = 39;                       // 2"
        SequenceModes.ivInterval = 1; SequenceModes.ivCount = 1; // 2 s, 5 frames
        SequenceModes.startInterval(h, h.cam.caps);
        ok(Boolean.FALSE.equals(h.cam.lenr), "off while running");
        h.clk.runFor(60000);
        eq(5, h.cam.log.size(), "all frames");
        ok(Boolean.TRUE.equals(h.cam.lenr), "restored after the run: " + h.cam.lenrWrites);
        ok(h.toasts.toString().contains("NR"), "user told: " + h.toasts);
    }

    static void testLenrLeftOnRaisesTheInterval() throws Exception {
        TestHost h = new TestHost();
        h.cam.lenr = Boolean.TRUE;
        h.cam.shutterIdx = 39;                       // 2": needs 2 x 2 s + 1 s = 5 s
        SequenceModes.ivLenrOff = false;
        SequenceModes.ivInterval = 1; SequenceModes.ivCount = 1;
        SequenceModes.startInterval(h, h.cam.caps);
        h.clk.runFor(60000);
        eq(0, h.cam.lenrWrites.size(), "LENR untouched");
        ok(h.cam.log.get(1).startsWith("shot t=5000 "), "interval raised to 5 s: " + h.cam.log);
    }

    static void testLenrIgnoredForShortShutter() throws Exception {
        TestHost h = new TestHost();
        h.cam.lenr = Boolean.TRUE;                   // 1/60: NR never applies
        SequenceModes.ivInterval = 1; SequenceModes.ivCount = 1;
        SequenceModes.startInterval(h, h.cam.caps);
        h.clk.runFor(60000);
        eq(0, h.cam.lenrWrites.size(), "no change for a short shutter");
    }

    static void testCsvLogWrittenBetweenShots() throws Exception {
        TestHost h = new TestHost();
        SequenceModes.ivCsv = true;
        SequenceModes.ivInterval = 1; SequenceModes.ivCount = 1; // 5 frames
        SequenceModes.startInterval(h, h.cam.caps);
        h.clk.runFor(60000);
        ok(!h.card.isEmpty(), "written");
        ok(!h.shotInFlightAtWrite, "never while a capture is in flight");
        StringBuilder all = new StringBuilder();
        for (String c : h.card) {
            ok(c.startsWith("DARKROOM/LOG.CSV|run_id,slot,"), "file + column header for a new file: " + c);
            all.append(c.substring(c.indexOf('|', c.indexOf('|') + 1) + 1));
        }
        String text = all.toString();
        ok(text.startsWith("# run_id=20261203-180000\n"), "run header with camera-clock run id: " + text);
        ok(text.contains("# lenr=off\n"), "lenr state");
        int fire = 0, done = 0;
        for (String line : text.split("\n")) {
            if (line.contains(",FIRE,")) fire++;
            if (line.contains(",SLOT_DONE,")) done++;
        }
        eq(5, fire, "FIRE rows");
        eq(5, done, "SLOT_DONE rows");
        ok(text.contains("20261203-180000,4,8000,8000,,FIRE,,1/60,100,,,,"), "row format: " + text);
    }
}
