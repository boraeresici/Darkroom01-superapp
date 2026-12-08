package pmca.superapp.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Warnings about the picture quality setting ("storage-fmt": raw / rawjpeg / a JPEG value) before a
 * roll or a recipe (THE Tether T4, prd/09 §5). Only words: nothing here changes the quality.
 * Plain JVM, unit-tested.
 */
public final class FormatCheck {
    private FormatCheck() {}

    /** What the user is about to do. */
    public static final int RECIPE = 1, ROLL = 2, APP_SHUTTER = 4;

    public static boolean hasJpeg(String storageFmt) { return storageFmt == null || !BodyQuirks.FMT_RAW.equals(storageFmt); }

    public static boolean hasRaw(String storageFmt) {
        return BodyQuirks.FMT_RAW.equals(storageFmt) || BodyQuirks.FMT_RAW_JPEG.equals(storageFmt);
    }

    /**
     * Warnings, most important first; empty when all is well or the quality is unknown (null).
     * use: a mix of RECIPE, ROLL and APP_SHUTTER.
     */
    public static List<String> check(String model, int sdk, String storageFmt, int use) {
        List<String> w = new ArrayList<String>();
        if (storageFmt == null) return w;
        if ((use & APP_SHUTTER) != 0 && BodyQuirks.rawOnlyRisk(model, sdk, storageFmt)) {
            w.add(Lang.t("RAW only on this body: the app's shutter may restart the camera. Use RAW+JPEG",
                    "Bu gövdede yalnız RAW: uygulamanın deklanşörü kamerayı yeniden başlatabilir. RAW+JPEG kullanın"));
        }
        if (!hasJpeg(storageFmt) && (use & (RECIPE | ROLL)) != 0) {
            w.add(Lang.t("RAW only: the recipe changes only JPEGs, the files will not show the film look",
                    "Yalnız RAW: tarif yalnız JPEG'i değiştirir, dosyalarda film görünümü olmaz"));
        }
        if (!hasJpeg(storageFmt) && (use & ROLL) != 0) {
            w.add(Lang.t("RAW only: the contact sheet needs JPEGs", "Yalnız RAW: kontak baskı için JPEG gerekir"));
        }
        if (hasRaw(storageFmt) && hasJpeg(storageFmt) && (use & RECIPE) != 0) {
            w.add(Lang.t("RAW+JPEG: the RAW files stay neutral, only the JPEGs carry the recipe",
                    "RAW+JPEG: RAW dosyaları nötr kalır, tarif yalnız JPEG'de"));
        }
        return w;
    }
}
