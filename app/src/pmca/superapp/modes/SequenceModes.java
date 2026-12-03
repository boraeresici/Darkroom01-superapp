package pmca.superapp.modes;

import pmca.superapp.camera.CameraBackend;
import pmca.superapp.camera.CameraMath;
import pmca.superapp.camera.Caps;
import pmca.superapp.core.ExposureRamp;
import pmca.superapp.core.Sequencer;
import pmca.superapp.ui.Menu;
import pmca.superapp.ui.Strings;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Interval, focus stack, exposure bracket and bulb, all on the one {@link Sequencer}.
 * Settings live for the app session (static), which is enough for a field tool.
 */
final class SequenceModes {
    private SequenceModes() {}

    // value lists (0 = endless where it applies)
    static final int[] INTERVAL_S = {1, 2, 3, 4, 5, 8, 10, 15, 20, 30, 45, 60, 90, 120, 300, 600, 900, 1800, 3600};
    private static final int[] COUNT = {0, 5, 10, 20, 30, 50, 100, 150, 200, 300, 500, 750, 1000, 2000};
    private static final int[] DELAY_S = {0, 2, 5, 10, 30, 60, 120, 300, 600, 1800, 3600};
    private static final int[] STACK_N = {3, 5, 8, 10, 12, 15, 20, 25, 30, 40, 50, 75, 100, 150, 200};
    private static final int[] SETTLE_MS = {150, 250, 400, 600, 800, 1000, 1500, 2000};
    private static final int[] BRACKET_N = {3, 5, 7, 9};
    private static final int[] BRACKET_THIRDS = {1, 2, 3, 4, 5, 6, 9};
    static final int[] BULB_S = {5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 240, 300, 480, 600, 900, 1200, 1800, 2700, 3600};
    private static final int[] BULB_REPEAT = {1, 2, 3, 5, 10, 20, 30, 50, 100, 0};
    private static final int[] GAP_S = {1, 2, 3, 5, 10, 20, 30, 60};

    // interval
    static int ivInterval = 4, ivCount = 6, ivDelay = 0; // indexes into the arrays above
    static boolean ivBuiltin;
    // Holy Grail (software interval only); max ISO as an index into ExposureRamp.ISO_VALUES
    static boolean ivHolyGrail;
    static int ivHgMaxIso = ExposureRamp.DEFAULT_MAX_ISO_INDEX;
    private static final int HG_ISO_MIN_INDEX = 9, HG_ISO_MAX_INDEX = 27; // 400 .. 25600
    // focus stack
    static int fsCount = 3, fsStep = 1, fsSettle = 2;
    static boolean fsFar = true, fsSetMf = true;
    // bracket
    static int brCount = 0, brStep = 2;
    static boolean brShutter;
    // bulb
    static int buDur = 4, buRepeat = 0, buGap = 1;
    // interval, focus stack and bulb: screen off while running (03 §4.2)
    static boolean dimScreen;

    static void addTo(Menu.Page root, final Host h, final Caps c) {
        root.add(new Menu.ActionItem(Strings.INTERVAL, c.builtinInterval ? "Yazılım ya da dahili (a6500)" : "Yazılım zamanlayıcı", new Runnable() {
            public void run() { h.push(interval(h, c)); }
        }));
        if (c.focusShift) {
            root.add(new Menu.ActionItem(Strings.FOCUS, "Odak kaydırarak seri çekim", new Runnable() {
                public void run() { h.push(focusStack(h, c)); }
            }));
        } else {
            root.add(new Menu.InfoItem(Strings.FOCUS, "gövde desteklemiyor"));
        }
        root.add(new Menu.ActionItem(Strings.BRACKET, "3–9 kare, telafi ya da enstantane", new Runnable() {
            public void run() { h.push(bracket(h, c)); }
        }));
        if (c.bulb) {
            root.add(new Menu.ActionItem(Strings.BULB, "M + BULB, zamanlı uzun pozlama", new Runnable() {
                public void run() { h.push(bulb(h)); }
            }));
        }
    }

    // ---------------------------------------------------------------- interval

