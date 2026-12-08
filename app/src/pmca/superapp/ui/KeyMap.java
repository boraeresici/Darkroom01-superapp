package pmca.superapp.ui;

import android.view.KeyEvent;

import pmca.superapp.core.Lang;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns key events into {@link Action}s.
 *
 * On a body, Sony keys arrive as Linux scan codes (KeyEvent.getScanCode()), the ScalarInput
 * ISV_KEY_* / ISV_DIAL_* values. Those are read by name with reflection at run time, never from
 * javac-inlined constants: ISV_KEY_ISO is 603 on a6000 and 681 on a6500 (where 603 is FOCUS_HOLD),
 * see rea-datas/sdk/divergent_constants.txt. A name missing on a body is simply not mapped.
 *
 * On a phone/emulator the ScalarInput class does not exist; a keyboard map is used instead:
 *
 *   arrows / D-pad ......... UP DOWN LEFT RIGHT        Enter / D-pad centre ... ENTER
 *   Esc, Backspace, M ...... MENU (back)               Delete (Fn+Backspace) .. DELETE
 *   [  ] ................... control wheel CCW / CW    ,  . .................. upper dial CCW / CW
 *   S ...................... shutter half (S1)         Space .................. shutter full (S2)
 *   1  2 ................... C1  C2                    F ...................... Fn
 *   D ...................... DISP                      P ...................... PLAY
 *   I ...................... ISO                       Q ...................... exit app
 *   H ...................... simulate HDMI cable (FakeDisplay only)
 */
public final class KeyMap {
    public enum Action {
        UP, DOWN, LEFT, RIGHT, ENTER, MENU, DELETE,
        WHEEL_CW, WHEEL_CCW, DIAL_CW, DIAL_CCW, DIAL2_CW, DIAL2_CCW,
        S1, S2, C1, C2, C3, FN, DISP, PLAY, ISO, AEL, MOVIE, EXIT,
        /** Keyboard only: simulate plugging/unplugging HDMI (FakeDisplay). */
        SIM_HDMI, SIM_TILT_LEFT, SIM_TILT_RIGHT
    }

    private final Map<Integer, Action> scan = new HashMap<Integer, Action>();
    private final Map<Integer, Action> keys = new HashMap<Integer, Action>();
    private final boolean sony;
    private int isoScanCode = -1;
    /** Every ScalarInput name probed, in probe order, with its code (-1 = absent on this body). */
    private final Map<String, Integer> probed = new LinkedHashMap<String, Integer>();

    /** Where ScalarInput constants come from: reflection on a body, a fixed map in tests. */
    interface ConstantSource { int code(String name); }

    public KeyMap(boolean sonyRuntime) {
        this(sonyRuntime, sonyRuntime ? reflection() : null);
    }

    private KeyMap(boolean sonyRuntime, ConstantSource src) {
        this.sony = sonyRuntime;
        if (sonyRuntime && src != null) loadScalarInput(src);
        loadKeyboard();
    }

    /**
     * A body-like map built from ScalarInput names and codes, as a body would report them (absent
     * names are simply missing). For the JVM tests of key hints on bodies with fewer keys.
     */
    public static KeyMap forConstants(final Map<String, Integer> constants) {
        return new KeyMap(true, new ConstantSource() {
            public int code(String name) {
                Integer c = constants.get(name);
                return c == null ? -1 : c.intValue();
            }
        });
    }

    private static ConstantSource reflection() {
        final Class<?> si;
        try {
            si = Class.forName("com.sony.scalar.sysutil.ScalarInput");
        } catch (Throwable t) {
            return null;
        }
        return new ConstantSource() {
            public int code(String name) {
                try {
                    Field f = si.getField(name);
                    return f.getInt(null);
                } catch (Throwable t) {
                    return -1;
                }
            }
        };
    }

    // ---------------------------------------------------------------- what this body has (BODIES F2)

    /**
     * Whether a key for this action is known here. On a body this means the ScalarInput constant
     * exists, which is not proven to mean the button exists: ⚠ a body without C1 may still define
     * ISV_KEY_CUSTOM1 (docs/BODIES.md F2). Off a body: as the keyboard map has it.
     */
    public boolean has(Action a) {
        // Sony runtime without ScalarInput (nothing probed): behave like the keyboard map, as map() does.
        if (!sony || scan.isEmpty()) return keys.containsValue(a);
        return scan.containsValue(a);
    }

