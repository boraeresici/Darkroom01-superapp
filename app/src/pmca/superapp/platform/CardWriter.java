package pmca.superapp.platform;

import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

/**
 * Appends text to a file on the card, on a background thread, opening and closing the file for
 * every append. Never keeps a file open: a file held open on the card while the camera is open
 * stops the body from saving after the first shot (sony-pmca-film-inverter probe5-8.md, Recipe Lab).
 * pmca-timelapse ShotLog keeps one BufferedWriter open; we deliberately do not.
 */
public final class CardWriter {
    private static final String TAG = "SuperApp";
    private HandlerThread thread;
    private Handler handler;

    private synchronized Handler handler() {
        if (handler == null) {
            thread = new HandlerThread("CardWriter");
            thread.start();
            handler = new Handler(thread.getLooper());
        }
        return handler;
    }

    /** relPath under the card root, e.g. "DARKROOM/LOG.CSV"; firstLineIfNew is written before text into an empty file. */
    public void append(final String relPath, final String firstLineIfNew, final String text) {
        handler().post(new Runnable() {
            public void run() {
                File f = new File(Environment.getExternalStorageDirectory(), relPath);
                FileWriter w = null;
                try {
                    File dir = f.getParentFile();
                    if (dir != null) dir.mkdirs();
                    boolean isNew = !f.exists() || f.length() == 0;
                    w = new FileWriter(f, true);
                    if (isNew && firstLineIfNew != null) w.write(firstLineIfNew + "\n");
                    w.write(text);
                } catch (IOException e) {
                    Log.w(TAG, "card write " + relPath + ": " + e);
                } finally {
                    if (w != null) try { w.close(); } catch (IOException ignored) {}
                }
            }
        });
    }

    /** Lets queued appends finish, then ends the thread. */
    public synchronized void close() {
        if (thread == null) return;
        final HandlerThread t = thread;
        handler.post(new Runnable() { public void run() { t.getLooper().quit(); } });
        thread = null;
        handler = null;
    }
}