    static Menu.Page interval(final Host h, final Caps c) {
        if (!c.builtinInterval) ivBuiltin = false;
        Menu.Page p = new Menu.Page(Strings.INTERVAL);
        p.add(pick("Aralık", INTERVAL_S, "s", new Idx() { public int get() { return ivInterval; } public void set(int i) { ivInterval = i; } }));
        p.add(pick("Kare sayısı", COUNT, "", new Idx() { public int get() { return ivCount; } public void set(int i) { ivCount = i; } }));
        p.add(pick("Başlangıç gecikmesi", DELAY_S, "s", new Idx() { public int get() { return ivDelay; } public void set(int i) { ivDelay = i; } }));
        if (c.builtinInterval) {
            p.add(new Menu.ToggleItem("Yöntem", "Dahili", "Yazılım", new Menu.Toggle() {
                public boolean get() { return ivBuiltin; }
                public void set(boolean v) { ivBuiltin = v; }
            }) {
                @Override public String hint() { return "Dahili: gövdenin interval kaydı (⚠ cihazda doğrulanacak)"; }
            });
        }
        p.add(new Menu.ToggleItem("Holy Grail", Strings.ON, Strings.OFF, new Menu.Toggle() {
            public boolean get() { return ivHolyGrail; }
            public void set(boolean v) { ivHolyGrail = v; }
        }) {
            @Override public String hint() { return "Gün batımı/doğumu: ölçüme göre enstantane, sonra ISO (M modu, sabit ISO; yalnız Yazılım)"; }
        });
        p.add(new Menu.Item("Holy Grail maks. ISO") {
            public String value() { return String.valueOf(ExposureRamp.ISO_VALUES[ivHgMaxIso]); }
            public boolean enabled() { return ivHolyGrail; }
            public boolean adjust(int dir) {
                int n = Math.max(HG_ISO_MIN_INDEX, Math.min(HG_ISO_MAX_INDEX, ivHgMaxIso + dir));
                if (n == ivHgMaxIso) return false;
                ivHgMaxIso = n;
                return true;
            }
            public boolean activate() { return false; }
        });
        p.add(new Menu.Item("Toplam süre") {
            public String value() {
                int n = COUNT[ivCount];
                return n == 0 ? "sınırsız" : CameraMath.formatDuration(1000L * (DELAY_S[ivDelay] + (long) INTERVAL_S[ivInterval] * (n - 1)));
            }
            public boolean enabled() { return false; }
        });
        p.add(dimItem());
        p.add(new Menu.ActionItem(Strings.START, null, new Runnable() {
            public void run() { startInterval(h, c); }
        }));
        return p;
    }

    static void startInterval(Host h, Caps c) {
        final CameraBackend cam = h.camera();
        final long iv = INTERVAL_S[ivInterval] * 1000L, delay = DELAY_S[ivDelay] * 1000L;
        final int n = COUNT[ivCount];
        if (ivBuiltin && c.builtinInterval) {
            final int ms = nearest(c.builtinIntervalMs, (int) iv);
            ShotGuard.run(h, "Interval (dahili)", builtinInterval(cam, ms, delay, n), n == 0 ? Long.MAX_VALUE / 4 : delay + (long) ms * n + 120000, dimScreen);
            return;
        }
        final HolyGrail hg = ivHolyGrail ? new HolyGrail(cam, iv / 1000.0, ivHgMaxIso) : null;
        final int per = hg == null ? 2 : 3; // wait, [ramp], shoot
        ShotGuard.run(h, hg == null ? "Interval" : "Interval + Holy Grail", new Sequencer.Program() {
            long t0 = -1;
            public Sequencer.Step next(int i) {
                int k = i / per, j = i % per;
                if (n > 0 && k >= n) return null;
                if (i == 0 && hg != null) hg.start();
                if (j == 1 && hg != null) return hg.step("ölçüm " + (k + 1));
                if (j == 0) {
                    return new Sequencer.SimpleStep("bekle") {
                        public void run(final Sequencer.Ctx ctx) {
                            if (t0 < 0) t0 = ctx.now() + delay;     // absolute schedule: no drift
                            Sequencer.until("bekle", t0 + k * iv).run(ctx);
                        }
                    };
                }
                return Steps.shoot(cam, "kare " + (k + 1) + (hg == null ? "" : "  " + hg.status()));
            }
            public int total() { return n == 0 ? -1 : per * n; }
            public void cleanup() { if (hg != null) hg.stop(); }
        }, Math.max(iv, delay) + 60000, dimScreen);
    }

