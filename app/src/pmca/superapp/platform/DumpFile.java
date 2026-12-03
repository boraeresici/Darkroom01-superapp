package pmca.superapp.platform;

import android.os.Environment;

import pmca.superapp.camera.CameraBackend;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Synchronous dump writer for the diagnostics file. Text is appended with open / write / close
 * (never held open, see CardWriter); begin() writes the call name to the card BEFORE the call, and
 * sync() also fsyncs, so a call that kills the camera leaves its name as the last line.
 */
public final class DumpFile implements CameraBackend.DumpOut {
    private final File file;
    private final StringBuilder buf = new StringBuilder();
    private IOException error;

    public DumpFile(String relPath, boolean truncate) {
        file = new File(Environment.getExternalStorageDirectory(), relPath);
        File dir = file.getParentFile();
        if (dir != null) dir.mkdirs();
        if (truncate && file.exists()) file.delete();
    }

    public String path() { return file.getPath(); }

    /** First write error, or null. */
    public IOException error() { return error; }

    public void line(String s) { buf.append(s).append('\n'); }

    public void begin(String s) {
        buf.append(s);
        write(false);
    }

    public void end(String s) { line(s); }

    public void sync() { write(true); }

    private void write(boolean fsync) {
        if (buf.length() == 0 && !fsync) return;
        FileOutputStream o = null;
        try {
            o = new FileOutputStream(file, true);
            o.write(buf.toString().getBytes("UTF-8"));
            buf.setLength(0);
            if (fsync) o.getFD().sync();
        } catch (IOException e) {
            if (error == null) error = e;
        } finally {
            if (o != null) try { o.close(); } catch (IOException ignored) {}
        }
    }
}
