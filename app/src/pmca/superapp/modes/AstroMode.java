package pmca.superapp.modes;

import pmca.superapp.core.Lang;
import pmca.superapp.camera.CameraBackend;
import pmca.superapp.camera.CameraMath;
import pmca.superapp.camera.Caps;
import pmca.superapp.core.Sequencer;
import pmca.superapp.ui.Menu;
import pmca.superapp.ui.Strings;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Astro helper (03 §4.3): longest exposure without star trails by the 500 or the NPF rule, focus
 * to the far end, and handing the time to Bulb or Interval.
 *
 * Focal length comes from the lens (FocalLengthChangeListener / LensInfo, ⚠ raw unit, see
 * CameraMath.focalMm) or is entered by hand for manual lenses; aperture likewise. Pixel pitch is
 * the sensor width (core.SensorTable by model, APS-C when unknown) over the widest picture size
 * (Caps.pixelPitchUm).
 */
final class AstroMode {
    private AstroMode() {}

    /** 0 = from the lens. */
    static final int[] FOCAL_MM = {0, 7, 8, 10, 12, 14, 16, 18, 20, 24, 28, 30, 35, 50, 85, 135, 200};
    /** f-number ×10; 0 = from the lens. */
    static final int[] F_X10 = {0, 10, 12, 14, 18, 20, 28, 35, 40, 56, 80};
    static final double CROP = 1.5;

    static int focalIdx, fIdx;
    static boolean npfRule = true;

    static Menu.Page page(final Host h) {
        final CameraBackend cam = h.camera();
        final Caps c = cam.caps();
        Menu.Page p = new Menu.Page(Strings.ASTRO);
        p.add(new Menu.Item("Lens") {
            public String value() {
                int raw = cam.focalLengthRaw();
                return raw > 0 ? fmt(CameraMath.focalMm(raw)) + Lang.t(" mm (raw ", " mm (ham ") + raw + ")" : Lang.t("no focal length", "odak yok");
            }
            public boolean enabled() { return false; }
            public String hint() { return Lang.t("Zoom: turn the ring a little. Manual lens: enter the focal length by hand", "Zoom: halkayı biraz çevirin. Manuel lens: odak uzaklığını elle girin"); }
        });
        p.add(new Menu.ChoiceItem(Lang.t("Focal length", "Odak uzaklığı"), new Menu.Choices() {
            public int size() { return FOCAL_MM.length; }
            public String label(int i) { return FOCAL_MM[i] == 0 ? Lang.t("from lens", "lensten") : FOCAL_MM[i] + " mm"; }
            public int current() { return focalIdx; }
            public void choose(int i) { focalIdx = i; }
        }));
        p.add(new Menu.ChoiceItem(Lang.t("Aperture", "Diyafram"), new Menu.Choices() {
            public int size() { return F_X10.length; }
            public String label(int i) {
                if (F_X10[i] > 0) return "f/" + fmt(F_X10[i] / 10.0);
                int a = cam.apertureX100();
                return a > 0 ? Lang.t("from lens (f/", "lensten (f/") + fmt(a / 100.0) + ")" : Lang.t("from lens", "lensten");
            }
            public int current() { return fIdx; }
            public void choose(int i) { fIdx = i; }
        }));
        p.add(new Menu.ToggleItem(Lang.t("Rule", "Kural"), "NPF", "500", new Menu.Toggle() {
            public boolean get() { return npfRule; }
            public void set(boolean v) { npfRule = v; }
        }) {
            @Override public String hint() { return npfRule ? Lang.t("NPF: also counts aperture and pixel pitch (shorter for 24 MP)", "NPF: diyafram ve piksel aralığını da hesaba katar (24 MP için daha kısa)") : Lang.t("500 / (focal length × 1.5)", "500 / (odak × 1.5)"); }
        });
        p.add(new Menu.Item(Lang.t("Longest exposure", "En uzun pozlama")) {
            public String value() {
                double t = maxSeconds(cam);
                return t <= 0 ? Lang.t("focal length needed", "odak uzaklığı gerekli") : fmt(t) + " s  ·  " + CameraMath.formatShutter(CameraMath.SHUTTER[CameraMath.shutterIndexAtMost(t)]);
            }
            public boolean enabled() { return false; }
        });
        if (c.focusShift) {
            p.add(new Menu.ActionItem(Lang.t("Focus to infinity", "Sonsuza odakla"), Lang.t("⚠ The lens may go past ∞; check with magnification", "⚠ Lens ∞'u geçebilir; büyüterek kontrol edin"), new Runnable() {
                public void run() { focusFar(h); }
            }));
        }
        p.add(new Menu.ActionItem(Lang.t("Send to Bulb", "Bulb'a aktar"), Lang.t("Writes the time into the Bulb timer", "Süreyi Bulb zamanlayıcıya yazar"), new Runnable() {
            public void run() { toBulb(h); }
        }));
        p.add(new Menu.ActionItem(Lang.t("Send to Interval", "Interval'a aktar"), Lang.t("Shutter + interval (M mode)", "Enstantane + aralık (M modu)"), new Runnable() {
            public void run() { toInterval(h); }
        }));
        return p;
    }