    private static Sequencer.Program builtinInterval(final CameraBackend cam, final int ms, final long delay, final int n) {
        return new Sequencer.Program() {
            public Sequencer.Step next(int i) {
                switch (i) {
                    case 0: return Sequencer.delay("gecikme", delay);
                    case 1: return new Sequencer.SimpleStep("dahili başlat") {
                        public void run(final Sequencer.Ctx ctx) {
                            cam.startBuiltinInterval(ms, new CameraBackend.IntervalListener() {
                                public void onStarted(boolean ok) { if (ok) ctx.done(); else ctx.fail("başlamadı"); }
                                public void onStopped() {}
                            });
                        }
                    };
                    case 2: return n == 0
                            ? new Sequencer.SimpleStep("çekiyor (sınırsız)") { public void run(Sequencer.Ctx ctx) {} }
                            : Sequencer.delay("çekiyor", (long) ms * n);
                    default: return null;
                }
            }
            public int total() { return 3; }
            public void cleanup() { cam.stopBuiltinInterval(); }
        };
    }

    // ---------------------------------------------------------------- focus stack

    static Menu.Page focusStack(final Host h, final Caps c) {
        final int maxStep = Math.max(1, Math.max(Math.abs(c.focusShiftStep.min), Math.abs(c.focusShiftStep.max)));
        fsStep = Math.min(fsStep, maxStep);
        Menu.Page p = new Menu.Page(Strings.FOCUS);
        p.add(pick("Kare sayısı", STACK_N, "", new Idx() { public int get() { return fsCount; } public void set(int i) { fsCount = i; } }));
        p.add(new Menu.IntItem("Adım büyüklüğü", 1, maxStep, 1, null,
                new Menu.IntGetter() { public int get() { return fsStep; } },
                new Menu.IntSetter() { public void set(int v) { fsStep = v; } }) {
            @Override public String hint() { return "Küçük = ince adım (makro), büyük = manzara"; }
        });
        p.add(new Menu.ToggleItem("Yön", "Yakından uzağa", "Uzaktan yakına", new Menu.Toggle() {
            public boolean get() { return fsFar; }
            public void set(boolean v) { fsFar = v; }
        }) {
            @Override public String hint() { return "Önce odağı başlangıç noktasına elle getirin"; }
        });
        p.add(pick("Oturma süresi", SETTLE_MS, "ms", new Idx() { public int get() { return fsSettle; } public void set(int i) { fsSettle = i; } }));
        p.add(new Menu.ToggleItem("Başlarken MF'ye al", Strings.ON, Strings.OFF, new Menu.Toggle() {
            public boolean get() { return fsSetMf; }
            public void set(boolean v) { fsSetMf = v; }
        }));
        p.add(dimItem());
        p.add(new Menu.ActionItem(Strings.START, null, new Runnable() {
            public void run() { startFocusStack(h); }
        }));
        return p;
    }

    static void startFocusStack(final Host h) {
        final CameraBackend cam = h.camera();
        final int n = STACK_N[fsCount], step = fsFar ? fsStep : -fsStep;
        final long settle = SETTLE_MS[fsSettle];
        if (fsSetMf) {
            Map<String, String> m = new LinkedHashMap<String, String>();
            m.put("focus-mode", "manual");
            cam.write(m);
            h.settingsWritten();
        }
        ShotGuard.run(h, "Focus stack", new Sequencer.Program() {
            boolean endReached;
            public Sequencer.Step next(int i) {
                int k = i / 3;
                if (k >= n || (endReached && i % 3 == 0)) return null;
                switch (i % 3) {
                    case 0: return Steps.shoot(cam, "kare " + (k + 1));
                    case 1:
                        if (k == n - 1) return null;
                        return new Sequencer.SimpleStep("odak kaydır") {
                            public void run(Sequencer.Ctx ctx) {
                                if (!cam.shiftFocus(step)) endReached = true; // lens end: stop after this
                                ctx.done();
                            }
                        };
                    default: return Sequencer.delay("otur", settle);
                }
            }
            public int total() { return 3 * n - 2; }
            public void cleanup() {}
        }, 60000, dimScreen);
    }

