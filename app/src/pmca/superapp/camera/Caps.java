package pmca.superapp.camera;

import pmca.superapp.core.SensorTable;

import java.util.ArrayList;
import java.util.List;

/**
 * What the current body supports. Filled once after open() from the getSupported* / getMin* /
 * getMax* calls, so modes can hide themselves instead of failing at run time.
 */
public final class Caps {
    /** Inclusive integer range. {@code min > max} means "not supported". */
    public static final class Range {
        public final int min, max;
        public Range(int min, int max) { this.min = min; this.max = max; }
        public boolean ok() { return min <= max && !(min == 0 && max == 0); }
        public int clamp(int v) { return v < min ? min : (v > max ? max : v); }
        public static final Range NONE = new Range(1, 0);
        @Override public String toString() { return ok() ? (min + ".." + max) : "-"; }
    }

    public String bodyName = "?";
    public int sdk;

    // Recipe
    public List<String> colorModes = new ArrayList<String>();
    public List<String> whiteBalances = new ArrayList<String>();
    public List<String> pictureEffects = new ArrayList<String>();
    public List<String> droModes = new ArrayList<String>();
    public Range contrast = Range.NONE, saturation = Range.NONE, sharpness = Range.NONE;
    public Range wbAB = Range.NONE, wbGM = Range.NONE, colorTemp = Range.NONE, droLevel = Range.NONE;
    /** Ranges of integer RecipeExtras (colour depth, effect levels), by wire key. Absent = unsupported. */
    public java.util.Map<String, Range> extraRanges = new java.util.LinkedHashMap<String, Range>();
    /** Allowed values of string RecipeExtras (effect options), by wire key. Absent = unsupported. */
    public java.util.Map<String, List<String>> extraValues = new java.util.LinkedHashMap<String, List<String>>();

    /** "white-balance-shift-*" key set present (isWhiteBalanceShiftModeSupported), and its ranges (WbShift). */
    public boolean wbShiftKeys;
    public Range wbShiftLB = Range.NONE, wbShiftCC = Range.NONE;
    /** Ranges of the light-balance key set, kept so the WB method can be switched back. */
    public Range wbLightAB = Range.NONE, wbLightGM = Range.NONE;
    /** Hardware colour matrix (isRGBMatrixSupported, 07 G1). */
    public boolean rgbMatrix;

    /**
     * Points wbAB / wbGM at the ranges of the chosen WB shift key set (WbShift). The G-M range is
     * mirrored for the shift set because its sign is flipped (WbShift.CC_SIGN).
     */
    public void useWbShiftKeys(boolean shift) {
        if (shift && wbShiftKeys) {
            wbAB = wbShiftLB;
            wbGM = wbShiftCC.ok() ? new Range(-wbShiftCC.max, -wbShiftCC.min) : wbShiftCC;
        } else {
            wbAB = wbLightAB;
            wbGM = wbLightGM;
        }
    }

    // Sequences
    /** focusShift may be used: the body reports it AND BodyQuirks allows it (never on a6000). */
    public boolean focusShift;
    /** Raw isSupportedFocusShift() answer, for the info page (⚠ a6000 value unknown). */
    public boolean focusShiftReported;
    public Range focusShiftStep = Range.NONE;
    /** "focus-drive-supported" / "max-focus-drive-speed" params, for the info page; null = key absent. */
    public String focusDriveParam, maxFocusDriveSpeedParam;
    /** Exposure compensation in index units (Camera.Parameters), and the EV per index. */
    public Range expComp = Range.NONE;
    public float expCompStep = 1f / 3f;
    public boolean builtinInterval;
    public List<Integer> builtinIntervalMs = new ArrayList<Integer>();
    /** a6500 reports ui.bulb.supported; on a6000 the property does not exist, so we assume true. */
    public boolean bulb = true;
    public boolean silentShutter;
    /** ISO AUTO minimum shutter (ParametersModifier.isSupportedAutoShutterSpeedLowLimit, both bodies). */
    public boolean autoShutterLowLimit;
    /** Widest still picture, for the pixel pitch (NPF rule). 0 = unknown. */
    public int pictureWidthPx;
    /** Sensor width in mm, from SensorTable by model name; APS-C (23.5 mm) when the body is unknown. */
    public double sensorWidthMm = SensorTable.APSC_WIDTH_MM;
    /** True when the model is in SensorTable, false when sensorWidthMm is the APS-C fallback. */
    public boolean sensorKnown;

    /**
     * Pixel pitch in µm; a6000/a6500 (6000 px) ≈ 3.9. Without a picture width, 3.9 µm scaled to the
     * sensor width (exactly 3.9 on APS-C).
     */
    public double pixelPitchUm() {
        if (pictureWidthPx > 0) return sensorWidthMm * 1000.0 / pictureWidthPx;
        return sensorWidthMm == SensorTable.APSC_WIDTH_MM ? 3.9 : 3.9 * sensorWidthMm / SensorTable.APSC_WIDTH_MM;
    }

    public String summary() {
        return bodyName + " (API " + sdk + ")"
                + " focusShift=" + focusShift
                + " builtinInterval=" + builtinInterval
                + " silent=" + silentShutter;
    }
}
