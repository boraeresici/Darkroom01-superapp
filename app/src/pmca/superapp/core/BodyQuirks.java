package pmca.superapp.core;

/**
 * Known body bugs that the getSupported* answers do not reveal. Pure Java, so CoreTests cover it.
 *
 * a6000 (and the other API-10 PMCA bodies) is recognised by model name or, if the name is
 * missing, by API level 10: a6500 runs API 16. See 06_kod_alim_plani.md §1.
 */
public final class BodyQuirks {
    private BodyQuirks() {}

    public static final String STORAGE_FMT = "storage-fmt";
    public static final String FMT_RAW = "raw";
    public static final String FMT_RAW_JPEG = "rawjpeg";

    /** a6000-generation body (API 10). */
    public static boolean isGen1(String model, int sdk) {
        if (model != null && model.toUpperCase(java.util.Locale.ROOT).indexOf("ILCE-6000") >= 0) return true;
        return sdk > 0 && sdk <= 10;
    }

    /**
     * Whether shiftFocusPosition may be called. It freezes the a6000 completely (OM-Kamera
     * Sequencer.java:1003, sony-pmca-webcontrol docs/API.md:100), whatever isSupportedFocusShift()
     * says, so the a6000 generation is blocked outright.
     */
    public static boolean focusShiftAllowed(String model, int sdk, boolean bodyReports) {
        return bodyReports && !isGen1(model, sdk);
    }

    /**
     * True when an app-driven shutter may reboot the body: a6000 with quality RAW only
     * (Recipe Lab issue #100, seen on the Camera.takePicture path; ⚠ not proven for
     * burstableTakePicture). storageFmt is the "storage-fmt" value, null if the key is absent.
     */
    public static boolean rawOnlyRisk(String model, int sdk, String storageFmt) {
        return isGen1(model, sdk) && FMT_RAW.equals(storageFmt);
    }
}
