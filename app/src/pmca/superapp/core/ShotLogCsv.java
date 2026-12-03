// Adapted from nathanrcast/pmca-timelapse @ 30bbb55, main/java/io/github/nathanrcast/timelapse/core/ShotLogCsv.java
// MIT: (c) 2017 Jonas Juffinger, (c) 2023 Frosbe, (c) 2026 nathanrcast and TimeLapse+ contributors.
// Full license: app/licenses/pmca-timelapse.txt. Changed: package; settingsJson(Settings) removed (the caller passes its own JSON).
package pmca.superapp.core;

/** Formats LOG.CSV: the column header row, per-run {@code #} comment lines and the rows. */
public final class ShotLogCsv {
    public static final String[] COLUMNS = {
            "run_id", "slot", "scheduled_ms", "actual_ms", "capture_done_ms", "result", "skip_reason", "ss", "iso",
            "ev", "bracket_idx", "battery_pct", "free_mb"
    };

    private ShotLogCsv() {}

    public static String columnHeader() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < COLUMNS.length; i++) {
            if (i > 0)
                sb.append(',');
            sb.append(COLUMNS[i]);
        }
        return sb.toString();
    }

    /** Quotes a field that holds a comma, quote, CR or LF, doubling embedded quotes (RFC 4180). */
    public static String escape(String s) {
        if (s == null)
            return "";
        boolean quote = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ',' || c == '"' || c == '\n' || c == '\r') {
                quote = true;
                break;
            }
        }
        if (!quote)
            return s;
        StringBuilder sb = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"')
                sb.append('"');
            sb.append(c);
        }
        return sb.append('"').toString();
    }

    /** One row, without a line terminator. */
    public static String row(ShotRecord r) {
        StringBuilder sb = new StringBuilder(96);
        sb.append(escape(r.runId)).append(',');
        sb.append(r.slot).append(',');
        sb.append(r.scheduledMs).append(',');
        appendNumber(sb, r.actualMs).append(',');
        appendNumber(sb, r.captureDoneMs).append(',');
        sb.append(r.result).append(',');
        sb.append(escape(r.skipReason)).append(',');
        sb.append(escape(r.ss)).append(',');
        sb.append(escape(r.iso)).append(',');
        sb.append(escape(r.ev)).append(',');
        appendNumber(sb, r.bracketIdx).append(',');
        appendNumber(sb, r.batteryPct).append(',');
        appendNumber(sb, r.freeMb);
        return sb.toString();
    }

    private static StringBuilder appendNumber(StringBuilder sb, long v) {
        return v < 0 ? sb : sb.append(v);
    }

    /**
     * The {@code #} lines that open a run, each ending in a newline. {@code wall} is the run-start reading;
     * {@code uptime_to_wall_ms} is its epoch ms minus uptime ms, so wall = uptime + offset. {@code clock} says
     * which source that was ({@code camera} or {@code system}) and {@code utc_offset_min} the zone it was read in.
     * {@code android} is {@code release/sdk}. {@code lenr} is the long-exposure NR state the run found
     * ({@link LenrGuard#headerValue}).
     */
    public static String runHeader(String runId, String model, String firmware, String android, String appVersion,
                                   WallTime wall, long uptimeNowMs, String settingsJson, String lenr) {
        return new StringBuilder()
                .append("# run_id=").append(comment(runId)).append('\n')
                .append("# model=").append(comment(model)).append('\n')
                .append("# firmware=").append(comment(firmware)).append('\n')
                .append("# android=").append(comment(android)).append('\n')
                .append("# app_version=").append(comment(appVersion)).append('\n')
                .append("# clock=").append(comment(wall.source)).append('\n')
                .append("# utc_offset_min=").append(wall.utcOffsetMinutes()).append('\n')
                .append("# uptime_to_wall_ms=").append(wall.epochMs - uptimeNowMs).append('\n')
                .append("# settings=").append(comment(settingsJson)).append('\n')
                .append("# lenr=").append(comment(lenr)).append('\n')
                .toString();
    }

    private static String comment(String s) {
        return s == null ? "" : s.replace('\r', ' ').replace('\n', ' ');
    }
}
