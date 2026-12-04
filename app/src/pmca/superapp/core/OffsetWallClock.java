package pmca.superapp.core;

/**
 * A wall clock corrected by a measured offset (SNTP, or the time of a connected computer), for the
 * session only: the camera's own clock is never written. Readings keep the base clock's zone and are
 * marked SOURCE_NTP so LOG.CSV and the diagnostics show where the time came from. Plain JVM.
 */
public final class OffsetWallClock implements WallClock {
    private final WallClock base;
    private volatile long offsetMs;
    private volatile boolean set;

    public OffsetWallClock(WallClock base) { this.base = base; }

    /** offsetMs: true UTC minus the base clock's UTC, at the moment of the measurement. */
    public void setOffset(long offsetMs) { this.offsetMs = offsetMs; this.set = true; }

    public void clear() { set = false; offsetMs = 0; }

    public boolean corrected() { return set; }

    public long offsetMs() { return offsetMs; }

    public WallTime now() {
        WallTime t = base.now();
        if (t == null || !set) return t;
        return new WallTime(t.epochMs + offsetMs, t.utcOffsetMs, WallTime.SOURCE_NTP);
    }
}