    // ---------------------------------------------------------------- bracket

    static Menu.Page bracket(final Host h, final Caps c) {
        Menu.Page p = new Menu.Page(Strings.BRACKET);
        p.add(pick("Kare sayısı", BRACKET_N, "", new Idx() { public int get() { return brCount; } public void set(int i) { brCount = i; } }));
        p.add(new Menu.ChoiceItem("Adım", new Menu.Choices() {
            public int size() { return BRACKET_THIRDS.length; }
            public String label(int i) { return evLabel(BRACKET_THIRDS[i]); }
            public int current() { return brStep; }
            public void choose(int i) { brStep = i; }
        }));
        p.add(new Menu.ToggleItem("Yöntem", "Enstantane (M/S)", "Telafi (P/A/S)", new Menu.Toggle() {
            public boolean get() { return brShutter; }
            public void set(boolean v) { brShutter = v; }
        }) {
            @Override public String hint() { return brShutter ? "Enstantaneyi 1/3 adımlarla kaydırır" : "Pozlama telafisini kaydırır; M'de etkisiz"; }
        });
        p.add(new Menu.Item("Sıra") {
            public String value() {
                StringBuilder sb = new StringBuilder();
                for (int o : CameraMath.bracketOffsets(BRACKET_N[brCount])) {
                    if (sb.length() > 0) sb.append(' ');
                    sb.append(o == 0 ? "0" : (o > 0 ? "+" : "-") + evLabel(Math.abs(o) * BRACKET_THIRDS[brStep]));
                }
                return sb.toString();
            }
            public boolean enabled() { return false; }
        });
        p.add(new Menu.ActionItem(Strings.START, null, new Runnable() {
            public void run() { startBracket(h, c); }
        }));
        return p;
    }

    static void startBracket(final Host h, final Caps c) {
        final CameraBackend cam = h.camera();
        final int[] offs = CameraMath.bracketOffsets(BRACKET_N[brCount]);
        final int thirds = BRACKET_THIRDS[brStep];
        final boolean shutter = brShutter;
        if (shutter && CameraMath.isBulb(cam.getShutterSpeed())) {
            h.toast("BULB'da enstantane bracket olmaz");
            return;
        }
        // EV method works in exposure-compensation index units.
        final float idxPerThird = (1f / 3f) / (c.expCompStep > 0 ? c.expCompStep : 1f / 3f);
        final int baseEv = shutter ? 0 : cam.getExposureCompensation();
        if (!shutter && !c.expComp.ok()) { h.toast("Pozlama telafisi desteklenmiyor"); return; }
        ShotGuard.run(h, "Bracket", new Sequencer.Program() {
            int applied; // shutter method: thirds currently applied (+ = longer)
            public Sequencer.Step next(int i) {
                int k = i / 3;
                if (k >= offs.length) return null;
                final int target = offs[k] * thirds;
                switch (i % 3) {
                    case 0: return Sequencer.action("ayarla " + (target >= 0 ? "+" : "") + evLabel(target), new Runnable() {
                        public void run() {
                            if (shutter) { cam.adjustShutterSpeed(target - applied); applied = target; }
                            else cam.setExposureCompensation(baseEv + Math.round(target * idxPerThird));
                        }
                    });
                    case 1: return Sequencer.delay("otur", 250);
                    default: return Steps.shoot(cam, "kare " + (k + 1) + "/" + offs.length);
                }
            }
            public int total() { return 3 * offs.length; }
            public void cleanup() {
                if (shutter) { if (applied != 0) cam.adjustShutterSpeed(-applied); }
                else cam.setExposureCompensation(baseEv);
            }
        }, 60000, false);
    }

    // ---------------------------------------------------------------- bulb