    /** Short key label as printed on the body: "C1", "C2", "DISP", "Fn", "ISO" … */
    public static String keyName(Action a) {
        switch (a) {
            case C1: return "C1";
            case C2: return "C2";
            case C3: return "C3";
            case FN: return "Fn";
            case DISP: return "DISP";
            case ISO: return "ISO";
            case AEL: return "AEL";
            case PLAY: return "PLAY";
            default: return a.name();
        }
    }

    /** "Grid (C1)" when the body has C1, plain "Grid" when it does not (a5000, a5100, compacts). */
    public String withKey(String label, Action a) {
        return has(a) ? label + " (" + keyName(a) + ")" : label;
    }

    /** The live-view toast: only the shortcuts this body has. MENU is always there. */
    public String liveHint() {
        StringBuilder b = new StringBuilder(Lang.t("MENU: menu", "MENU: menü"));
        if (has(Action.C1)) b.append(Lang.t("  C1: grid", "  C1: ızgara"));
        if (has(Action.C2)) b.append(Lang.t("  C2: frame", "  C2: çerçeve"));
        if (has(Action.DISP)) b.append("  DISP: HUD");
        return b.toString();
    }

    /**
     * Every probed ScalarInput name for the diagnostics dump: "ISV_KEY_CUSTOM1=1234 C1" or
     * "ISV_KEY_CUSTOM3 absent". Empty off a body.
     */
    public List<String> keyTable() {
        List<String> l = new ArrayList<String>();
        for (Map.Entry<String, Integer> e : probed.entrySet()) {
            int code = e.getValue();
            if (code <= 0) { l.add(e.getKey() + " absent"); continue; }
            Action a = scan.get(code);
            l.add(e.getKey() + "=" + code + (a == null ? "" : " " + a.name()));
        }
        return l;
    }

    /** null if the event is not ours (let Android handle it). */
    public Action map(KeyEvent e) {
        if (sony) {
            Action a = scan.get(e.getScanCode());
            if (a != null) return a;
        }
        return keys.get(e.getKeyCode());
    }

    // ---------------------------------------------------------------- unknown keys (P0 log)

    /** Most distinct unknown codes kept; the device session reads them from the info page / logcat. */
    static final int UNKNOWN_MAX = 16;
    private final Map<String, Integer> unknown = new java.util.LinkedHashMap<String, Integer>();

    /**
     * Records a key event that mapped to no Action, e.g. a gimbal or remote over PC Remote
     * (06 §3: FUNC_REMOTE_CAPTURE 1080? HALF_SHUTTER 1079? MOVIE 1099?). Returns the log line.
     */
    public String noteUnknown(int scanCode, int keyCode) {
        String k = "scan=" + scanCode + " code=" + keyCode;
        Integer n = unknown.get(k);
        if (n != null || unknown.size() < UNKNOWN_MAX) unknown.put(k, n == null ? 1 : n + 1);
        return "unknown key " + k;
    }

