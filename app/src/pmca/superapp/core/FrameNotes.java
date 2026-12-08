package pmca.superapp.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-frame marks on a roll (prd/10 D-3; the clip flag idea of Sony's Monitor & Control):
 * KEEP / OK / NG, appended to {@code DARKROOM/FRAMES.CSV} one row per mark, the newest row for a
 * frame wins. Darkroom Remote reads the same file into content-item "flag" (darkroom01-remote/prd/03).
 * Plain JVM, unit-tested.
 */
public final class FrameNotes {
    private FrameNotes() {}

    public static final String KEEP = "keep", OK = "ok", NG = "ng", CLEAR = "";
    /** Cycle order for one key: none → keep → ok → ng → none. */
    public static final String[] CYCLE = {CLEAR, KEEP, OK, NG};

    public static final String CSV_HEADER = "roll_id,frame,file,flag,time";

    /** Next mark in CYCLE after current (null = none). */
    public static String next(String current) {
        String c = current == null ? CLEAR : current;
        for (int i = 0; i < CYCLE.length; i++) if (CYCLE[i].equals(c)) return CYCLE[(i + 1) % CYCLE.length];
        return KEEP;
    }

    /** Short label for the HUD. */
    public static String label(String flag) {
        if (KEEP.equals(flag)) return Lang.t("KEEP", "TUT");
        if (OK.equals(flag)) return "OK";
        if (NG.equals(flag)) return "NG";
        return "";
    }

    /** One FRAMES.CSV row (no newline). file: DCF name or empty; flag CLEAR removes the mark. */
    public static String row(String rollId, int frame, String file, String flag, String time) {
        return Roll.csv(rollId) + "," + frame + "," + Roll.csv(file) + "," + Roll.csv(flag == null ? CLEAR : flag) + "," + Roll.csv(time);
    }

    /** Frame → flag for one roll from FRAMES.CSV lines (header and other rolls skipped; last row wins; cleared marks dropped). */
    public static Map<Integer, String> marks(List<String> lines, String rollId) {
        Map<Integer, String> m = new LinkedHashMap<Integer, String>();
        for (String line : lines) {
            String[] f = splitCsv(line);
            if (f.length < 4 || !f[0].equals(rollId)) continue;
            int frame;
            try { frame = Integer.parseInt(f[1].trim()); } catch (NumberFormatException e) { continue; }
            if (f[3].length() == 0) m.remove(frame); else m.put(frame, f[3]);
        }
        return m;
    }

    /** RFC 4180 split of one line (quoted fields may hold commas and doubled quotes). */
    static String[] splitCsv(String line) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        StringBuilder sb = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (q) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') { sb.append('"'); i++; } else q = false;
                } else sb.append(c);
            } else if (c == '"') q = true;
            else if (c == ',') { out.add(sb.toString()); sb.setLength(0); }
            else if (c != '\r' && c != '\n') sb.append(c);
        }
        out.add(sb.toString());
        return out.toArray(new String[out.size()]);
    }
}
