package pmca.superapp.modes;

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

    static final String TITLE = "Kalite: yalnız RAW";
    static final String SWITCH = "RAW+JPEG'e geç ve başlat";
    static final String ANYWAY = "Yine de başlat";
    static final String CANCEL = "Vazgeç";

    static void run(final Host h, final String title, final Sequencer.Program p, final long timeoutMs, final boolean dim) {
        final CameraBackend cam = h.camera();
        Caps c = cam.caps();
        String fmt = Flat.split(cam.flatten()).get(BodyQuirks.STORAGE_FMT);
        if (!BodyQuirks.rawOnlyRisk(c.bodyName, c.sdk, fmt)) {
            h.run(title, p, timeoutMs, dim);
            return;
        }
        Menu.Page q = new Menu.Page(TITLE);
        q.add(new Menu.InfoItem("a6000 + yalnız RAW", "⚠"));
        q.add(new Menu.ActionItem(SWITCH, "Çıkışta eski kaliteye döner", new Runnable() {
            public void run() {
                Map<String, String> m = new LinkedHashMap<String, String>();
                m.put(BodyQuirks.STORAGE_FMT, BodyQuirks.FMT_RAW_JPEG);
                cam.write(m);
                h.settingsWritten();
                h.pop();
                String now = Flat.split(cam.flatten()).get(BodyQuirks.STORAGE_FMT);
                if (!BodyQuirks.FMT_RAW_JPEG.equals(now)) {
                    h.toast("Kalite değiştirilemedi (" + now + "); çekim başlatılmadı");
                    return;
                }
                h.run(title, p, timeoutMs, dim);
            }
        }));
        q.add(new Menu.ActionItem(ANYWAY, "⚠ Uygulama deklanşörü kamerayı yeniden başlatabilir", new Runnable() {
            public void run() { h.pop(); h.run(title, p, timeoutMs, dim); }
        }));
        q.add(new Menu.ActionItem(CANCEL, null, new Runnable() {
            public void run() { h.pop(); }
        }));
        q.cursor = 1;
        h.push(q);
    }
}