    /** "scan=1080 code=0 ×2; …" or "yok". */
    public String unknownSummary() {
        if (unknown.isEmpty()) return "yok";
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : unknown.entrySet()) {
            if (b.length() > 0) b.append("; ");
            b.append(e.getKey()).append(" ×").append(e.getValue());
        }
        return b.toString();
    }

    /** Scan code the body uses for ISO, -1 when unknown (for the debug screen). */
    public int isoScanCode() { return isoScanCode; }

    public int mappedScanCodes() { return scan.size(); }

    private void loadScalarInput(ConstantSource si) {
        put(si, "ISV_KEY_UP", Action.UP);
        put(si, "ISV_KEY_DOWN", Action.DOWN);
        put(si, "ISV_KEY_LEFT", Action.LEFT);
        put(si, "ISV_KEY_RIGHT", Action.RIGHT);
        put(si, "ISV_KEY_ENTER", Action.ENTER);
        put(si, "ISV_KEY_MENU", Action.MENU);
        put(si, "ISV_KEY_SK1", Action.MENU);
        put(si, "ISV_KEY_DELETE", Action.DELETE);
        put(si, "ISV_KEY_SK2", Action.DELETE);
        put(si, "ISV_DIAL_KURU_CLOCKWISE", Action.WHEEL_CW);
        put(si, "ISV_DIAL_KURU_COUNTERCW", Action.WHEEL_CCW);
        put(si, "ISV_DIAL_1_CLOCKWISE", Action.DIAL_CW);
        put(si, "ISV_DIAL_1_COUNTERCW", Action.DIAL_CCW);
        put(si, "ISV_DIAL_2_CLOCKWISE", Action.DIAL2_CW);
        put(si, "ISV_DIAL_2_COUNTERCW", Action.DIAL2_CCW);
        put(si, "ISV_KEY_S1_1", Action.S1);
        put(si, "ISV_KEY_S2", Action.S2);
        put(si, "ISV_KEY_CUSTOM1", Action.C1);
        put(si, "ISV_KEY_CUSTOM2", Action.C2);
        put(si, "ISV_KEY_CUSTOM3", Action.C3);   // a6500 only; absent on a6000
        put(si, "ISV_KEY_FN", Action.FN);
        put(si, "ISV_KEY_DISP", Action.DISP);
        put(si, "ISV_KEY_PLAY", Action.PLAY);
        put(si, "ISV_KEY_AEL", Action.AEL);
        put(si, "ISV_KEY_STASTOP", Action.MOVIE);
        isoScanCode = put(si, "ISV_KEY_ISO", Action.ISO);
    }

    private int put(ConstantSource si, String name, Action a) {
        int code;
        try {
            code = si.code(name);
        } catch (Throwable t) {
            code = -1;
        }
        probed.put(name, code);
        if (code > 0 && !scan.containsKey(code)) scan.put(code, a);
        return code;
    }

    private void loadKeyboard() {
        keys.put(KeyEvent.KEYCODE_DPAD_UP, Action.UP);
        keys.put(KeyEvent.KEYCODE_DPAD_DOWN, Action.DOWN);
        keys.put(KeyEvent.KEYCODE_DPAD_LEFT, Action.LEFT);
        keys.put(KeyEvent.KEYCODE_DPAD_RIGHT, Action.RIGHT);
        keys.put(KeyEvent.KEYCODE_DPAD_CENTER, Action.ENTER);
        keys.put(KeyEvent.KEYCODE_ENTER, Action.ENTER);
        keys.put(111 /* KEYCODE_ESCAPE, API 11 */, Action.MENU);
        keys.put(KeyEvent.KEYCODE_DEL, Action.MENU);
        keys.put(KeyEvent.KEYCODE_M, Action.MENU);
        keys.put(112 /* KEYCODE_FORWARD_DEL, API 11 */, Action.DELETE);
        keys.put(KeyEvent.KEYCODE_LEFT_BRACKET, Action.WHEEL_CCW);
        keys.put(KeyEvent.KEYCODE_RIGHT_BRACKET, Action.WHEEL_CW);
        keys.put(KeyEvent.KEYCODE_COMMA, Action.DIAL_CCW);
        keys.put(KeyEvent.KEYCODE_PERIOD, Action.DIAL_CW);
        keys.put(KeyEvent.KEYCODE_S, Action.S1);
        keys.put(KeyEvent.KEYCODE_SPACE, Action.S2);
        keys.put(KeyEvent.KEYCODE_1, Action.C1);
        keys.put(KeyEvent.KEYCODE_2, Action.C2);
        keys.put(KeyEvent.KEYCODE_3, Action.C3);
        keys.put(KeyEvent.KEYCODE_F, Action.FN);
        keys.put(KeyEvent.KEYCODE_D, Action.DISP);
        keys.put(KeyEvent.KEYCODE_P, Action.PLAY);
        keys.put(KeyEvent.KEYCODE_I, Action.ISO);
        keys.put(KeyEvent.KEYCODE_Q, Action.EXIT);
        keys.put(KeyEvent.KEYCODE_H, Action.SIM_HDMI);
        keys.put(KeyEvent.KEYCODE_9, Action.SIM_TILT_LEFT);
        keys.put(KeyEvent.KEYCODE_0, Action.SIM_TILT_RIGHT);
    }
}
