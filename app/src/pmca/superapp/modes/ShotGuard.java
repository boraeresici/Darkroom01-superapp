package pmca.superapp.modes;

import pmca.superapp.core.Lang;
import pmca.superapp.camera.CameraBackend;
import pmca.superapp.camera.Caps;
import pmca.superapp.core.BodyQuirks;
import pmca.superapp.core.Flat;
import pmca.superapp.core.Sequencer;
import pmca.superapp.ui.Menu;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Start gate for every program that fires the shutter from the app. On an a6000 set to RAW only
 * it asks first (BodyQuirks.rawOnlyRisk) instead of silently changing the quality: switch to
 * RAW+JPEG for this session (SessionGuard restores it on exit), start anyway, or cancel.
 */
final class ShotGuard {
    private ShotGuard() {}

    static String title() { return Lang.t("Quality: RAW only", "Kalite: yalnız RAW"); }
    static String switchLabel() { return Lang.t("Switch to RAW+JPEG and start", "RAW+JPEG'e geç ve başlat"); }
    static String anyway() { return Lang.t("Start anyway", "Yine de başlat"); }
    static String cancel() { return Lang.t("Cancel", "Vazgeç"); }

    static void run(final Host h, final String title, final Sequencer.Program p, final long timeoutMs, final boolean dim) {
        final CameraBackend cam = h.camera();
        Caps c = cam.caps();
        String fmt = Flat.split(cam.flatten()).get(BodyQuirks.STORAGE_FMT);
        if (!BodyQuirks.rawOnlyRisk(c.bodyName, c.sdk, fmt)) {
            h.run(title, p, timeoutMs, dim);
            return;
        }
        Menu.Page q = new Menu.Page(title());
        q.add(new Menu.InfoItem(Lang.t("a6000 + RAW only", "a6000 + yalnız RAW"), "⚠"));
        q.add(new Menu.ActionItem(switchLabel(), Lang.t("The old quality comes back on exit", "Çıkışta eski kaliteye döner"), new Runnable() {
            public void run() {
                Map<String, String> m = new LinkedHashMap<String, String>();
                m.put(BodyQuirks.STORAGE_FMT, BodyQuirks.FMT_RAW_JPEG);
                cam.write(m);
                h.settingsWritten();
                h.pop();
                String now = Flat.split(cam.flatten()).get(BodyQuirks.STORAGE_FMT);
                if (!BodyQuirks.FMT_RAW_JPEG.equals(now)) {
                    h.toast(Lang.t("Could not change the quality (", "Kalite değiştirilemedi (") + now + Lang.t("); not started", "); çekim başlatılmadı"));
                    return;
                }
                h.run(title, p, timeoutMs, dim);
            }
        }));
        q.add(new Menu.ActionItem(anyway(), Lang.t("⚠ The app's shutter may reboot the camera", "⚠ Uygulama deklanşörü kamerayı yeniden başlatabilir"), new Runnable() {
            public void run() { h.pop(); h.run(title, p, timeoutMs, dim); }
        }));
        q.add(new Menu.ActionItem(cancel(), null, new Runnable() {
            public void run() { h.pop(); }
        }));
        q.cursor = 1;
        h.push(q);
    }
}