    static Menu.Page bulb(final Host h) {
        final CameraBackend cam = h.camera();
        Menu.Page p = new Menu.Page(Strings.BULB);
        p.add(new Menu.Item("Enstantane") {
            public String value() { return CameraMath.formatShutter(cam.getShutterSpeed()); }
            public boolean adjust(int dir) {
                try { cam.adjustShutterSpeed(dir); } catch (RuntimeException e) { h.toast("Değiştirilemedi: " + e.getMessage()); }
                return true;
            }
            public String hint() { return "M modunda BULB'a kadar ▶ (kadranla da olur)"; }
        });
        p.add(pick("Pozlama süresi", BULB_S, "s", new Idx() { public int get() { return buDur; } public void set(int i) { buDur = i; } }));
        p.add(pick("Tekrar", BULB_REPEAT, "", new Idx() { public int get() { return buRepeat; } public void set(int i) { buRepeat = i; } }));
        p.add(pick("Kareler arası", GAP_S, "s", new Idx() { public int get() { return buGap; } public void set(int i) { buGap = i; } }));
        p.add(dimItem());
        p.add(new Menu.ActionItem(Strings.START, "⚠ Bulb tutma/bırakma cihazda doğrulanacak", new Runnable() {
            public void run() { startBulb(h); }
        }));
        return p;
    }

    static void startBulb(final Host h) {
        final CameraBackend cam = h.camera();
        if (!CameraMath.isBulb(cam.getShutterSpeed())) {
            h.toast("Önce enstantaneyi BULB yapın (M modu)");
            return;
        }
        final long ms = BULB_S[buDur] * 1000L, gap = GAP_S[buGap] * 1000L;
        final int reps = BULB_REPEAT[buRepeat];
        ShotGuard.run(h, "Bulb", new Sequencer.Program() {
            public Sequencer.Step next(int i) {
                int k = i / 2;
                if (reps > 0 && k >= reps) return null;
                if (i % 2 == 0) return Steps.bulb(cam, ms, "pozlama " + (k + 1) + " · " + CameraMath.formatDuration(ms));
                if (reps > 0 && k == reps - 1) return null;
                return Sequencer.delay("ara", gap);
            }
            public int total() { return reps == 0 ? -1 : 2 * reps - 1; }
            public void cleanup() { try { cam.bulbStop(); } catch (RuntimeException ignored) {} }
        }, ms + 90000, dimScreen);
    }

    // ---------------------------------------------------------------- helpers

    interface Idx { int get(); void set(int i); }

    /** Shared by interval, focus stack and bulb. */
    static Menu.ToggleItem dimItem() {
        return new Menu.ToggleItem(Strings.DIM_SCREEN, Strings.ON, Strings.OFF, new Menu.Toggle() {
            public boolean get() { return dimScreen; }
            public void set(boolean v) { dimScreen = v; }
        }) {
            @Override public String hint() { return "Pil için: 5 sn sonra ekran kapanır, bir tuş 5 sn açar"; }
        };
    }

    static Menu.ChoiceItem pick(String label, final int[] values, final String unit, final Idx idx) {
        return new Menu.ChoiceItem(label, new Menu.Choices() {
            public int size() { return values.length; }
            public String label(int i) {
                int v = values[i];
                if (v == 0 && unit.length() == 0) return "∞";
                if ("s".equals(unit) && v >= 60) return CameraMath.formatDuration(v * 1000L);
                return v + unit;
            }
            public int current() { return idx.get(); }
            public void choose(int i) { idx.set(i); }
        }) {
            @Override public boolean adjust(int dir) {
                // no wrap-around for value lists: stop at the ends
                int i = idx.get() + dir;
                if (i < 0 || i >= values.length) return false;
                idx.set(i);
                return true;
            }
        };
    }

    static String evLabel(int thirds) {
        int a = Math.abs(thirds), whole = a / 3, rest = a % 3;
        String s = whole == 0 ? (rest + "/3") : (rest == 0 ? String.valueOf(whole) : whole + " " + rest + "/3");
        return (thirds < 0 ? "-" : "") + s + " EV";
    }

    static int nearest(List<Integer> values, int target) {
        if (values.isEmpty()) return target;
        int best = values.get(0);
        for (int v : values) if (Math.abs(v - target) < Math.abs(best - target)) best = v;
        return best;
    }
}
