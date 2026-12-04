package pmca.superapp.core;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Which keys carry the white-balance shift (A-B amber-blue, G-M green-magenta). Plain JVM.
 *
 * The firmware has two separate sets (a6000 3.21 and a6500 1.06, CameraEx.java):
 *  - setLightBalanceForWhiteBalance / setColorCompensationForWhiteBalance write
 *    "light-balance-for-white-balance" / "color-compensation-for-white-balance". The recipe model
 *    always uses these names (profiles stay comparable).
 *  - setWhiteBalanceShiftLB / CC / Mode write "white-balance-shift-lb" / "-cc" / "-mode".
 *    JPEGCAM uses this set, with mode=true and the G-M value negated (method only, no code taken).
 *
 * ⚠ Which one matches the A-B/G-M of the camera's own WB menu and the JPEG is the open question
 * README ⚠5; the user picks the method until the first camera session decides it. In SHIFT mode the
 * backend translates the recipe keys to the shift keys on write and back on read.
 */
public final class WbShift {
    private WbShift() {}

    public static final String MODE = "white-balance-shift-mode";
    public static final String LB = "white-balance-shift-lb";
    public static final String CC = "white-balance-shift-cc";
    /** G-M sign in the shift set relative to ours. ⚠ -1 follows JPEGCAM; verify on the body. */
    public static final int CC_SIGN = -1;

    /**
     * A copy of an ordered wire map with the A-B / G-M entries replaced by the shift keys (mode first,
     * at the position of the first of them). Other entries keep their order.
     */
    public static Map<String, String> toShiftKeys(Map<String, String> kv) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> e : kv.entrySet()) {
            String k = e.getKey();
            if (Recipe.K_WB_AB.equals(k) || Recipe.K_WB_GM.equals(k)) {
                if (!out.containsKey(MODE)) out.put(MODE, "true");
                if (Recipe.K_WB_AB.equals(k)) out.put(LB, e.getValue());
                else out.put(CC, negate(e.getValue()));
            } else {
                out.put(k, e.getValue());
            }
        }
        return out;
    }

    /** Fills the recipe's A-B / G-M keys from the shift keys of a flatten() map (0 while shift mode is off). */
    public static Map<String, String> fromShiftKeys(Map<String, String> flat) {
        Map<String, String> out = new LinkedHashMap<String, String>(flat);
        boolean on = "true".equalsIgnoreCase(flat.get(MODE));
        if (flat.containsKey(LB)) out.put(Recipe.K_WB_AB, on ? flat.get(LB) : "0");
        if (flat.containsKey(CC)) out.put(Recipe.K_WB_GM, on ? negate(flat.get(CC)) : "0");
        return out;
    }

    private static String negate(String v) {
        try {
            return String.valueOf(CC_SIGN * Integer.parseInt(v.trim()));
        } catch (RuntimeException e) {
            return v;
        }
    }
}
