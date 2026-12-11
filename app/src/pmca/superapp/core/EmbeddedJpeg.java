package pmca.superapp.core;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/**
 * JPEGs embedded in a picture file, for /api/thumb (docs/specs/remote-api.md). A TIFF-based RAW (ARW) holds
 * them through JPEGInterchangeFormat (0x0201/0x0202) in its IFD chain and SubIFDs; a JPEG holds its Exif
 * thumbnail the same way inside the APP1 "Exif" segment. Each candidate must start with SOI and carry a SOF
 * marker (its pixel size comes from there, without decoding). Same rules as Remote's preview reader.
 * ⚠ Checked on the synthetic test card (docs/specs/fixtures/card); real ARWs from each body still need a run.
 * Plain JVM, unit-tested.
 */
public final class EmbeddedJpeg {
    private static final int MAX_IFDS = 64, MAX_ENTRIES = 1024;

    public final int offset, length, width, height;

    private EmbeddedJpeg(int offset, int length, int width, int height) {
        this.offset = offset; this.length = length; this.width = width; this.height = height;
    }

    public byte[] bytes(byte[] file) {
        byte[] out = new byte[length];
        System.arraycopy(file, offset, out, 0, length);
        return out;
    }

    public long pixels() { return (long) width * height; }

    /** The smallest embedded JPEG by pixels (the thumbnail), null when there is none. */
    public static EmbeddedJpeg smallest(byte[] file) {
        EmbeddedJpeg best = null;
        for (EmbeddedJpeg e : all(file)) if (best == null || e.pixels() < best.pixels()) best = e;
        return best;
    }

    /**
     * Reads only the smallest embedded JPEG bytes from a file on disk using RandomAccessFile,
     * without loading the full RAW/JPEG file into RAM (critical on API 10 / 24+ MB ARWs).
     * Returns null when there is no embedded JPEG.
     */
    public static byte[] readSmallest(File file) throws IOException {
        if (file == null || !file.isFile()) return null;
        RandomAccessFile raf = new RandomAccessFile(file, "r");
        try {
            EmbeddedJpeg best = null;
            for (EmbeddedJpeg e : all(raf)) if (best == null || e.pixels() < best.pixels()) best = e;
            if (best == null || best.length <= 0) return null;
            byte[] out = new byte[best.length];
            raf.seek(best.offset & 0xFFFFFFFFL);
            raf.readFully(out);
            return out;
        } finally {
            try { raf.close(); } catch (IOException ignored) {}
        }
    }

    /** Every embedded JPEG of a file on disk, without loading the whole file into RAM. */
    public static List<EmbeddedJpeg> all(File file) throws IOException {
        if (file == null || !file.isFile()) return new ArrayList<EmbeddedJpeg>();
        RandomAccessFile raf = new RandomAccessFile(file, "r");
        try {
            return all(raf);
        } finally {
            try { raf.close(); } catch (IOException ignored) {}
        }
    }

