package pmca.superapp.core;

/**
 * The roll HUD's meter needle (prd/08 FR-4): exposure difference in 1/3 EV steps (MeterListener
 * onEv) → needle angle, −2…+2 EV over ±MAX_DEG, with smoothing so the needle swings instead of
 * jumping. The sign of the camera's value is ⚠ unverified (prd/08 R7): invert() flips it once
 * the device test shows which way it goes. Plain JVM, unit-tested.
 */
public final class MeterNeedle {
    /** Full scale: ±2 EV = ±6 thirds. */
    public static final int RANGE_THIRDS = 6;
    public static final float MAX_DEG = 60f;

    private final float alpha;
    private boolean inverted;
    private float angle;
    private boolean started;

    /** alpha 0…1: share of the gap closed per update (1 = no smoothing). */
    public MeterNeedle(float alpha) { this.alpha = Math.max(0.01f, Math.min(1f, alpha)); }

    public void invert(boolean inv) { inverted = inv; }

    /** Target angle for a reading, clamped to the scale. Positive = over-exposed = right. */
    public float target(int thirds) {
        int t = inverted ? -thirds : thirds;
        t = Math.max(-RANGE_THIRDS, Math.min(RANGE_THIRDS, t));
        return MAX_DEG * t / RANGE_THIRDS;
    }

    /** True when the reading is past the end of the scale (draw the end mark). */
    public static boolean offScale(int thirds) { return thirds > RANGE_THIRDS || thirds < -RANGE_THIRDS; }

    /** Feeds a reading, returns the angle to draw now. The first reading is taken as is. */
    public float update(int thirds) {
        float t = target(thirds);
        if (!started) { angle = t; started = true; } else angle += (t - angle) * alpha;
        if (Math.abs(t - angle) < 0.05f) angle = t;
        return angle;
    }

    public float angle() { return angle; }

    /** "+1.3" / "−0.7" / "0.0" EV text for the number under the needle. */
    public static String evText(int thirds) {
        int a = Math.abs(thirds);
        int whole = a / 3, tenth = (a % 3) == 0 ? 0 : (a % 3) == 1 ? 3 : 7;
        String s = whole + "." + tenth;
        return thirds > 0 ? "+" + s : thirds < 0 ? "−" + s : s;
    }
}
