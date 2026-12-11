/*
 * Worker loop adapted from OM-Kamera LiveAnalysis.update / loop
 * (https://github.com/rony-x2/OM-Kamera @ c059200).
 * Copyright (c) 2026 Dennis Deutschkämer. MIT License, see app/licenses/om-kamera.txt.
 * Changes: pause reasons instead of liveVisible(), the worker stops the preview sequence itself,
 * a failure counter that gives up, false colour, no RGB histogram.
 */
package pmca.superapp.ui;

import pmca.superapp.core.Lang;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import pmca.superapp.camera.CameraBackend;
import pmca.superapp.core.LiveAnalysis;

/**
 * Zebra / focus peaking / false colour over the live view. A worker thread pulls JPEG frames from
 * the camera's preview sequence, decodes them at half size (320 px), runs {@link LiveAnalysis} and
 * hands a transparent mask to the HUD; about 3–5 masks a second.
 *
 * It runs only while an aid is on, no pause reason is set (menu open, sequence running, shutter
 * half-pressed, HUD hidden, clean HDMI) and the body has not refused frames. When it pauses, the
 * worker stops the preview sequence itself before leaving, so the camera never captures with a
 * sequence running. ⚠ whether the body's own shutter tolerates a running preview sequence is to
 * be seen on the device; S1 pauses it first.
 */
public final class LiveAssist {
    private static final String TAG = "LiveAssist";
    /** Consecutive refused frames before giving up until the settings change. */
    static final int MAX_FAILURES = 3;
    private static final long FRAME_PERIOD_MS = 200;

    public interface Sink {
        /** Called on the worker thread; null clears the overlay. */
        void onMask(Bitmap mask);
        /** Called on the worker thread once, when the body refuses frames. */
        void onFailed(String why);
    }

    public static final int PAUSE_MENU = 1, PAUSE_SEQUENCE = 2, PAUSE_SHUTTER = 4, PAUSE_HIDDEN = 8;

    private final Sink sink;
    private volatile CameraBackend cam;
    private volatile LiveAnalysis.Settings settings = new LiveAnalysis.Settings();
    private volatile int pause;
    private volatile Thread thread;
    /** The worker actually running (thread is only the wish); cleared when it has stopped the sequence. */
    private volatile Thread worker;
    private volatile String failed;
    private volatile String stat = "";

    public int zebraIdx, peakIdx, peakColorIdx;
    /** LiveAnalysis.MAP_OFF / MAP_FALSE / MAP_EL_ZONE. */
    public int colorMap;

    public LiveAssist(Sink sink) { this.sink = sink; }

    /** Applies zebraIdx / peakIdx / peakColorIdx / colorMap; a change also clears a failure. */
    public synchronized void applySettings() {
        settings = LiveAnalysis.Settings.of(zebraIdx, peakIdx, peakColorIdx, colorMap);
        failed = null;
        update();
    }

    public boolean anyOn() { return settings.any(); }

    public synchronized void attach(CameraBackend cam) {
        this.cam = cam;
        update();
    }

    /** Sets or clears one pause reason. */
    public synchronized void setPaused(int reason, boolean on) {
        int p = on ? (pause | reason) : (pause & ~reason);
        if (p == pause) return;
        pause = p;
        update();
    }

    /**
     * Waits until no worker is left running, i.e. the preview sequence is stopped. Call after setting a
     * pause reason and before the camera shoots. Returns false on timeout.
     */
    public boolean awaitStopped(long waitMs) {
        Thread t = worker;
        if (t == null) return true;
        try { t.join(waitMs); } catch (InterruptedException ignored) {}
        if (t.isAlive()) { Log.w(TAG, "worker still in a frame read after " + waitMs + " ms"); return false; }
        return true;
    }

    /** Stops the worker and waits for it (it stops the preview sequence on its way out). */
    public void shutdown(long waitMs) {
        Thread t;
        synchronized (this) {
            t = worker;
            thread = null;
            cam = null;
        }
        if (t != null) {
            try { t.join(waitMs); } catch (InterruptedException ignored) {}
            if (t.isAlive()) Log.w(TAG, "worker still in a frame read after " + waitMs + " ms");
        }
        sink.onMask(null);
    }