    /** Every embedded JPEG of a seekable file, in file order. */
    public static List<EmbeddedJpeg> all(RandomAccessFile raf) throws IOException {
        List<EmbeddedJpeg> out = new ArrayList<EmbeddedJpeg>();
        long fileLen = raf.length();
        if (fileLen < 8) return out;
        byte[] head = new byte[2];
        raf.seek(0);
        raf.readFully(head);
        if ((head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8) {
            long exif = exifTiff(raf, fileLen);
            if (exif >= 0) tiff(raf, fileLen, exif, out);
        } else {
            tiff(raf, fileLen, 0, out);
        }
        java.util.Collections.sort(out, new java.util.Comparator<EmbeddedJpeg>() {
            public int compare(EmbeddedJpeg a, EmbeddedJpeg b) { return a.offset < b.offset ? -1 : a.offset == b.offset ? 0 : 1; }
        });
        return out;
    }

    private static long exifTiff(RandomAccessFile raf, long fileLen) throws IOException {
        byte[] buf = new byte[10];
        long p = 2;
        while (p + 4 <= fileLen) {
            raf.seek(p);
            raf.readFully(buf, 0, 4);
            if ((buf[0] & 0xFF) != 0xFF) return -1;
            int marker = buf[1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) return -1;
            int len = u16(buf, 2, false);
            if (len < 2) return -1;
            if (marker == 0xE1 && p + 10 <= fileLen) {
                raf.readFully(buf, 4, 6);
                if (buf[4] == 'E' && buf[5] == 'x' && buf[6] == 'i' && buf[7] == 'f' && buf[8] == 0 && buf[9] == 0) {
                    return p + 10;
                }
            }
            p += 2L + len;
        }
        return -1;
    }

    private static void tiff(RandomAccessFile raf, long fileLen, long base, List<EmbeddedJpeg> out) throws IOException {
        if (base + 8 > fileLen) return;
        byte[] h = new byte[8];
        raf.seek(base);
        raf.readFully(h);
        boolean le;
        if (h[0] == 'I' && h[1] == 'I' && h[2] == 42 && h[3] == 0) le = true;
        else if (h[0] == 'M' && h[1] == 'M' && h[2] == 0 && h[3] == 42) le = false;
        else return;
        List<Long> queue = new ArrayList<Long>(), seen = new ArrayList<Long>();
        queue.add(u32(h, 4, le));
        byte[] b2 = new byte[2], b4 = new byte[4], ent = new byte[12];
        while (!queue.isEmpty()) {
            long ifd = queue.remove(queue.size() - 1);
            if (ifd < 8 || seen.contains(ifd) || seen.size() >= MAX_IFDS) continue;
            seen.add(ifd);
            long at = base + ifd;
            if (at + 2 > fileLen) continue;
            raf.seek(at);
            raf.readFully(b2);
            int n = Math.min(u16(b2, 0, le), MAX_ENTRIES);
            long jif = -1, jlen = -1;
            for (int i = 0; i < n; i++) {
                long e = at + 2 + i * 12L;
                if (e + 12 > fileLen) break;
                raf.seek(e);
                raf.readFully(ent);
                int tag = u16(ent, 0, le), type = u16(ent, 2, le);
                long count = u32(ent, 4, le);
                long value = type == 3 ? u16(ent, 8, le) : u32(ent, 8, le);
                if (tag == 0x0201) jif = value;
                else if (tag == 0x0202) jlen = value;
                else if (tag == 0x014A) {
                    if (count == 1) queue.add(value);
                    else for (long k = 0; k < count && k < MAX_IFDS; k++) {
                        long p = base + value + 4 * k;
                        if (p + 4 <= fileLen) {
                            raf.seek(p);
                            raf.readFully(b4);
                            queue.add(u32(b4, 0, le));
                        }
                    }
                }
            }
            if (jif >= 0 && jlen > 0) add(raf, fileLen, base + jif, jlen, out);
            long next = at + 2 + n * 12L;
            if (next + 4 <= fileLen) {
                raf.seek(next);
                raf.readFully(b4);
                long o = u32(b4, 0, le);
                if (o != 0) queue.add(o);
            }
        }
    }

    private static void add(RandomAccessFile raf, long fileLen, long offset, long len, List<EmbeddedJpeg> out) throws IOException {
        if (offset < 0 || len <= 0 || offset + len > fileLen || offset > Integer.MAX_VALUE || len > Integer.MAX_VALUE) return;
        for (EmbeddedJpeg e : out) if (e.offset == (int) offset) return;
        int[] size = jpegSize(raf, offset, offset + len);
        if (size != null) out.add(new EmbeddedJpeg((int) offset, (int) len, size[0], size[1]));
    }

    private static int[] jpegSize(RandomAccessFile raf, long from, long to) throws IOException {
        if (to - from < 4) return null;
        byte[] buf = new byte[9];
        raf.seek(from);
        raf.readFully(buf, 0, 2);
        if ((buf[0] & 0xFF) != 0xFF || (buf[1] & 0xFF) != 0xD8) return null;
        long p = from + 2;
        while (p + 4 <= to) {
            raf.seek(p);
            raf.readFully(buf, 0, 4);
            if ((buf[0] & 0xFF) != 0xFF) return null;
            int m = buf[1] & 0xFF;
            if (m == 0xFF) { p++; continue; }
            if (m == 0xD9 || m == 0xDA) return null;
            int len = u16(buf, 2, false);
            if (len < 2) return null;
            boolean sof = m >= 0xC0 && m <= 0xCF && m != 0xC4 && m != 0xC8 && m != 0xCC;
            if (sof && p + 9 <= to) {
                raf.readFully(buf, 4, 5);
                return new int[]{u16(buf, 7, false), u16(buf, 5, false)};
            }
            p += 2L + len;
        }
        return null;
    }

    /** Every embedded JPEG of a TIFF file or of a JPEG's Exif segment, in file order. */
    public static List<EmbeddedJpeg> all(byte[] d) {
        List<EmbeddedJpeg> out = new ArrayList<EmbeddedJpeg>();
        if (d == null || d.length < 8) return out;
        if ((d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8) {
            int exif = exifTiff(d);
            if (exif >= 0) tiff(d, exif, out);
        } else {
            tiff(d, 0, out);
        }
        java.util.Collections.sort(out, new java.util.Comparator<EmbeddedJpeg>() {
            public int compare(EmbeddedJpeg a, EmbeddedJpeg b) { return a.offset < b.offset ? -1 : a.offset == b.offset ? 0 : 1; }
        });
        return out;
    }

    /** Start of the TIFF header inside a JPEG's APP1 Exif segment, -1 when there is none. */
    static int exifTiff(byte[] d) {
        int p = 2;
        while (p + 4 <= d.length && (d[p] & 0xFF) == 0xFF) {
            int marker = d[p + 1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) return -1;
            int len = u16(d, p + 2, false);
            if (len < 2) return -1;
            if (marker == 0xE1 && p + 10 <= d.length && d[p + 4] == 'E' && d[p + 5] == 'x' && d[p + 6] == 'i'
                    && d[p + 7] == 'f' && d[p + 8] == 0 && d[p + 9] == 0) return p + 10;
            p += 2 + len;
        }
        return -1;
    }

    private static void tiff(byte[] d, int base, List<EmbeddedJpeg> out) {
        if (base + 8 > d.length) return;
        boolean le;
        if (d[base] == 'I' && d[base + 1] == 'I' && d[base + 2] == 42 && d[base + 3] == 0) le = true;
        else if (d[base] == 'M' && d[base + 1] == 'M' && d[base + 2] == 0 && d[base + 3] == 42) le = false;
        else return;
        List<Long> queue = new ArrayList<Long>(), seen = new ArrayList<Long>();
        queue.add(u32(d, base + 4, le));
        while (!queue.isEmpty()) {
            long ifd = queue.remove(queue.size() - 1);
            if (ifd < 8 || seen.contains(ifd) || seen.size() >= MAX_IFDS) continue;
            seen.add(ifd);
            long at = base + ifd;
            if (at + 2 > d.length) continue;
            int n = Math.min(u16(d, (int) at, le), MAX_ENTRIES);
            long jif = -1, jlen = -1;
            for (int i = 0; i < n; i++) {
                long e = at + 2 + i * 12L;
                if (e + 12 > d.length) break;
                int tag = u16(d, (int) e, le), type = u16(d, (int) e + 2, le);
                long count = u32(d, (int) e + 4, le);
                long value = type == 3 ? u16(d, (int) e + 8, le) : u32(d, (int) e + 8, le);
                if (tag == 0x0201) jif = value;
                else if (tag == 0x0202) jlen = value;
                else if (tag == 0x014A) {
                    if (count == 1) queue.add(value);
                    else for (long k = 0; k < count && k < MAX_IFDS; k++) {
                        long p = base + value + 4 * k;
                        if (p + 4 <= d.length) queue.add(u32(d, (int) p, le));
                    }
                }
            }
            if (jif >= 0 && jlen > 0) add(d, base + jif, jlen, out);
            long next = at + 2 + n * 12L;
            if (next + 4 <= d.length) {
                long o = u32(d, (int) next, le);
                if (o != 0) queue.add(o);
            }
        }
    }

    private static void add(byte[] d, long offset, long len, List<EmbeddedJpeg> out) {
        if (offset < 0 || offset + len > d.length) return;
        for (EmbeddedJpeg e : out) if (e.offset == offset) return;
        int[] size = jpegSize(d, (int) offset, (int) (offset + len));
        if (size != null) out.add(new EmbeddedJpeg((int) offset, (int) len, size[0], size[1]));
    }

    /** {width, height} from the first SOF marker of the JPEG in d[from, to), null when it is not a JPEG. */
    static int[] jpegSize(byte[] d, int from, int to) {
        if (to - from < 4 || (d[from] & 0xFF) != 0xFF || (d[from + 1] & 0xFF) != 0xD8) return null;
        int p = from + 2;
        while (p + 4 <= to) {
            if ((d[p] & 0xFF) != 0xFF) return null;
            int m = d[p + 1] & 0xFF;
            if (m == 0xFF) { p++; continue; }
            if (m == 0xD9 || m == 0xDA) return null;
            int len = u16(d, p + 2, false);
            if (len < 2) return null;
            boolean sof = m >= 0xC0 && m <= 0xCF && m != 0xC4 && m != 0xC8 && m != 0xCC;
            if (sof && p + 9 <= to) return new int[]{u16(d, p + 7, false), u16(d, p + 5, false)};
            p += 2 + len;
        }
        return null;
    }

    private static int u16(byte[] d, int at, boolean le) {
        int a = d[at] & 0xFF, b = d[at + 1] & 0xFF;
        return le ? a | (b << 8) : (a << 8) | b;
    }

    private static long u32(byte[] d, int at, boolean le) {
        long a = d[at] & 0xFF, b = d[at + 1] & 0xFF, c = d[at + 2] & 0xFF, e = d[at + 3] & 0xFF;
        return le ? a | (b << 8) | (c << 16) | (e << 24) : (a << 24) | (b << 16) | (c << 8) | e;
    }
}
