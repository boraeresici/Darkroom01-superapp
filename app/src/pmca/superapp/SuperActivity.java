package pmca.superapp;

import pmca.superapp.core.Lang;
import pmca.superapp.core.LiveAnalysis;
import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import pmca.superapp.camera.CameraBackend;
import pmca.superapp.core.ProfileStore;
import pmca.superapp.core.Sequencer;
import pmca.superapp.core.SessionGuard;
import pmca.superapp.core.StatusIcons;
import pmca.superapp.platform.CardStatus;
import pmca.superapp.modes.Host;
import pmca.superapp.modes.Modes;
import pmca.superapp.modes.RecipeMode;
import pmca.superapp.platform.DisplayControl;
import pmca.superapp.platform.FakeDisplay;
import pmca.superapp.platform.Platform;
import pmca.superapp.ui.CleanHdmi;
import pmca.superapp.ui.FakePreviewView;
import pmca.superapp.ui.HudView;
import pmca.superapp.ui.KeyMap;
import pmca.superapp.ui.LiveAssist;
import pmca.superapp.ui.Menu;
import pmca.superapp.ui.MenuView;
import pmca.superapp.ui.Navigator;
import pmca.superapp.ui.ScreenSaver;
import pmca.superapp.ui.Strings;
import pmca.superapp.ui.Theme;

import java.io.File;
import java.util.Map;
import java.util.Set;

/**
 * The single activity. Layers: live view (SurfaceView on a body, FakePreviewView elsewhere),
 * HudView, MenuView.
 *
 * Lifecycle (00_on_kontrol §3):
 *   onResume: open camera → undo a crashed session if a backup exists → snapshot → direct shutter.
 *   onPause:  stop any sequence → restore touched keys unless "keep on exit" → release camera.
 */
public final class SuperActivity extends Activity implements Host, SurfaceHolder.Callback {
    static final String TAG = "SuperApp";

    private final Handler handler = new Handler();
    private final Sequencer.Clock clock = new Sequencer.Clock() {
        public long now() { return SystemClock.uptimeMillis(); }
        public void post(Runnable r, long d) { handler.postDelayed(r, d); }
        public void cancel(Runnable r) { handler.removeCallbacks(r); }
    };
    private final Sequencer seq = new Sequencer(clock);

    private CameraBackend cam;
    private KeyMap keys;
    private SessionGuard guard;
    private ProfileStore profiles;
    private pmca.superapp.core.SettingsPack.Store packs;
    private SharedPreferences prefs;
    private SurfaceView surface;
    private FakePreviewView fakePreview;
    private HudView hud;
    private MenuView menu;
    private Navigator nav;
    private boolean hudVisible = true;
    private DisplayControl display;
    private CleanHdmi clean;
    private boolean surfaceReady;
    private ScreenSaver saver;
    private View dimView;
    private boolean rollSupported;
    private Integer lastRoll;
    private LiveAssist assist;
    /** How long a shutter key keeps the live assist (and its preview sequence) paused. */
    private static final long SHUTTER_PAUSE_MS = 3000;
    /** Longest wait for the live-assist worker to stop its preview sequence before the camera shoots or closes. */
    private static final long ASSIST_STOP_WAIT_MS = 1500;
    // HUD status icons (prd/10 D-9): camera fields on key / menu changes, card and battery on a slow poll.
    private final StatusIcons.State iconState = new StatusIcons.State();
    private final StatusIcons.BulbTimer bulbTimer = new StatusIcons.BulbTimer();
    private String iconSig = "";
    private int iconTicks;
    /** Icon tick; card and battery are read every {@link #ICON_POLL_TICKS} ticks. */
    private static final long ICON_TICK_MS = StatusIcons.BLINK_MS;
    private static final int ICON_POLL_TICKS = 10;
    private final Runnable iconTick = new Runnable() {
        public void run() {
            updateIcons(iconTicks++ % ICON_POLL_TICKS == 0);
            handler.postDelayed(this, ICON_TICK_MS);
        }
    };
    private final Runnable resumeAfterShutter = new Runnable() {
        public void run() { if (assist != null) assist.setPaused(LiveAssist.PAUSE_SHUTTER, false); }
    };

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        installScreenOnCrashHandler();