    static double focalMm(CameraBackend cam) {
        return FOCAL_MM[focalIdx] > 0 ? FOCAL_MM[focalIdx] : CameraMath.focalMm(cam.focalLengthRaw());
    }

    static double fNumber(CameraBackend cam) {
        if (F_X10[fIdx] > 0) return F_X10[fIdx] / 10.0;
        int a = cam.apertureX100();
        return a > 0 ? a / 100.0 : 0;
    }

    /** Seconds; 0 if the focal length is unknown. NPF falls back to the 500 rule without an aperture. */
    static double maxSeconds(CameraBackend cam) {
        double f = focalMm(cam);
        if (f <= 0) return 0;
        double n = fNumber(cam);
        if (npfRule && n > 0) return CameraMath.npf(f, n, cam.caps().pixelPitchUm());
        return CameraMath.rule500(f, CROP);
    }

    static void toBulb(Host h) {
        double t = maxSeconds(h.camera());
        if (t <= 0) { h.toast(Lang.t("Enter the focal length first", "Önce odak uzaklığını girin")); return; }
        if (t < SequenceModes.BULB_S[0]) { h.toast(Lang.t("Time ", "Süre ") + fmt(t) + Lang.t(" s: too short for Bulb, send to Interval", " s: Bulb için kısa, Interval'a aktarın")); return; }
        int best = 0;
        for (int i = 0; i < SequenceModes.BULB_S.length; i++) if (SequenceModes.BULB_S[i] <= t) best = i;
        SequenceModes.buDur = best;
        h.toast("Bulb: " + SequenceModes.BULB_S[best] + " s");
        h.push(SequenceModes.bulb(h));
    }

    /**
     * Sets the camera shutter to the slowest 1/3 step not longer than the limit (M mode,
     * adjustShutterSpeed, ⚠ sign as in the bracket) and the interval to the next value at least
     * 2 s longer than the exposure.
     */
    static void toInterval(Host h) {
        CameraBackend cam = h.camera();
        double t = maxSeconds(cam);
        if (t <= 0) { h.toast(Lang.t("Enter the focal length first", "Önce odak uzaklığını girin")); return; }
        int cur = CameraMath.shutterIndex(cam.getShutterSpeed());
        if (cur < 0) { h.toast(Lang.t("In M mode, set the shutter to a value other than BULB", "Enstantaneyi M modunda BULB dışı bir değere alın")); return; }
        int target = CameraMath.shutterIndexAtMost(t);
        try {
            if (target != cur) cam.adjustShutterSpeed(target - cur);
        } catch (RuntimeException e) {
            h.toast(Lang.t("Could not change: ", "Değiştirilemedi: ") + e.getMessage());
            return;
        }
        int[] ss = CameraMath.SHUTTER[target];
        double need = (double) ss[0] / ss[1] + 2;
        int iv = SequenceModes.INTERVAL_S.length - 1;
        for (int i = SequenceModes.INTERVAL_S.length - 1; i >= 0; i--) if (SequenceModes.INTERVAL_S[i] >= need) iv = i;
        SequenceModes.ivInterval = iv;
        h.settingsWritten();
        h.toast(Lang.t("Shutter ", "Enstantane ") + CameraMath.formatShutter(ss) + Lang.t(", interval ", ", aralık ") + SequenceModes.INTERVAL_S[iv] + " s");
        h.push(SequenceModes.interval(h, cam.caps()));
    }

    /**
     * Manual focus, then shiftFocusPosition by the largest step toward far (+, as "Yakından uzağa"
     * in focus stack) until the body reports the end. ⚠ Many lenses go past infinity; the hint asks
     * the user to check magnified. CameraEx.startOneShotFocusDrive(FAR, speed) is the alternative
     * if this is slow on the body.
     */
    static void focusFar(Host h) {
        final CameraBackend cam = h.camera();
        Caps c = cam.caps();
        final int step = Math.max(1, Math.max(Math.abs(c.focusShiftStep.min), Math.abs(c.focusShiftStep.max)));
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("focus-mode", "manual");
        cam.write(m);
        h.settingsWritten();
        h.run(Lang.t("Focus to infinity", "Sonsuz odak"), new Sequencer.Program() {
            boolean end;
            int cur = step; // big steps first; when the body refuses one, finish with single steps
            public Sequencer.Step next(int i) {
                if (end || i >= 600) return null;
                if (i % 2 == 1) return Sequencer.delay(Lang.t("settle", "otur"), 60);
                return new Sequencer.SimpleStep(Lang.t("focus →∞", "odak →∞")) {
                    public void run(Sequencer.Ctx ctx) {
                        if (!cam.shiftFocus(cur)) { if (cur > 1) cur = 1; else end = true; }
                        ctx.done();
                    }
                };
            }
            public int total() { return -1; }
            public void cleanup() {}
        }, 10000, false);
    }

    static String fmt(double v) {
        return Math.abs(v - Math.round(v)) < 0.05 ? String.valueOf(Math.round(v)) : String.format("%.1f", v);
    }
}
