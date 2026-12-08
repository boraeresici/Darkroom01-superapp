package pmca.superapp.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Logic over the camera's media index (AvindexStore$Images$Media rows: dcf_folder_number,
 * dcf_file_number, rec_order, exist_jpeg, exist_raw, _data), with no camera call in it.
 * prd/09 §5: frame counting when onShutter does not come (prd/08 R1), the roll's first and last
 * file (R4) and JPEG / RAW pairing (THE Tether T3). The platform side only reads rows into Entry.
 * One row is one shot: a RAW+JPEG shot is a single row with both flags set. Plain JVM, unit-tested.
 */
public final class CardIndex {
    private CardIndex() {}

    public static final class Entry {
        /** DCF folder number (100…999) and file number (1…9999). */
        public final int folder, file;
        /** The body's recording order: grows with every shot, also across folders. */
        public final long recOrder;
        public final boolean jpeg, raw;
        /** _data path, may be null. */
        public final String path;

        public Entry(int folder, int file, long recOrder, boolean jpeg, boolean raw, String path) {
            this.folder = folder; this.file = file; this.recOrder = recOrder; this.jpeg = jpeg; this.raw = raw; this.path = path;
        }

        /**
         * "100MSDCF/DSC01234" taken from the path (folder and file name without extension) when there
         * is one, so a custom file prefix survives; else built from the DCF numbers with Sony's defaults.
         */
        public String dcfName() {
            if (path != null) {
                String p = path.replace('\\', '/');
                int slash = p.lastIndexOf('/');
                int prev = slash > 0 ? p.lastIndexOf('/', slash - 1) : -1;
                String name = p.substring(slash + 1);
                int dot = name.lastIndexOf('.');
                if (dot > 0) name = name.substring(0, dot);
                if (slash > 0) return p.substring(prev + 1, slash) + "/" + name;
                return name;
            }
            return folder + "MSDCF/DSC" + pad(file);
        }
    }

    private static final Comparator<Entry> BY_REC = new Comparator<Entry>() {
        public int compare(Entry a, Entry b) { return a.recOrder < b.recOrder ? -1 : a.recOrder > b.recOrder ? 1 : 0; }
    };

    /** Highest rec_order, -1 for an empty card. The roll stores this as its start cursor. */
    public static long cursor(List<Entry> all) {
        long c = -1;
        for (Entry e : all) if (e.recOrder > c) c = e.recOrder;
        return c;
    }

    /** Shots newer than cursor, oldest first. */
    public static List<Entry> newSince(List<Entry> all, long cursor) {
        List<Entry> out = new ArrayList<Entry>();
        for (Entry e : all) if (e.recOrder > cursor) out.add(e);
        Collections.sort(out, BY_REC);
        return out;
    }

    /** Oldest / newest of a list (by rec_order), null for an empty list. */
    public static Entry first(List<Entry> l) {
        Entry f = null;
        for (Entry e : l) if (f == null || e.recOrder < f.recOrder) f = e;
        return f;
    }

    public static Entry last(List<Entry> l) {
        Entry f = null;
        for (Entry e : l) if (f == null || e.recOrder > f.recOrder) f = e;
        return f;
    }

    /** JPEG / RAW split of a set of shots (T3). */
    public static final class Pairs {
        public int both, jpegOnly, rawOnly;
        /** Shots without a RAW (RAW expected but missing), oldest first. */
        public final List<Entry> noRaw = new ArrayList<Entry>();
        /** Shots without a JPEG, oldest first: no recipe look, and no picture for the contact sheet. */
        public final List<Entry> noJpeg = new ArrayList<Entry>();
    }

    public static Pairs pairs(List<Entry> shots) {
        Pairs p = new Pairs();
        List<Entry> sorted = new ArrayList<Entry>(shots);
        Collections.sort(sorted, BY_REC);
        for (Entry e : sorted) {
            if (e.jpeg && e.raw) p.both++;
            else if (e.jpeg) { p.jpegOnly++; p.noRaw.add(e); }
            else if (e.raw) { p.rawOnly++; p.noJpeg.add(e); }
        }
        return p;
    }

    private static String pad(int n) {
        String s = String.valueOf(n);
        while (s.length() < 5) s = "0" + s;
        return s;
    }
}
