/*
 * Preview-sequence frame grabber adapted from OM-Kamera LiveView.frame / stop
 * (https://github.com/rony-x2/OM-Kamera @ c059200).
 * Copyright (c) 2026 Dennis Deutschkämer. MIT License, see app/licenses/om-kamera.txt.
 * Changes: errors are thrown to the caller, a closed flag stops restarts after close(), no idle timer
 * (the live-assist thread stops it itself).
 */
package pmca.superapp.camera;

import android.util.Log;

import com.sony.scalar.hardware.CameraEx;
import com.sony.scalar.hardware.CameraSequence;
import com.sony.scalar.hardware.DeviceBuffer;
import com.sony.scalar.hardware.DeviceMemory;

import java.nio.ByteBuffer;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * JPEG frames of the live view from a preview sequence (format 256 = JPEG, encoded by the camera).
 * a6000: seen working in OM-Kamera, webcontrol and the double-exposure probe (640×424, ~30 KB,
 * ~5 fps). a6500: untested ⚠. getPreviewSequenceFrames blocks, so this runs on a worker thread.
 * One lock covers start / read / stop, so close() does not release the camera under a running read;
 * close() waits for it at most {@link #CLOSE_WAIT_MS} so a read that never returns cannot hang the UI.
 */
final class SonyLiveFrames {
    private static final String TAG = "SonyLive";
    private static final int MAX_KB = 100;

    static final long CLOSE_WAIT_MS = 1500;

    private final ByteBuffer buffer = ByteBuffer.allocateDirect(MAX_KB * 1024);
    private final ReentrantLock lock = new ReentrantLock();
    private CameraSequence sequence;
    private volatile CameraEx cam;

    void attach(CameraEx cam) { this.cam = cam; }

    byte[] frame() {
        lock.lock();
        try {
            return frameLocked();
        } finally {
            lock.unlock();
        }
    }

    private byte[] frameLocked() {
        if (cam == null) return null;
        try {
            if (sequence == null) {
                sequence = CameraSequence.open(cam);
                CameraSequence.Options o = new CameraSequence.Options();
                o.setOption("PREVIEW_FRAME_RATE", 30000);
                o.setOption("PREVIEW_FRAME_WIDTH", 640);
                o.setOption("PREVIEW_FRAME_HEIGHT", 0);
                o.setOption("PREVIEW_FRAME_FORMAT", 256);
                o.setOption("PREVIEW_FRAME_MAX_NUM", 1);
                o.setOption("JPEG_COMPRESS_RATE_DENOM", 15);
                o.setOption("JPEG_COMPRESS_MAX_SIZE", MAX_KB);
                sequence.startPreviewSequence(o);
                Log.i(TAG, "preview sequence started");
            }
            DeviceMemory[] frames = sequence.getPreviewSequenceFrames(1);
            if (frames == null || frames.length == 0) return null;
            try {
                DeviceBuffer b = (DeviceBuffer) frames[0];
                int size = Math.min(b.getSize(), buffer.capacity());
                buffer.rewind();
                b.read(buffer, size, 0);
                byte[] out = new byte[size];
                buffer.rewind();
                buffer.get(out, 0, size);
                return out;
            } finally {
                for (DeviceMemory m : frames) {
                    try { m.release(); } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "live frame", t);
            stopLocked();
            throw new RuntimeException("preview sequence: " + t.getClass().getSimpleName()
                    + (t.getMessage() == null ? "" : " " + t.getMessage()));
        }
    }

    void stop() {
        lock.lock();
        try {
            stopLocked();
        } finally {
            lock.unlock();
        }
    }

    private void stopLocked() {
        if (sequence == null) return;
        try { sequence.stopPreviewSequence(); } catch (Throwable t) { Log.w(TAG, "stopPreviewSequence: " + t); }
        try { sequence.release(); } catch (Throwable t) { Log.w(TAG, "sequence release: " + t); }
        sequence = null;
        Log.i(TAG, "preview sequence stopped");
    }

    /** Stops the sequence and refuses further frames; call before CameraEx.release(). */
    void close() {
        cam = null; // a read that is about to start returns null
        boolean got = false;
        try {
            got = lock.tryLock(CLOSE_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {}
        if (!got) {
            Log.e(TAG, "close: a live frame read did not return in " + CLOSE_WAIT_MS + " ms; releasing anyway");
            return;
        }
        try {
            stopLocked();
        } finally {
            lock.unlock();
        }
    }
}
