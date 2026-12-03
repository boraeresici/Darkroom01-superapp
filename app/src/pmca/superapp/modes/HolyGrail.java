package pmca.superapp.modes;

import pmca.superapp.core.Lang;
import pmca.superapp.camera.CameraBackend;
import pmca.superapp.core.ExposureRamp;
import pmca.superapp.core.RampController;
import pmca.superapp.core.Sequencer;

/**
 * Holy Grail for the software interval: once per frame, before the shot, read the meter, shutter
 * and ISO, let {@link RampController} (pmca-timelapse, MIT) pick at most one 1/3 step, apply it.
 * Same order as pmca-timelapse ShootActivity.holyGrailSlot / applyRamp. The camera calls stay here;
 * the decision is pure core code.
 *
 * Needs M mode and a fixed ISO for the full ramp; ISO AUTO ramps the shutter only (ISO unknown).
 */
final class HolyGrail {
    /** Last meter reading in 1/3 EV; null until the body sends one. */
    private Integer lastThirds;
    private boolean meterOk;
    private final CameraBackend cam;
    private final RampController ctl;
    private String status = Lang.t("HG: waiting for the meter", "HG: ölçüm bekleniyor");

    HolyGrail(CameraBackend cam, double intervalSec, int maxIsoIndex, boolean lenr) {
        this.cam = cam;
        RampController.Settings s = new RampController.Settings();
        s.holyGrail = true;
        s.interval = intervalSec;
        s.useCurrentExposure = true;           // the first reading is the target
        s.maxShutterSpeedIndex = ExposureRamp.Tables.DEFAULT.shutterCount() - 1; // only the interval clamps
        s.maxISOIndex = maxIsoIndex;
        s.cooldown = 3;
        s.averageExposureAmount = 3;           // the live meter is noisy
        s.deadbandIndex = 3;                   // 0.3 EV
        s.holyGrailAllowExposureUp = true;     // sunset
        s.holyGrailAllowExposureDown = true;   // sunrise
        ctl = new RampController(new ExposureRamp(), s, 1, lenr); // LENR on: each frame costs twice its exposure
    }

    private boolean started;

    /** Idempotent: the sequencer may ask for step 0 again on a retry. */
    void start() {
        if (started) return;
        started = true;
        meterOk = cam.setMeterListener(new CameraBackend.MeterListener() {
            public void onEv(int thirds) {
                lastThirds = thirds;
                ctl.onMeter(ExposureRamp.thirdsToEv(thirds));
            }
        });
        if (!meterOk) status = Lang.t("HG: the body sends no meter reading", "HG: gövde ölçüm göndermiyor");
    }

    void stop() { if (started) cam.setMeterListener(null); started = false; }

    /** Last meter reading in 1/3 EV, or null. */
    Integer lastThirds() { return lastThirds; }

    /** Short text for the progress line, e.g. "HG 1/30 ISO 400". */
    String status() { return status; }

    /** One slot; never fails the sequence (a refused step is retried on the next frame). */
    Sequencer.Step step(final String label) {
        return new Sequencer.SimpleStep(label) {
            public void run(Sequencer.Ctx ctx) {
                slot();
                ctx.done();
            }
        };
    }

    void slot() {
        if (!meterOk || lastThirds == null) return;
        ExposureRamp.Tables t = ctl.tables();
        int[] ss = cam.getShutterSpeed();
        int ssIdx = ss == null ? ExposureRamp.UNKNOWN : t.shutterIndex(ss[0], ss[1]);
        int iso = cam.getIso();
        int isoIdx = t.isoIndex(iso);
        ExposureRamp.Action a = ctl.onSlot(ExposureRamp.thirdsToEv(lastThirds), ssIdx, isoIdx);
        boolean ok = a.isNone() || apply(a);
        ctl.onApplied(a, ok);
        int si = ctl.shutterIndex(), ii = ctl.isoIndex();
        status = "HG " + (si >= 0 ? pmca.superapp.camera.CameraMath.formatShutter(t.shutterAt(si)) : "?")
                + " ISO " + (ii >= 0 ? String.valueOf(t.isoAt(ii)) : "AUTO")
                + (a.isNone() ? "" : (ok ? " ↻" : " ✗"));
    }

    private boolean apply(ExposureRamp.Action a) {
        try {
            switch (a.kind) {
                case SHUTTER_LONGER: cam.adjustShutterSpeed(1); return true;   // + = longer
                case SHUTTER_SHORTER: cam.adjustShutterSpeed(-1); return true;
                default: return cam.setIso(ctl.isoValueAfter(a));
            }
        } catch (RuntimeException e) {
            return false;
        }
    }

    RampController controller() { return ctl; }
}
