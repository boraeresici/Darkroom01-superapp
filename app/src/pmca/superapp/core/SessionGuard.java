package pmca.superapp.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Persistence policy (00_on_kontrol.md §3): the app opens the camera with inherit_setting=1, so
 * whatever it writes stays in the body after exit. SessionGuard makes that a choice:
 *
 *  - begin():  snapshot flatten() once.
 *  - noteWrites(): after every write, store the snapshot values of the touched keys in a backup
 *              file, so a crash or a pulled battery can be undone on the next start.
 *  - end(keep): keep=false writes those snapshot values back; keep=true leaves the camera as is.
 *              Either way the backup file is removed.
 *
 * Plain java.io, no android.*: unit-tested on the JVM.
 */
public final class SessionGuard {
    public interface Writer {
        String flatten();
        Set<String> touchedKeys();
        int write(Map<String, String> kv);
    }

    private final File backupFile;
    private Map<String, String> snapshot = new LinkedHashMap<String, String>();
    private boolean active;

    public SessionGuard(File backupFile) { this.backupFile = backupFile; }

    /**
     * Undo a session that never reached end(): write the backup values back. Returns the number of
     * keys restored (0 if there was no backup).
     */
    public int recoverCrashedSession(Writer w) {
        if (!backupFile.exists()) return 0;
        Map<String, String> saved = Flat.split(read(backupFile));
        int n = 0;
        if (!saved.isEmpty()) {
            Map<String, String> todo = Flat.diff(saved, Flat.split(w.flatten()));
            n = todo.isEmpty() ? 0 : w.write(ordered(todo));
        }
        backupFile.delete();
        return n;
    }

    public void begin(Writer w) {
        snapshot = Flat.split(w.flatten());
        active = true;
    }

    public boolean isActive() { return active; }

    /** Call after any write through the backend. Cheap: one small file. */
    public void noteWrites(Writer w) {
        if (!active) return;
        Map<String, String> keep = originalsOf(w.touchedKeys());
        if (keep.isEmpty()) return;
        write(backupFile, Flat.join(keep));
    }

    /** Snapshot values of the given keys (keys absent from the snapshot are skipped). */
    public Map<String, String> originalsOf(Set<String> keys) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (String k : snapshot.keySet()) if (keys.contains(k) && !Flat.isReadOnlyKey(k)) m.put(k, snapshot.get(k));
        return m;
    }

    /** Returns the number of keys written back. */
    public int end(Writer w, boolean keepChanges) {
        int n = 0;
        if (active && !keepChanges) {
            Map<String, String> todo = Flat.diff(originalsOf(w.touchedKeys()), Flat.split(w.flatten()));
            if (!todo.isEmpty()) n = w.write(ordered(todo));
        }
        active = false;
        backupFile.delete();
        return n;
    }

    private static Map<String, String> ordered(Map<String, String> m) {
        Map<String, String> o = new LinkedHashMap<String, String>();
        for (String k : Flat.restoreOrder(m)) o.put(k, m.get(k));
        return o;
    }

    // ---------------------------------------------------------------- tiny file IO

    static String read(File f) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int r = in.read(buf, off, buf.length - off);
                if (r < 0) break;
                off += r;
            }
            return new String(buf, 0, off, "UTF-8");
        } catch (IOException e) {
            return "";
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) {}
        }
    }

    /** Write to a temp file, then rename: a half-written file never replaces a good one. */
    static void write(File f, String s) {
        File tmp = new File(f.getPath() + ".tmp");
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(tmp);
            out.write(s.getBytes("UTF-8"));
            out.getFD().sync();
            out.close();
            out = null;
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f); }
        } catch (IOException ignored) {
        } finally {
            if (out != null) try { out.close(); } catch (IOException ignored) {}
        }
    }
}
