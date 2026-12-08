package pmca.superapp.core;

/**
 * Sensor width by body, for the pixel pitch (NPF rule, Caps.pixelPitchUm). Pure Java, so CoreTests
 * cover it. Keyed on the ScalarProperties model name ("ILCE-6000", "DSC-RX100M4"), matched exactly
 * after trimming and upper-casing, so "ILCE-7" never matches "ILCE-7RM2".
 *
 * The widths live in BodyList (one list for the app and docs/BODIES.md); they are nominal sensor
 * widths in mm. An unknown or missing name falls back to APS-C, the width the app was built for.
 */
public final class SensorTable {
    private SensorTable() {}

    /** APS-C (a5100 … a6500, NEX; the a5000 is 23.2): 23.5 mm. Also the fallback for unknown bodies. */
    public static final double APSC_WIDTH_MM = BodyList.APSC;
    /** 1-inch type (RX100 III–V, RX10 II–III): 13.2 mm. */
    public static final double ONE_INCH_WIDTH_MM = BodyList.ONE_INCH;
    /** 1/2.3-inch type (HX, WX compacts): 6.17 mm. */
    public static final double TYPE_1_2_3_WIDTH_MM = BodyList.TYPE_1_2_3;

    /** True when the body is in BodyList. */
    public static boolean known(String model) { return BodyList.find(model) != null; }

    /** Sensor width in mm; APS-C for an unknown or missing model. */
    public static double widthMm(String model) {
        BodyList.Body b = BodyList.find(model);
        return b == null ? APSC_WIDTH_MM : b.sensorMm;
    }

    /** Number of bodies in the table (for the tests and the info page). */
    public static int size() { return BodyList.all().size(); }
}
