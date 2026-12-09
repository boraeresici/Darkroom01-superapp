package pmca.superapp.core;

/**
 * One engine for interval, focus stack, bracket and bulb. A {@link Program} hands out steps one at
 * a time; the sequencer runs each, waits for it to call done(), retries on failure and reports
 * progress. Time and posting come from a {@link Clock}, so the engine runs unchanged on the JVM in
 * tests, on a phone with FakeBackend, and on the camera.
 *
 * Single-threaded: everything happens on the clock's thread (the UI thread on Android).
 */
public final class Sequencer {

    public interface Clock {
        long now();
        void post(Runnable r, long delayMs);
        void cancel(Runnable r);
    }

    /** What a step reports back. Call exactly one of them, exactly once. */
    public interface Ctx {
        void done();
        void fail(String why);
        long now();
        void after(long delayMs, Runnable r);
    }

    public interface Step {
        String label();
        void run(Ctx ctx);
        /** Called when the user stops the sequence while this step is in flight. */
        void cancel();
    }

    public interface Program {
        /** Step {@code index} (0-based), or null when the program is finished. */
        Step next(int index);
        /** Total steps if known, else -1 (endless). */
        int total();
        /** Always called at the end (finished, failed or cancelled): put the camera back. */
        void cleanup();
    }

    /**
     * A program whose frames take several steps (wait + shoot, shoot + shift + settle, ...). The running screen
     * counts its frames, not its steps: {@link #counter}.
     */
    public abstract static class Framed implements Program {
        private final int per;
        protected Framed(int stepsPerFrame) { per = Math.max(1, stepsPerFrame); }
        public final int stepsPerFrame() { return per; }
    }

    /** "3 / 9" for the running screen: frames for a {@link Framed} program, else steps. Total &lt;= 0 = endless. */
    public static String counter(Program p, int index, int total) {
        int per = p instanceof Framed ? ((Framed) p).stepsPerFrame() : 1;
        int now = index / per + 1;
        if (total <= 0) return String.valueOf(now);
        int all = (total + per - 1) / per;
        return Math.min(now, all) + " / " + all;
    }

    public interface Listener {
        void onProgress(int index, int total, String label);
        void onFinished(boolean ok, String message);
    }

    /** Base step without cancel logic. */
    public abstract static class SimpleStep implements Step {
        private final String label;
        protected SimpleStep(String label) { this.label = label; }
        public String label() { return label; }
        public void cancel() {}
    }

    /** Waits a fixed time. */
    public static Step delay(final String label, final long ms) {
        return new SimpleStep(label) {
            public void run(final Ctx ctx) {
                ctx.after(ms, new Runnable() { public void run() { ctx.done(); } });
            }
        };
    }

    /** Waits until an absolute clock time; for interval timing without drift. */
    public static Step until(final String label, final long atMs) {
        return new SimpleStep(label) {
            public void run(final Ctx ctx) {
                long d = atMs - ctx.now();
                if (d <= 0) { ctx.done(); return; }
                ctx.after(d, new Runnable() { public void run() { ctx.done(); } });
            }
        };
    }

    /** Runs a piece of code; an exception counts as failure. */
    public static Step action(final String label, final Runnable r) {
        return new SimpleStep(label) {
            public void run(Ctx ctx) {
                r.run();
                ctx.done();
            }
        };
    }

    // ---------------------------------------------------------------- engine

    private final Clock clock;
    private int maxRetries = 2;
    private long retryDelayMs = 700;
    private long stepTimeoutMs = 60000;

    private Program program;
    private Listener listener;
    private Step current;
    private int index;
    private int attempt;
    private int runId; // invalidates callbacks from a previous step/run
    private boolean running;

    public Sequencer(Clock clock) { this.clock = clock; }

    public Sequencer retries(int n, long delayMs) { maxRetries = n; retryDelayMs = delayMs; return this; }

    /** A step that never calls back fails after this long. Bulb programs raise it. */
    public Sequencer stepTimeout(long ms) { stepTimeoutMs = ms; return this; }

    public boolean isRunning() { return running; }

    public int index() { return index; }

    public void start(Program p, Listener l) {
        if (running) stop();
        program = p;
        listener = l;
        index = 0;
        running = true;
        runStep(0);
    }

    /** User stop: cancels the step in flight, runs cleanup, reports onFinished(false, "stopped"). */
    public void stop() {
        if (!running) return;
        Step s = current;
        if (s != null) try { s.cancel(); } catch (RuntimeException ignored) {}
        finish(false, Lang.t("Stopped", "Durduruldu"));
    }

    private void runStep(int attemptNo) {
        if (!running) return;
        if (attemptNo == 0) {
            current = program.next(index);
            if (current == null) { finish(true, Lang.t("Done", "Tamamlandı")); return; }
            if (listener != null) listener.onProgress(index, program.total(), current.label());
        }
        attempt = attemptNo;
        final int myRun = ++runId;
        final Step step = current;
        final Runnable timeout = new Runnable() {
            public void run() { if (myRun == runId) onStepFailed(step, Lang.t("timed out", "zaman aşımı")); }
        };
        clock.post(timeout, stepTimeoutMs);
        Ctx ctx = new Ctx() {
            boolean reported;
            public void done() {
                if (reported || myRun != runId) return;
                reported = true;
                clock.cancel(timeout);
                index++;
                runStep(0);
            }
            public void fail(String why) {
                if (reported || myRun != runId) return;
                reported = true;
                clock.cancel(timeout);
                onStepFailed(step, why);
            }
            public long now() { return clock.now(); }
            public void after(long delayMs, final Runnable r) {
                clock.post(new Runnable() { public void run() { if (myRun == runId) r.run(); } }, delayMs);
            }
        };
        try {
            step.run(ctx);
        } catch (RuntimeException e) {
            ctx.fail(String.valueOf(e.getMessage()));
        }
    }

    private void onStepFailed(Step step, String why) {
        if (!running) return;
        runId++; // ignore late callbacks of the failed attempt
        try { step.cancel(); } catch (RuntimeException ignored) {}
        if (attempt < maxRetries) {
            final int next = attempt + 1;
            clock.post(new Runnable() { public void run() { runStep(next); } }, retryDelayMs);
        } else {
            finish(false, step.label() + ": " + why);
        }
    }

    private void finish(boolean ok, String msg) {
        if (!running) return;
        running = false;
        runId++;
        current = null;
        Program p = program;
        Listener l = listener;
        program = null;
        listener = null;
        String m = msg;
        try { p.cleanup(); } catch (RuntimeException e) { m = msg + Lang.t(" (cleanup error: ", " (temizlik hatası: ") + e.getMessage() + ")"; }
        if (l != null) l.onFinished(ok, m);
    }
}
