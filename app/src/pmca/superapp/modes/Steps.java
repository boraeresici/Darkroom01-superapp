package pmca.superapp.modes;

import pmca.superapp.core.Lang;
import pmca.superapp.camera.CameraBackend;
import pmca.superapp.core.Sequencer;

/** Camera steps shared by the sequence modes. */
final class Steps {
    private Steps() {}

    /**
     * One picture. Waits briefly while the body reports an inhibition (00_on_kontrol §3), then
     * shoots anyway; a refused/failed shot is a step failure, so the sequencer retries it.
     */
    static Sequencer.Step shoot(final CameraBackend cam, final String label) {
        return new Sequencer.SimpleStep(label) {
            public void run(final Sequencer.Ctx ctx) { attempt(ctx, 0); }

            private void attempt(final Sequencer.Ctx ctx, final int waited) {
                if (cam.inhibition() != 0 && waited < 5) {
                    ctx.after(300, new Runnable() { public void run() { attempt(ctx, waited + 1); } });
                    return;
                }
                cam.takePicture(new CameraBackend.ShotCallback() {
                    public void onShot(boolean ok) {
                        if (ok) ctx.done(); else ctx.fail(Lang.t("shot failed", "çekim hatası"));
                    }
                });
            }
        };
    }

    /**
     * BULB exposure of {@code ms}: hold, wait, release, then wait for the frame callback.
     * ⚠ hold/release semantics to verify on the body (see SonyBackend.bulbStart). {@code timer} runs
     * from the hold until the frame callback or a stop (the HUD bulb timer icon).
     */
    static Sequencer.Step bulb(final CameraBackend cam, final long ms, String label, final pmca.superapp.core.StatusIcons.BulbTimer timer) {
        return new Sequencer.Step() {
            boolean held;
            public String label() { return label0; }
            private final String label0 = label;
            public void run(final Sequencer.Ctx ctx) {
                held = true;
                timer.start(ctx.now(), ms);
                cam.bulbStart(new CameraBackend.ShotCallback() {
                    public void onShot(boolean ok) {
                        held = false;
                        timer.stop();
                        if (ok) ctx.done(); else ctx.fail(Lang.t("exposure failed", "pozlama hatası"));
                    }
                });
                ctx.after(ms, new Runnable() {
                    public void run() {
                        if (held) cam.bulbStop();
                    }
                });
            }
            public void cancel() {
                timer.stop();
                if (held) { held = false; try { cam.bulbStop(); } catch (RuntimeException ignored) {} }
            }
        };
    }
}
