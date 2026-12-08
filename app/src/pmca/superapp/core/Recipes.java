package pmca.superapp.core;

import pmca.superapp.camera.Caps;

import java.util.ArrayList;
import java.util.List;

/**
 * Starter recipes and validation against what the body supports. The starters are our own
 * starting points (not copied from any other app); tune them on the camera.
 * Plain JVM, unit-tested.
 */
public final class Recipes {
    private Recipes() {}

    public static List<ProfileStore.Profile> starters() {
        List<ProfileStore.Profile> l = new ArrayList<ProfileStore.Profile>();
        Recipe r;

        r = new Recipe();
        r.colorMode = "neutral"; r.contrast = -1; r.saturation = -1; r.sharpness = -1;
        r.pictureEffect = "off"; r.droMode = "auto";
        l.add(new ProfileStore.Profile(Lang.t("Soft Negative", "Yumuşak Negatif"), r, FilmMeta.of(FilmMeta.NEG, 400, 36, Lang.t("soft", "yumuşak"))));

        r = new Recipe();
        r.colorMode = "standard"; r.contrast = 1; r.saturation = -2; r.sharpness = 0;
        r.whiteBalance = "auto"; r.wbAB = -1; r.wbGM = 0; r.pictureEffect = "off"; r.droMode = "off";
        l.add(new ProfileStore.Profile(Lang.t("Cool Chrome", "Soğuk Krom"), r, FilmMeta.of(FilmMeta.SLIDE, 100, 36, Lang.t("cool", "soğuk"))));

        r = new Recipe();
        r.colorMode = "portrait"; r.contrast = 0; r.saturation = 0; r.sharpness = -1;
        r.whiteBalance = "auto"; r.wbAB = 2; r.wbGM = 0; r.pictureEffect = "off";
        l.add(new ProfileStore.Profile(Lang.t("Warm Portrait", "Sıcak Portre"), r, FilmMeta.of(FilmMeta.NEG, 160, 36, Lang.t("warm", "sıcak"), Lang.t("skin", "ten"))));

        r = new Recipe();
        r.colorMode = "mono"; r.contrast = 2; r.saturation = 0; r.sharpness = 1;
        r.pictureEffect = "off"; r.droMode = "off";
        l.add(new ProfileStore.Profile(Lang.t("Hard Mono", "Sert Mono"), r, FilmMeta.of(FilmMeta.BW, 400, 36, Lang.t("contrast", "kontrast"))));

        // ---- Instant / film looks (02 §5.3, §6). Our own interpretation: the numbers only take their
        // direction from tools/lut_fit.py measurements of the RawTherapee Film Simulation HaldCLUTs
        // (CC BY-SA 4.0, laptop only; raw results in tools/lut_results/). Layer-1 scale factors are
        // still ⚠ uncalibrated, so these are starting points to tune on the body (02 §5 step 4).
        // exposure-compensation is in index units (1 = 1/3 EV).

        // From "Fuji FP-100c 3" / "Cool 3": landscape base, C 0, S 0, AB +1, EV +2/3,
        // depth Y+4 G+2 C-3 B-3 R-1 M+1. Sharpness -1 and DRO auto are ours (soft instant print).
        // Creative Style based → works with RAW.
        r = new Recipe();
        r.colorMode = "landscape"; r.contrast = 0; r.saturation = 0; r.sharpness = -1;
        r.whiteBalance = "auto"; r.wbAB = 1; r.wbGM = 0; r.pictureEffect = "off"; r.droMode = "auto";
        r.setExtra(RecipeExtras.K_EXPOSURE, 2);
        depth(r, -1, 4, 2, -3, -3, 1);
        l.add(new ProfileStore.Profile(Lang.t("Instant (soft)", "Anlık (yumuşak)"), r, FilmMeta.of(FilmMeta.INSTANT, 640, 10)));

        // Same FP-100c direction (AB +1, EV +2/3) on the toy-camera effect for the vignette.
        // Picture Effect → the Creative Style and colour depth are ignored, JPEG only.
        r = new Recipe();
        r.whiteBalance = "auto"; r.wbAB = 1; r.wbGM = 0;
        r.pictureEffect = "toy-camera"; r.setExtra("pe-toy-camera-effect", "normal");
        r.setExtra(RecipeExtras.K_EXPOSURE, 2);
        l.add(new ProfileStore.Profile(Lang.t("Instant (vignette, JPEG)", "Anlık (vinyetli, JPEG)"), r, FilmMeta.of(FilmMeta.INSTANT, 640, 10, Lang.t("vignette", "vinyet"))));

        // From "Polaroid PX-70 Warm 3": standard base, C +3, S -3, AB +7, GM +3, EV +1/3,
        // depth R+4 Y-4 G-2 C-4 M+6. Tempered to about half (the fit hits the slider limits) and
        // contrast kept at +1: the LUT's lifted blacks (0.12), rolled-off whites (0.94) and
        // blue-shadow / amber-highlight split tone are outside layer 1 (02 §6).
        r = new Recipe();
        r.colorMode = "standard"; r.contrast = 1; r.saturation = -2; r.sharpness = 0;
        r.whiteBalance = "auto"; r.wbAB = 4; r.wbGM = 2; r.pictureEffect = "off"; r.droMode = "off";
        r.setExtra(RecipeExtras.K_EXPOSURE, 1);
        depth(r, 3, -3, -1, -3, 0, 3);
        l.add(new ProfileStore.Profile(Lang.t("Polaroid warm", "Polaroid sıcak"), r, FilmMeta.of(FilmMeta.INSTANT, 640, 8, Lang.t("warm", "sıcak"))));

        // From "Polaroid 669 3": standard base, C +2, S 0, AB -4, GM -1, EV +1/3,
        // depth R-3 Y+5 G+2 C-1 B-1 M-1. AB softened to -3; black lift (0.11) is outside layer 1.
        r = new Recipe();
        r.colorMode = "standard"; r.contrast = 2; r.saturation = 0; r.sharpness = 0;
        r.whiteBalance = "auto"; r.wbAB = -3; r.wbGM = -1; r.pictureEffect = "off"; r.droMode = "off";
        r.setExtra(RecipeExtras.K_EXPOSURE, 1);
        depth(r, -3, 4, 2, -1, -1, -1);
        l.add(new ProfileStore.Profile(Lang.t("Faded cool", "Soluk soğuk"), r, FilmMeta.of(FilmMeta.SLIDE, 100, 36, Lang.t("faded", "soluk"))));

        // From "Kodak Portra 400 2": the fit picks vivid (S ratio 1.27), EV +2/3, AB -1,
        // depth R+2 G+1 C-2 B-2 M+2. We use the portrait base with S +1 instead (skin first)
        // and keep WB neutral.
        r = new Recipe();
        r.colorMode = "portrait"; r.contrast = 0; r.saturation = 1; r.sharpness = -1;
        r.whiteBalance = "auto"; r.wbAB = 0; r.wbGM = 0; r.pictureEffect = "off"; r.droMode = "auto";
        r.setExtra(RecipeExtras.K_EXPOSURE, 2);
        depth(r, 2, 0, 1, -2, -2, 2);
        l.add(new ProfileStore.Profile(Lang.t("Portrait film", "Portre filmi"), r, FilmMeta.of(FilmMeta.NEG, 400, 36, Lang.t("skin", "ten"))));

        // From "Kodak TRI-X 400 2": mono, C +3 (mid slope 1.29), EV +1/3.
        r = new Recipe();
        r.colorMode = "mono"; r.contrast = 3; r.saturation = 0; r.sharpness = 1;
        r.pictureEffect = "off"; r.droMode = "off";
        r.setExtra(RecipeExtras.K_EXPOSURE, 1);
        l.add(new ProfileStore.Profile(Lang.t("Night mono", "Gece mono"), r, FilmMeta.of(FilmMeta.BW, 3200, 36, Lang.t("night", "gece"))));

        r = new Recipe();
        r.colorMode = "standard"; r.contrast = 0; r.saturation = 0; r.sharpness = 0;
        r.whiteBalance = "auto"; r.wbAB = 0; r.wbGM = 0; r.pictureEffect = "off"; r.droMode = "off";
        l.add(new ProfileStore.Profile(Lang.t("Reset (Standard)", "Sıfırla (Standart)"), r));
        return l;
    }

