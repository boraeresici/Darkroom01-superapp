// Adapted from nathanrcast/pmca-timelapse @ 30bbb55, main/java/io/github/nathanrcast/timelapse/core/ShotRecord.java
// MIT: (c) 2017 Jonas Juffinger, (c) 2023 Frosbe, (c) 2026 nathanrcast and TimeLapse+ contributors.
// Full license: app/licenses/pmca-timelapse.txt. Changed: package; of(Scheduler.Decision) removed (we have no Scheduler; rows are built directly).
package pmca.superapp.core;

/**
 * One row of LOG.CSV. Times are {@code Clocks.UPTIME} ms; a field that doesn't apply to the row
 * is {@link #NONE} (numbers) or empty (strings) and is written as an empty CSV field.
 */
public final class ShotRecord {
    public static final int NONE = -1;

    public enum Result { FIRE, SKIP, SLOT_DONE }

    public final String runId;
    public final long slot;
    public final long scheduledMs;
    /** FIRE rows only. */
    public final long actualMs;
    /** SLOT_DONE rows only. */
    public final long captureDoneMs;
    public final Result result;
    /** SKIP rows only: a skip reason name. */
    public final String skipReason;
    /** Shutter speed such as {@code 1/250}, or empty when unknown. */
    public final String ss;
    public final String iso;
    /** Holy-grail metered exposure in EV, or empty. */
    public final String ev;
    public final int bracketIdx;
    public final int batteryPct;
    public final long freeMb;

    public ShotRecord(String runId, long slot, long scheduledMs, long actualMs, long captureDoneMs, Result result,
                      String skipReason, String ss, String iso, String ev, int bracketIdx, int batteryPct,
                      long freeMb) {
        this.runId = runId;
        this.slot = slot;
        this.scheduledMs = scheduledMs;
        this.actualMs = actualMs;
        this.captureDoneMs = captureDoneMs;
        this.result = result;
        this.skipReason = skipReason == null ? "" : skipReason;
        this.ss = ss == null ? "" : ss;
        this.iso = iso == null ? "" : iso;
        this.ev = ev == null ? "" : ev;
        this.bracketIdx = bracketIdx;
        this.batteryPct = batteryPct;
        this.freeMb = freeMb;
    }

    /** A copy with the battery and free-space fields set; the writer thread fills these in as it writes. */
    public ShotRecord withEnvironment(int batteryPct, long freeMb) {
        return new ShotRecord(runId, slot, scheduledMs, actualMs, captureDoneMs, result, skipReason, ss, iso, ev,
                bracketIdx, batteryPct, freeMb);
    }
}