        prefs = getSharedPreferences("superapp", MODE_PRIVATE);
        Lang.set(prefs.getString("lang", Lang.EN)); // English unless Turkish was chosen
        Strings.apply();
        profiles = new ProfileStore(new File(getFilesDir(), "profiles.txt"));
        packs = new pmca.superapp.core.SettingsPack.Store(new File(getFilesDir(), "packs.txt"));
        guard = new SessionGuard(new File(getFilesDir(), "session_backup.txt"));
        keys = new KeyMap(Platform.isSony());

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        ViewGroup.LayoutParams full = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.FILL_PARENT, ViewGroup.LayoutParams.FILL_PARENT);
        if (Platform.isSony()) {
            surface = new SurfaceView(this);
            surface.getHolder().setType(SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS);
            surface.getHolder().addCallback(this);
            root.addView(surface, full);
        } else {
            fakePreview = new FakePreviewView(this);
            root.addView(fakePreview, full);
        }
        hud = new HudView(this);
        hud.grid = prefs.getBoolean("grid", true);
        hud.gridCustom = prefs.getBoolean("gridCustom", false);
        if (hud.gridCustom) hud.customGrid = loadGrid();
        hud.frame = prefs.getInt("frame", 0);
        hud.histogram = prefs.getBoolean("hist", true);
        hud.level = prefs.getBoolean("level", true);
        Theme.setRed(prefs.getBoolean("red", false));
        root.addView(hud, full);
        assist = new LiveAssist(new LiveAssist.Sink() {
            public void onMask(final android.graphics.Bitmap m) {
                handler.post(new Runnable() { public void run() { hud.setLiveMask(m); } });
            }
            public void onFailed(final String why) {
                handler.post(new Runnable() { public void run() { toast(Lang.t("No live frames, zebra/peaking off: ", "Canlı kare alınamadı, zebra/peaking kapalı: ") + why); } });
            }
        });
        assist.zebraIdx = prefs.getInt("zebra", 0);
        assist.peakIdx = prefs.getInt("peak", 0);
        assist.peakColorIdx = prefs.getInt("peakColor", 0);
        // 0.6: "colorMap" (off / false colour / EL Zone) replaces the "falseColor" switch.
        assist.colorMap = prefs.getInt("colorMap", prefs.getBoolean("falseColor", false) ? LiveAnalysis.MAP_FALSE : LiveAnalysis.MAP_OFF);
        assist.applySettings();
        menu = new MenuView(this);
        root.addView(menu, full);
        // FakeBackend only: stands in for the panel being switched off.
        dimView = new View(this);
        dimView.setBackgroundColor(0xFF000000);
        dimView.setVisibility(View.GONE);
        root.addView(dimView, full);
        nav = new Navigator(new Navigator.View() {
            public void show(Menu.Page p) { menu.show(p); }
            public void setPanelVisible(boolean v) { menu.setPanelVisible(v); }
        });
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Platform.notifyAppInfo(this);
        cam = Platform.createBackend(this);
        try {
            cam.open();
        } catch (RuntimeException e) {
            Log.e(TAG, "open failed", e);
            toast(Lang.t("Camera could not open: ", "Kamera açılamadı: ") + e.getMessage());
            return;
        }
        try { cam.setWbShiftKeys(prefs.getBoolean("wbShiftKeys", false)); } catch (RuntimeException e) { Log.w(TAG, "wbShiftKeys: " + e); }
        int recovered = guard.recoverCrashedSession(writer());
        guard.begin(writer());
        if (recovered > 0) toast(Lang.t("Previous session restored (", "Önceki oturum geri yüklendi (") + recovered + Lang.t(" settings)", " ayar)"));
        if (surfaceReady) cam.attachPreview(surface.getHolder());
        try { cam.setDirectShutter(true); } catch (RuntimeException e) { Log.w(TAG, "directShutter: " + e); }
        cam.setHistogramListener(new CameraBackend.HistogramListener() {
            public void onHistogram(final short[] y) {
                handler.post(new Runnable() { public void run() { hud.setHistogram(y); } });
            }
        });
        cam.setLensListener(new Runnable() { public void run() { RecipeMode.onLensChanged(SuperActivity.this); refresh(); } });
        nav.reset(Modes.root(this));
        nav.setVisible(true);
        assist.setPaused(LiveAssist.PAUSE_MENU, true);
        assist.setPaused(LiveAssist.PAUSE_SEQUENCE, false);
        assist.setPaused(LiveAssist.PAUSE_SHUTTER, false);
        assist.attach(cam);
        updateStatus();
        updateFakePreview();
        startDisplay();
        iconTicks = 0;
        handler.removeCallbacks(iconTick);
        handler.post(iconTick);
    }

    private void startDisplay() {
        display = Platform.createDisplay(this);
        if (display instanceof FakeDisplay) {
            ((FakeDisplay) display).setDimmer(new FakeDisplay.Dimmer() {
                public void dim(boolean dark) { dimView.setVisibility(dark ? View.VISIBLE : View.GONE); }
            });
        }
        // A previous run that died while dark (03 §4.2): never start with the panel off.
        if (DisplayControl.NONE.equals(display.activeDevice())) {
            Log.w(TAG, "display was NONE at start, switching back on");
            display.setScreenOff(false);
        }
        saver = new ScreenSaver(clock, display, new ScreenSaver.Ui() {
            public void onWake() { toast(Lang.t("Screen on for ", "Ekran ") + (ScreenSaver.OFF_AFTER_MS / 1000) + Lang.t(" s", " sn açık") + batteryText()); }
            public void onUnavailable() { toast(Lang.t("Could not dim the screen (HDMI, or the body refused)", "Ekran karartılamadı (HDMI ya da gövde reddetti)")); }
        });
        lastRoll = null;
        rollSupported = display.setRollListener(new DisplayControl.RollListener() {
            public void onRoll(int v) { lastRoll = v; hud.setRoll(v); }
        });
        if (!rollSupported) hud.setRoll(null);
        clean = new CleanHdmi(new CleanHdmi.Ui() {
            public void setHudVisible(boolean v) {
                hud.setVisibility(v && hudVisible ? View.VISIBLE : View.INVISIBLE);
                assist.setPaused(LiveAssist.PAUSE_HIDDEN, !(v && hudVisible));
            }
            public void setMenuVisible(boolean v) { nav.setVisible(v); refresh(); }
            public void setToastsEnabled(boolean v) { menu.setToastsEnabled(v); }
            public void setAutoPowerOff(boolean enabled) { Platform.setAutoPowerOff(SuperActivity.this, enabled); }
            public void toast(String msg) { SuperActivity.this.toast(msg); }
        }, display);
        clean.method = CleanHdmi.Method.values()[Math.min(1, Math.max(0, prefs.getInt("cleanMethod", 0)))];
        clean.auto = prefs.getBoolean("cleanAuto", true);
        display.setListener(new DisplayControl.Listener() {
            public void onDisplayChanged(String device) {
                Log.i(TAG, "display -> " + device);
                if (clean != null) clean.onDisplayChanged(nav.isVisible());
            }
        });
        clean.onDisplayChanged(nav.isVisible()); // already plugged in at start
    }

    private void stopDisplay() {
        if (saver != null) saver.stop();
        saver = null;
        if (dimView != null) dimView.setVisibility(View.GONE);
        if (clean != null) clean.exit();
        if (display != null) display.release();
        clean = null;
        display = null;
    }

    @Override
    protected void onPause() {
        shutdownCamera();
        super.onPause();
    }

    /** Idempotent: safe from onPause and from the exit item. */
    private void shutdownCamera() {
        if (cam == null) return;
        handler.removeCallbacks(resumeAfterShutter);
        handler.removeCallbacks(iconTick);
        assist.shutdown(ASSIST_STOP_WAIT_MS); // stops the preview sequence before anything else
        if (seq.isRunning()) seq.stop();
        card.close(); // after the sequence's cleanup queued its last rows
        stopDisplay();
        try {
            int n = guard.end(writer(), keepOnExit());
            Log.i(TAG, "session end, keep=" + keepOnExit() + ", restored " + n + " keys");
        } catch (RuntimeException e) {
            Log.e(TAG, "restore failed", e);
        }
        try { cam.setHistogramListener(null); } catch (RuntimeException ignored) {}
        cam.close();
        cam = null;
        Platform.setAutoPowerOff(this, true);
    }

    public void exitApp() {
        shutdownCamera();
        Platform.exit(this);
    }

    private SessionGuard.Writer writer() {
        final CameraBackend c = cam;
        return new SessionGuard.Writer() {
            public String flatten() { return c.flatten(); }
            public Set<String> touchedKeys() { return c.touchedKeys(); }
            public int write(Map<String, String> kv) { return c.write(kv); }
        };
    }

    // ---------------------------------------------------------------- surface (body only)

    public void surfaceCreated(SurfaceHolder holder) {
        surfaceReady = true;
        if (cam != null) cam.attachPreview(holder);
    }

    public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {}

    public void surfaceDestroyed(SurfaceHolder holder) { surfaceReady = false; }

    // ---------------------------------------------------------------- keys

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        KeyMap.Action a = keys.map(event);
        if (a == null) {
            if (event.getRepeatCount() == 0) Log.i(TAG, keys.noteUnknown(event.getScanCode(), keyCode));
            if (keyCode == KeyEvent.KEYCODE_BACK && !Platform.isSony()) { handle(KeyMap.Action.MENU); return true; }
            return super.onKeyDown(keyCode, event);
        }
        Log.d(TAG, "key " + a + " scan=" + event.getScanCode() + " code=" + keyCode);
        // Shutter keys belong to the body (direct shutter) unless a sequence is running. The live assist
        // steps aside first: its preview sequence is stopped while the body focuses and shoots (⚠ timing).
        if ((a == KeyMap.Action.S1 || a == KeyMap.Action.S2) && !seq.isRunning()) {
            if (assist != null) {
                assist.setPaused(LiveAssist.PAUSE_SHUTTER, true);
                handler.removeCallbacks(resumeAfterShutter);
                handler.postDelayed(resumeAfterShutter, SHUTTER_PAUSE_MS);
            }
            return super.onKeyDown(keyCode, event);
        }
        if (event.getRepeatCount() > 0 && !isRepeatable(a)) return true;
        handle(a);
        return true;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        KeyMap.Action a = keys.map(event);
        if (a == null || ((a == KeyMap.Action.S1 || a == KeyMap.Action.S2) && !seq.isRunning())) return super.onKeyUp(keyCode, event);
        return true;
    }

    private static boolean isRepeatable(KeyMap.Action a) {
        return a == KeyMap.Action.UP || a == KeyMap.Action.DOWN || a == KeyMap.Action.LEFT || a == KeyMap.Action.RIGHT;
    }

    void handle(KeyMap.Action a) {
        if (cam == null) { if (a == KeyMap.Action.EXIT || a == KeyMap.Action.MENU) exitApp(); return; }
        if (a == KeyMap.Action.SIM_TILT_LEFT || a == KeyMap.Action.SIM_TILT_RIGHT) {
            if (display instanceof FakeDisplay) ((FakeDisplay) display).tilt(a == KeyMap.Action.SIM_TILT_LEFT ? -1 : 1);
            return;
        }
        if (seq.isRunning()) {
            if (saver != null && saver.onKey()) return; // a key on a dark screen only wakes it
            if (a == KeyMap.Action.MENU || a == KeyMap.Action.ENTER || a == KeyMap.Action.DELETE) seq.stop();
            return;
        }
        if (clean != null && clean.onKey(a)) return;
        switch (a) {
            case SIM_HDMI: if (display instanceof FakeDisplay) ((FakeDisplay) display).toggleHdmi(); return;
            case C1: hud.grid = !hud.grid; savePrefs(); hud.invalidate(); return;
            case C2: hud.frame = (hud.frame + 1) % HudView.FRAMES.length; savePrefs(); hud.invalidate(); toast(Lang.t("Frame: ", "Çerçeve: ") + HudView.frameName(hud.frame)); return;
            case DISP:
                hudVisible = !hudVisible;
                hud.setVisibility(hudVisible ? View.VISIBLE : View.INVISIBLE);
                assist.setPaused(LiveAssist.PAUSE_HIDDEN, !hudVisible);
                return;
            case EXIT: exitApp(); return;
            default: break;
        }
        boolean wasVisible = nav.isVisible();
        nav.handle(a);
        if (wasVisible && !nav.isVisible()) toast(keys.liveHint());
        refresh();
    }

    private void setMenuVisible(boolean v) {
        nav.setVisible(v);
        if (!v) toast(keys.liveHint());
        refresh();
    }

    /** Hides the menu panel (live view with HUD). */
    public void showLive() { setMenuVisible(false); }


    // ---------------------------------------------------------------- Host

    public CameraBackend camera() { return cam; }

    public ProfileStore profiles() { return profiles; }

    public pmca.superapp.core.SettingsPack.Store packs() { return packs; }

    /** DARKROOM/GRID.TXT on the card, read now (the user edits it on a computer). */
    public pmca.superapp.core.GridSpec loadGrid() {
        return pmca.superapp.core.GridSpec.load(new File(android.os.Environment.getExternalStorageDirectory(), pmca.superapp.core.GridSpec.FILE));
    }

    public void settingsWritten() {
        guard.noteWrites(writer());
        updateFakePreview();
    }

    public void push(Menu.Page p) { nav.push(p); }

    public void pop() { nav.pop(); }

    public void refresh() {
        if (assist != null) assist.setPaused(LiveAssist.PAUSE_MENU, nav.isVisible());
        menu.invalidate();
        updateStatus();
    }

    public void toast(String msg) {
        Log.i(TAG, "toast: " + msg);
        menu.toast(msg, 2500);
    }

    public void run(String title, Sequencer.Program program, long stepTimeoutMs, boolean dimScreen) {
        final String t = title;
        assist.setPaused(LiveAssist.PAUSE_SEQUENCE, true);
        if (!assist.awaitStopped(ASSIST_STOP_WAIT_MS)) Log.w(TAG, "live assist did not stop before the sequence");
        setMenuVisible(false);
        try { cam.setDirectShutter(false); } catch (RuntimeException e) { Log.w(TAG, "directShutter off: " + e); }
        Platform.setAutoPowerOff(this, false);
        seq.stepTimeout(stepTimeoutMs).start(program, new Sequencer.Listener() {
            public void onProgress(int index, int total, String label) {
                hud.setBig(total > 0 ? (Math.min(index + 1, total) + " / " + total) : String.valueOf(index + 1),
                        t + " · " + label + "   (" + Strings.RUNNING_HINT + ")");
            }
            public void onFinished(boolean ok, String message) {
                if (saver != null) saver.stop();
                hud.setBig(null, null);
                settingsWritten();
                if (cam != null) {
                    try { cam.setDirectShutter(true); } catch (RuntimeException e) { Log.w(TAG, "directShutter on: " + e); }
                }
                Platform.setAutoPowerOff(SuperActivity.this, true);
                toast(t + ": " + message);
                setMenuVisible(true);
                assist.setPaused(LiveAssist.PAUSE_SEQUENCE, false);
            }
        });
        if (dimScreen && saver != null && seq.isRunning()) saver.start();
    }

    public CleanHdmi clean() { return clean; }

    public void enterClean() { if (clean != null) clean.enter(nav.isVisible()); }

    public void saveCleanPrefs() {
        if (clean == null) return;
        prefs.edit().putInt("cleanMethod", clean.method.ordinal()).putBoolean("cleanAuto", clean.auto).commit();
    }

    public boolean hdmiConnected() { return display != null && display.hdmiConnected(); }

    private final pmca.superapp.platform.CardWriter card = new pmca.superapp.platform.CardWriter();

    public pmca.superapp.core.WallTime wallNow() { return Platform.wallClock().now(); }

    public long uptimeMs() { return clock.now(); }

    public void appendCard(String relPath, String firstLineIfNew, String text) { card.append(relPath, firstLineIfNew, text); }

    /**
     * DARKROOM/CAPS-<MODEL>.TXT for the device session: our view (Caps, keys, clock, quirks) first,
     * then the read-only Sony API probe. Runs on the UI thread on purpose: written as it goes.
     */
    public void dumpDiagnostics() {
        if (cam == null || seq.isRunning()) return;
        pmca.superapp.camera.Caps c = cam.caps();
        pmca.superapp.platform.DumpFile f = new pmca.superapp.platform.DumpFile(
                "DARKROOM/" + pmca.superapp.core.CapsFormat.capsFileName(c.bodyName), true);
        pmca.superapp.core.WallTime wall = wallNow();
        f.line("# " + Strings.APP + " " + Modes.appVersion(this) + " diagnostics");
        f.line("# wall=" + wall.format("yyyy-MM-dd HH:mm:ss") + " clock=" + wall.source + " utc_offset_min=" + wall.utcOffsetMinutes());
        f.line("Build.MODEL = " + android.os.Build.MODEL + ", DEVICE = " + android.os.Build.DEVICE
                + ", RELEASE = " + android.os.Build.VERSION.RELEASE + ", SDK = " + android.os.Build.VERSION.SDK_INT
                + ", INCREMENTAL = " + android.os.Build.VERSION.INCREMENTAL);
        f.line("");
        f.line("== Darkroom view");
        f.line("caps: " + c.summary());
        f.line("focusShift allowed=" + c.focusShift + " bodyReports=" + c.focusShiftReported + " step=" + c.focusShiftStep
                + " focus-drive-supported=" + c.focusDriveParam + " max-focus-drive-speed=" + c.maxFocusDriveSpeedParam);
        f.line("expComp=" + c.expComp + " step=" + c.expCompStep + " bulb=" + c.bulb + " builtinInterval=" + c.builtinInterval
                + " " + c.builtinIntervalMs + " autoShutterLowLimit=" + c.autoShutterLowLimit + " pictureWidthPx=" + c.pictureWidthPx);
        f.line("colorModes=" + c.colorModes);
        f.line("pictureEffects=" + c.pictureEffects);
        f.line("whiteBalances=" + c.whiteBalances + " droModes=" + c.droModes);
        f.line("extraRanges=" + c.extraRanges + " extraValues=" + c.extraValues);
        f.line("iso=" + cam.getIso() + " longExposureNr=" + cam.longExposureNr() + " shutter="
                + pmca.superapp.camera.CameraMath.formatShutter(cam.getShutterSpeed()) + " focalRaw=" + cam.focalLengthRaw()
                + " apertureX100=" + cam.apertureX100() + " inhibition=" + cam.inhibition());
        f.line("rawOnlyRisk=" + pmca.superapp.core.BodyQuirks.rawOnlyRisk(c.bodyName, c.sdk,
                cam.debugParams().get(pmca.superapp.core.BodyQuirks.STORAGE_FMT)));
        f.line("keys: mapped=" + keys.mappedScanCodes() + " iso=" + keys.isoScanCode() + " unknown=" + keys.unknownSummary());
        f.line("liveAssist: " + assist.status());
        f.line("roll: supported=" + rollSupported + " last=" + lastRoll + " display=" + (display == null ? "?" : display.activeDevice()));
        // BODIES F0: what porting to another body needs, in one place.
        f.line("");
        f.line("== Porting (docs/BODIES.md)");
        f.line("body: " + pmca.superapp.core.BodyList.describe(c.bodyName));
        f.line("sensor: width=" + c.sensorWidthMm + " mm known=" + c.sensorKnown + " pixelPitch=" + c.pixelPitchUm() + " um");
        try {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            f.line("screen: metrics=" + dm.widthPixels + "x" + dm.heightPixels + " density=" + dm.density
                    + " xdpi=" + dm.xdpi + " ydpi=" + dm.ydpi + " hud=" + hud.getWidth() + "x" + hud.getHeight());
        } catch (Throwable t) {
            f.line("screen !! " + t);
        }
        f.line("display: active=" + (display == null ? "?" : display.activeDevice())
                + " (dump again with the eye at the finder: FINDER here means the body has one)");
        f.line("live hint: " + keys.liveHint());
        for (String k : keys.keyTable()) f.line("key " + k);
        for (String l : pmca.superapp.core.CapsFormat.paramsMatching(cam.debugParams(),
                "bulb", "exposure-mode", "scene-mode", "shutter-speed", "finder", "evf", "panel", "storage-fmt")) {
            f.line("param " + l);
        }
        f.sync();
        cam.dumpCaps(f);
        f.line("");
        f.line("== end");
        f.sync();
        toast(f.error() == null ? Lang.t("Saved: ", "Kaydedildi: ") + f.path() : Lang.t("Could not write: ", "Yazılamadı: ") + f.error().getMessage());
    }

    public boolean keepOnExit() { return prefs.getBoolean("keep", false); }

    public void setKeepOnExit(boolean keep) { prefs.edit().putBoolean("keep", keep).commit(); }

    public void setWbShiftKeys(boolean shiftKeys) {
        prefs.edit().putBoolean("wbShiftKeys", shiftKeys).commit();
        if (cam != null) cam.setWbShiftKeys(shiftKeys);
    }

    // ---------------------------------------------------------------- display settings (Modes.display)

    public HudView hud() { return hud; }

    public KeyMap keyMap() { return keys; }

    public LiveAssist liveAssist() { return assist; }

    /** Switches the UI language and rebuilds the menu from the root, back on the Display page. */
    public void setLanguage(String code) {
        if (code.equals(Lang.code())) return;
        Lang.set(code);
        Strings.apply();
        prefs.edit().putString("lang", Lang.code()).commit();
        nav.reset(Modes.root(this));
        nav.push(Modes.display(this));
        refresh();
    }

    public void savePrefs() {
        prefs.edit().putBoolean("grid", hud.grid).putBoolean("gridCustom", hud.gridCustom).putInt("frame", hud.frame)
                .putBoolean("hist", hud.histogram).putBoolean("red", Theme.isRed())
                .putBoolean("level", hud.level)
                .putInt("zebra", assist.zebraIdx).putInt("peak", assist.peakIdx)
                .putInt("peakColor", assist.peakColorIdx).putInt("colorMap", assist.colorMap).commit();
    }

    public boolean rollSupported() { return rollSupported; }

    public Integer lastRoll() { return lastRoll; }

    /** "  ·  pil %NN" from the sticky battery broadcast (API 1); empty if unknown. */
    private String batteryText() {
        int pct = batteryPct();
        return pct < 0 ? "" : Lang.t("  ·  battery %", "  ·  pil %") + pct;
    }

    /** 0…100 from the sticky battery broadcast (API 1), -1 if unknown. */
    private int batteryPct() {
        try {
            android.content.Intent b = registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
            if (b == null) return -1;
            int level = b.getIntExtra("level", -1), scale = b.getIntExtra("scale", 100);
            return level < 0 ? -1 : Math.min(100, 100 * level / Math.max(1, scale));
        } catch (RuntimeException e) {
            return -1;
        }
    }

    public StatusIcons.BulbTimer bulbTimer() { return bulbTimer; }

    /**
     * Recomputes the status icons; poll = also read the card (StatFs) and battery. No camera call here:
     * focus / storage-fmt come from {@link #updateStatus}. Pushes to the HUD only when something changed,
     * or every tick while an icon blinks.
     */
    private void updateIcons(boolean poll) {
        if (poll) {
            CardStatus.read(iconState);
            iconState.battery = batteryPct();
        }
        iconState.writing = card.busy();
        bulbTimer.fill(iconState, clock.now());
        java.util.List<StatusIcons.Icon> l = StatusIcons.compute(iconState);
        String sig = l.toString();
        if (!sig.equals(iconSig) || StatusIcons.anyBlink(l)) {
            iconSig = sig;
            hud.setIcons(l);
        }
    }

    /**
     * If the app dies while the panel is switched off, turn it back on before the process goes
     * (03 §4.2). The next start also checks for DEVICE_ID_NONE.
     */
    private void installScreenOnCrashHandler() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                try { if (display != null && display.isScreenOff()) display.setScreenOff(false); } catch (Throwable ignored) {}
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }

    private void updateStatus() {
        if (cam == null) return;
        // Focus mode and quality for the icons: one parameter read per key / menu change, only while the
        // menu is open (the live assist's preview sequence is paused then) and never mid-sequence.
        if (!seq.isRunning() && nav.isVisible()) cam.readStatus(iconState);
        Menu.Page p = nav.top();
        hud.setStatus(cam.name() + (p != null && nav.isVisible() ? "  ·  " + p.title : "")
                + (keepOnExit() ? Lang.t("  ·  keep", "  ·  kalıcı") : ""));
    }

    private void updateFakePreview() {
        if (fakePreview != null && cam != null) fakePreview.setRecipe(cam.readRecipe());
    }
}
