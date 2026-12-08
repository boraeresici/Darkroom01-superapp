package pmca.superapp.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The one list of PlayMemories Camera Apps bodies in the app: display name, ScalarProperties model
 * name, sensor width and status. SensorTable, the About page and the diagnostics dump read it.
 * CoreTests.testBodyList checks that the table in docs/BODIES.md has exactly these models with the
 * same sensor widths; the README table is still kept by hand. Pure Java, no android.*.
 *
 * Sensor widths are nominal (maker spec where known; APS-C bodies listed as 23.5 may differ by
 * ~0.1 mm, irrelevant for the NPF rule). TARGET = the bodies the app is built and tested against.
 */
public final class BodyList {
    private BodyList() {}

    public enum Status { TARGET, UNTESTED }

    public static final class Body {
        public final String name, model;
        public final double sensorMm;
        public final Status status;
        Body(String name, String model, double sensorMm, Status status) {
            this.name = name; this.model = model; this.sensorMm = sensorMm; this.status = status;
        }
    }

    static final double APSC = 23.5, ONE_INCH = 13.2, TYPE_1_2_3 = 6.17;
    private static final Status T = Status.TARGET, U = Status.UNTESTED;

    private static final Body[] BODIES = {
        // APS-C
        new Body("a6000", "ILCE-6000", APSC, T),
        new Body("a6500", "ILCE-6500", APSC, T),
        new Body("a6300", "ILCE-6300", APSC, U),
        new Body("a5100", "ILCE-5100", APSC, U),
        new Body("a5000", "ILCE-5000", 23.2, U),   // Sony: 23.2 x 15.4 mm
        new Body("NEX-6", "NEX-6", APSC, U),
        new Body("NEX-5R", "NEX-5R", APSC, U),
        new Body("NEX-5T", "NEX-5T", APSC, U),
        // Full frame
        new Body("a7", "ILCE-7", 35.8, U),
        new Body("a7R", "ILCE-7R", 35.9, U),
        new Body("a7S", "ILCE-7S", 35.6, U),
        new Body("a7 II", "ILCE-7M2", 35.8, U),
        new Body("a7R II", "ILCE-7RM2", 35.9, U),
        new Body("a7S II", "ILCE-7SM2", 35.6, U),
        new Body("RX1R II", "DSC-RX1RM2", 35.9, U),
        // 1-inch type
        new Body("RX100 III", "DSC-RX100M3", ONE_INCH, U),
        new Body("RX100 IV", "DSC-RX100M4", ONE_INCH, U),
        new Body("RX100 V", "DSC-RX100M5", ONE_INCH, U),
        new Body("RX10 II", "DSC-RX10M2", ONE_INCH, U),
        new Body("RX10 III", "DSC-RX10M3", ONE_INCH, U),
        // 1/2.3-inch type
        new Body("HX60", "DSC-HX60", TYPE_1_2_3, U),
        new Body("HX60V", "DSC-HX60V", TYPE_1_2_3, U),
        new Body("HX80", "DSC-HX80", TYPE_1_2_3, U),
        new Body("HX90", "DSC-HX90", TYPE_1_2_3, U),
        new Body("HX90V", "DSC-HX90V", TYPE_1_2_3, U),
        new Body("HX400", "DSC-HX400", TYPE_1_2_3, U),
        new Body("HX400V", "DSC-HX400V", TYPE_1_2_3, U),
        new Body("WX500", "DSC-WX500", TYPE_1_2_3, U),
    };

    /** Bodies without the app platform, for the About page. */
    public static final String NO_PMCA = "a6100, a6400, a6600, a6700";

    /** Exact model match after trim + upper case; null if unknown or null. */
    public static Body find(String model) {
        if (model == null) return null;
        String m = model.trim().toUpperCase(Locale.ROOT);
        for (Body b : BODIES) if (b.model.equals(m)) return b;
        return null;
    }

    public static List<Body> all() {
        List<Body> l = new ArrayList<Body>();
        for (Body b : BODIES) l.add(b);
        return l;
    }

    public static List<Body> withStatus(Status s) {
        List<Body> l = new ArrayList<Body>();
        for (Body b : BODIES) if (b.status == s) l.add(b);
        return l;
    }

    /** "a6000, a6500" */
    public static String names(Status s) {
        StringBuilder sb = new StringBuilder();
        for (Body b : withStatus(s)) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(b.name);
        }
        return sb.toString();
    }

    /** One line for the diagnostics dump: what the app believes about this body. */
    public static String describe(String model) {
        Body b = find(model);
        if (b == null) {
            return "unknown model \"" + (model == null ? "" : model.trim()) + "\" (not in docs/BODIES.md), sensor fallback APS-C "
                    + APSC + " mm";
        }
        return b.model + " = " + b.name + ", " + (b.status == Status.TARGET ? "target" : "untested")
                + ", sensor " + b.sensorMm + " mm";
    }
}
