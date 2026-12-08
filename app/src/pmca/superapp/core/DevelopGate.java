package pmca.superapp.core;

/**
 * When may Develop start on a new picture? The JPEGCAM method (prd/07 G4): remember the newest file before
 * the shutter (baseline), poll until a newer file appears and its size stops changing, give up after a
 * timeout, and never work while the shutter is pressed (the original is kept either way).
 * Plain state machine with times passed in, so it is unit-tested without a camera.
 */
public final class DevelopGate {
    public static final int WAIT = 0, READY = 1, TIMEOUT = 2, DROPPED = 3;

    private final long stableMs, timeoutMs;
    private String baseline;
    private long armedAt = -1;
    private String seen;
    private long seenSize = -1, seenSince;

    public DevelopGate(long stableMs, long timeoutMs) {
        this.stableMs = stableMs;
        this.timeoutMs = timeoutMs;
    }

    /** Before the shutter: newest DCF name on the card (null for an empty card), at time now. */
    public void arm(String newestBefore, long now) {
        baseline = newestBefore;
        armedAt = now;
        seen = null;
        seenSize = -1;
    }

    public boolean armed() { return armedAt >= 0; }

    /** The file that became READY (valid after poll returned READY). */
    public String file() { return seen; }

    /**
     * One poll: the newest file now and its size (-1 unknown), whether the shutter is pressed.
     * READY when a file newer than the baseline kept the same size for stableMs.
     */
    public int poll(String newest, long size, boolean shutterPressed, long now) {
        if (!armed()) return WAIT;
        if (shutterPressed) { armedAt = -1; return DROPPED; }
        if (newest != null && !newest.equals(baseline) && newer(newest, baseline)) {
            if (!newest.equals(seen) || size != seenSize) {
                seen = newest;
                seenSize = size;
                seenSince = now;
            } else if (size > 0 && now - seenSince >= stableMs) {
                armedAt = -1;
                return READY;
            }
        }
        if (now - armedAt >= timeoutMs) { armedAt = -1; return TIMEOUT; }
        return WAIT;
    }

    /** DCF order (folder number, then file number); a name that does not parse counts as newer. */
    static boolean newer(String a, String b) {
        if (b == null) return true;
        int[] ka = key(a), kb = key(b);
        if (ka == null || kb == null) return true;
        return ka[0] != kb[0] ? ka[0] > kb[0] : ka[1] > kb[1];
    }

    private static int[] key(String name) {
        int slash = name.indexOf('/');
        if (slash < 3 || name.length() - slash - 1 < 4) return null;
        try {
            return new int[] {Integer.parseInt(name.substring(0, 3)), Integer.parseInt(name.substring(name.length() - 4))};
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