    /** One line for the info page and the diagnostics dump. */
    public String status() {
        if (failed != null) return Lang.t("failed: ", "alınamadı: ") + failed;
        if (!settings.any()) return Lang.t("off", "kapalı");
        if (thread == null) return Lang.t("waiting (", "beklemede (") + pauseText() + ")";
        return stat;
    }

    private String pauseText() {
        if (cam == null) return Lang.t("no camera", "kamera yok");
        StringBuilder b = new StringBuilder();
        if ((pause & PAUSE_MENU) != 0) b.append(Lang.t("menu ", "menü "));
        if ((pause & PAUSE_SEQUENCE) != 0) b.append(Lang.t("sequence ", "sekans "));
        if ((pause & PAUSE_SHUTTER) != 0) b.append(Lang.t("shutter ", "deklanşör "));
        if ((pause & PAUSE_HIDDEN) != 0) b.append(Lang.t("HUD hidden ", "HUD gizli "));
        return b.toString().trim();
    }

    private boolean wanted() { return cam != null && pause == 0 && failed == null && settings.any(); }

    private void update() {
        if (wanted() && thread == null && worker == null) {
            Thread t = new Thread(new Runnable() { public void run() { loop(); } }, "live-assist");
            t.setPriority(Thread.MIN_PRIORITY + 1);
            thread = t;
            worker = t; // set before start, so a quick second update() cannot start another
            t.start();
        } else if (!wanted() && thread != null) {
            thread = null; // the worker sees it, stops the sequence and clears the mask
        }
    }

    private void loop() {
        Thread me = Thread.currentThread();
        CameraBackend c = cam;
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inSampleSize = 2;
        opt.inPreferredConfig = Bitmap.Config.ARGB_8888;
        int[] px = null, luma = null, out = null;
        int failures = 0;
        Log.i(TAG, "on");
        try {
            while (thread == me && c != null) {
                long t0 = System.currentTimeMillis();
                byte[] jpeg;
                try {
                    jpeg = c.liveFrame();
                    failures = 0;
                } catch (RuntimeException e) {
                    if (++failures >= MAX_FAILURES) {
                        giveUp(me, e.getMessage());
                        break;
                    }
                    sleep(300);
                    continue;
                }
                if (jpeg == null) { sleep(100); continue; }
                Bitmap b = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, opt);
                if (b == null) { sleep(100); continue; }
                int w = b.getWidth(), h = b.getHeight();
                if (px == null || px.length != w * h) {
                    px = new int[w * h];
                    luma = new int[w * h];
                    out = new int[w * h];
                }
                b.getPixels(px, 0, w, 0, 0, w, h);
                b.recycle();
                LiveAnalysis.analyse(px, luma, out, w, h, settings);
                Bitmap m = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
                if (thread != me) { m.recycle(); break; }
                sink.onMask(m); // HudView.setLiveMask recycles the previous mask on the UI thread
                long ms = System.currentTimeMillis() - t0;
                stat = w + "×" + h + ", " + ms + Lang.t(" ms/frame, ", " ms/kare, ") + (jpeg.length / 1024) + " KB";
                long rest = FRAME_PERIOD_MS - ms;
                if (rest > 0) sleep(rest);
            }
        } catch (Throwable t) {
            Log.e(TAG, "loop", t);
            giveUp(me, t.getClass().getSimpleName());
        } finally {
            try { if (c != null) c.stopLiveFrames(); } catch (Throwable t) { Log.w(TAG, "stopLiveFrames: " + t); }
            sink.onMask(null);
            synchronized (this) {
                if (worker == me) worker = null;
                if (thread == me) thread = null;
                update(); // resumed while we were leaving
            }
            Log.i(TAG, "off");
        }
    }

    private void giveUp(Thread me, String why) {
        synchronized (this) {
            failed = why == null ? "?" : why;
            if (thread == me) thread = null;
        }
        Log.w(TAG, "giving up: " + failed);
        sink.onFailed(failed);
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }
}