    /** Colour depth in Sony's channel names; order red, yellow, green, cyan, blue, magenta (lut_fit order). */
    private static void depth(Recipe r, int red, int yellow, int green, int cyan, int blue, int magenta) {
        r.setExtra(RecipeExtras.depthKey("red"), red);
        r.setExtra(RecipeExtras.depthKey("yellow"), yellow);
        r.setExtra(RecipeExtras.depthKey("green"), green);
        r.setExtra(RecipeExtras.depthKey("cyan"), cyan);
        r.setExtra(RecipeExtras.depthKey("blue"), blue);
        r.setExtra(RecipeExtras.depthKey("magenta"), magenta);
    }

    /**
     * A copy with every field the body cannot take removed or clamped. The returned list of
     * warnings names what was dropped.
     */
    public static Recipe sanitize(Recipe in, Caps c, List<String> warnings) {
        Recipe r = in.copy();
        r.colorMode = inList(r.colorMode, c.colorModes, "Creative Style", warnings);
        r.whiteBalance = inList(r.whiteBalance, c.whiteBalances, Lang.t("White balance", "Beyaz dengesi"), warnings);
        r.pictureEffect = inList(r.pictureEffect, c.pictureEffects, "Picture Effect", warnings);
        r.droMode = inList(r.droMode, c.droModes, "DRO", warnings);
        r.contrast = inRange(r.contrast, c.contrast, Lang.t("Contrast", "Kontrast"), warnings);
        r.saturation = inRange(r.saturation, c.saturation, Lang.t("Saturation", "Doygunluk"), warnings);
        r.sharpness = inRange(r.sharpness, c.sharpness, Lang.t("Sharpness", "Keskinlik"), warnings);
        r.wbAB = inRange(r.wbAB, c.wbAB, "WB A-B", warnings);
        r.wbGM = inRange(r.wbGM, c.wbGM, "WB G-M", warnings);
        r.colorTemp = inRange(r.colorTemp, c.colorTemp, Lang.t("Colour temperature", "Renk sıcaklığı"), warnings);
        r.droLevel = inRange(r.droLevel, c.droLevel, Lang.t("DRO level", "DRO seviyesi"), warnings);
        for (RecipeExtras.Def d : RecipeExtras.ALL) {
            String v = r.extra.get(d.key);
            if (v == null) continue;
            if (d.key.equals(RgbMatrix.K_MATRIX)) {
                int[] m = RgbMatrix.parse(v);
                if (!c.rgbMatrix) r.setExtra(d.key, drop(d.label(), warnings));
                else if (m == null) r.setExtra(d.key, drop(d.label() + " '" + v + "'", warnings));
                else r.setExtra(d.key, RgbMatrix.format(RgbMatrix.clamp(m)));
            } else if (d.key.equals(RecipeExtras.K_MIN_SHUTTER)) {
                Integer raw = r.extraInt(d.key);
                int i = raw == null ? -1 : pmca.superapp.camera.CameraMath.minShutterIndex(raw);
                r.setExtra(d.key, !c.autoShutterLowLimit || i < 0 ? drop(d.label(), warnings)
                        : Integer.valueOf(pmca.superapp.camera.CameraMath.MIN_SHUTTER_RAW[i]));
            } else if (d.isInt) {
                Caps.Range range = d.key.equals(RecipeExtras.K_EXPOSURE) ? c.expComp : c.extraRanges.get(d.key);
                Integer n = inRange(r.extraInt(d.key), range == null ? Caps.Range.NONE : range, d.label(), warnings);
                r.setExtra(d.key, n);
            } else {
                List<String> values = c.extraValues.get(d.key);
                // Unlike the core lists, an unknown option list means "not supported": drop it.
                r.setExtra(d.key, values == null ? drop(d.label(), warnings) : inList(v, values, d.label(), warnings));
            }
        }
        // A colour temperature without the colour-temp white balance does nothing; keep the pair.
        if (r.colorTemp != null && r.whiteBalance != null && !Recipe.WB_COLOR_TEMP.equals(r.whiteBalance)) {
            r.colorTemp = null;
        }
        return r;
    }

    private static String drop(String what, List<String> w) {
        if (w != null) w.add(what + Lang.t(" not supported", " desteklenmiyor"));
        return null;
    }

    private static String inList(String v, List<String> supported, String what, List<String> w) {
        if (v == null) return null;
        if (supported.isEmpty() || supported.contains(v)) return v;
        if (w != null) w.add(what + ": '" + v + Lang.t("' not available", "' yok"));
        return null;
    }

    private static Integer inRange(Integer v, Caps.Range range, String what, List<String> w) {
        if (v == null) return null;
        if (!range.ok()) {
            if (w != null) w.add(what + Lang.t(" not supported", " desteklenmiyor"));
            return null;
        }
        int c = range.clamp(v);
        if (c != v && w != null) w.add(what + " " + v + " → " + c);
        return c;
    }
}
