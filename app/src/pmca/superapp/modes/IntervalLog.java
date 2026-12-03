package pmca.superapp.modes;

import pmca.superapp.camera.CameraBackend;
import pmca.superapp.camera.CameraMath;
import pmca.superapp.core.ShotLogCsv;
import pmca.superapp.core.ShotRecord;
import pmca.superapp.core.WallTime;
import pmca.superapp.core.Sequencer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * DARKROOM/LOG.CSV for the software interval, in pmca-timelapse's format (ShotLogCsv, MIT) so its
 * desktop tools (analyze_log.py) read it. Rows are buffered and handed to the card only between
 * shots ({@link #flush}, called from the wait step), never while a capture is in flight.
 */
final class IntervalLog {
    static final String FILE = "DARKROOM/LOG.CSV";

    private final Host h;
    private final CameraBackend cam;
    private final String runId;
    private final List<String> rows = new ArrayList<String>();
    private String header;

    IntervalLog(Host h, String settingsJson, String lenr) {
        this.h = h;
        this.cam = h.camera();
        WallTime wall = h.wallNow();
        runId = wall.runId();
        header = ShotLogCsv.runHeader(runId, cam.caps().bodyName, "", "API " + cam.caps().sdk,
                pmca.superapp.ui.Strings.APP, wall, h.uptimeMs(), settingsJson, lenr);
    }

    String runId() { return runId; }

    /** Wraps a shot step: a FIRE row when it starts, a SLOT_DONE row when the body reports the frame. */
    Sequencer.Step wrap(final Sequencer.Step shot, final long slot, final long scheduledMs, final HolyGrail hg) {
        return new Sequencer.Step() {
            public String label() { return shot.label(); }
            public void cancel() { shot.cancel(); }
            public void run(final Sequencer.Ctx ctx) {
                final long fired = ctx.now();
                add(slot, scheduledMs, fired, ShotRecord.NONE, ShotRecord.Result.FIRE, null, hg);
                shot.run(new Sequencer.Ctx() {
                    public void done() {
                        add(slot, scheduledMs, ShotRecord.NONE, ctx.now(), ShotRecord.Result.SLOT_DONE, null, hg);
                        ctx.done();
                    }
                    public void fail(String why) {
                        add(slot, scheduledMs, ShotRecord.NONE, ShotRecord.NONE, ShotRecord.Result.SKIP, why, hg);
                        ctx.fail(why);
                    }
                    public long now() { return ctx.now(); }
                    public void after(long delayMs, Runnable r) { ctx.after(delayMs, r); }
                });
            }
        };
    }

    private void add(long slot, long scheduled, long actual, long done, ShotRecord.Result result, String skip, HolyGrail hg) {
        int[] ss = cam.getShutterSpeed();
        int iso = cam.getIso();
        String ev = hg == null || hg.lastThirds() == null ? null
                : String.format(Locale.US, "%.2f", hg.lastThirds() / 3.0);
        rows.add(ShotLogCsv.row(new ShotRecord(runId, slot, scheduled, actual, done, result, skip,
                ss == null ? null : CameraMath.formatShutter(ss), iso > 0 ? String.valueOf(iso) : "AUTO", ev,
                ShotRecord.NONE, ShotRecord.NONE, ShotRecord.NONE)));
    }

    /** Hands the buffered rows (and the run header, the first time) to the card. Call between shots. */
    void flush() {
        if (header == null && rows.isEmpty()) return;
        StringBuilder b = new StringBuilder();
        if (header != null) { b.append(header); header = null; }
        for (String r : rows) b.append(r).append('\n');
        rows.clear();
        h.appendCard(FILE, ShotLogCsv.columnHeader(), b.toString());
    }
}
