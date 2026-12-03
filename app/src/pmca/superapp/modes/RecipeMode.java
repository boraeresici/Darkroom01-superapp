package pmca.superapp.modes;

import pmca.superapp.core.Lang;
import pmca.superapp.camera.Caps;
import pmca.superapp.core.Recipe;
import pmca.superapp.camera.CameraMath;
import pmca.superapp.core.RecipeExtras;
import pmca.superapp.core.Recipes;
import pmca.superapp.ui.Menu;
import pmca.superapp.ui.Strings;

import java.util.ArrayList;
import java.util.List;

/**
 * Recipe editor. Every change is written to the camera at once (live preview shows it); the page
 * starts from what the camera has now. Lang.t("Save as profile", "Profil olarak kaydet") stores it in the profile list.
 *
 * Fields: Creative Style, contrast / saturation / sharpness, white balance + colour temperature,
 * WB shift A-B / G-M, Picture Effect, DRO mode + level.
 */
public final class RecipeMode {
    private RecipeMode() {}

    public static Menu.Page page(final Host h) {
        final Caps c = h.camera().caps();
        final Recipe[] cur = {h.camera().readRecipe()};

        final Menu.Page p = new Menu.Page(Strings.RECIPE) {
            @Override public void onShow() { cur[0] = h.camera().readRecipe(); }
        };

        p.add(new Menu.ChoiceItem("Creative Style", list(c.colorModes, new Getter() {
            public String get() { return cur[0].colorMode; }
            public void set(String v) { Recipe r = new Recipe(); r.colorMode = v; apply(h, r, cur); }
        })) {
            @Override public String hint() { return effectOn(cur[0]) ? Lang.t("The camera ignores this while a Picture Effect is on", "Picture Effect açıkken kamera bunu yok sayar") : null; }
        });
        if (c.contrast.ok()) p.add(intItem(h, cur, Lang.t("Contrast", "Kontrast"), c.contrast, Recipe.K_CONTRAST));
        if (c.saturation.ok()) p.add(intItem(h, cur, Lang.t("Saturation", "Doygunluk"), c.saturation, Recipe.K_SATURATION));
        if (c.sharpness.ok()) p.add(intItem(h, cur, Lang.t("Sharpness", "Keskinlik"), c.sharpness, Recipe.K_SHARPNESS));
        p.add(new Menu.ChoiceItem(Lang.t("White balance", "Beyaz dengesi"), list(c.whiteBalances, new Getter() {
            public String get() { return cur[0].whiteBalance; }
            public void set(String v) { Recipe r = new Recipe(); r.whiteBalance = v; apply(h, r, cur); }
        })));
        if (c.colorTemp.ok()) {
            p.add(new Menu.IntItem(Lang.t("Colour temperature", "Renk sıcaklığı"), c.colorTemp.min, c.colorTemp.max, 100, "K",
                    new Menu.IntGetter() { public int get() { return nz(cur[0].colorTemp, 5500); } },
                    new Menu.IntSetter() { public void set(int v) {
                        Recipe r = new Recipe();
                        r.whiteBalance = Recipe.WB_COLOR_TEMP; // temperature only works in this WB mode
                        r.colorTemp = v;
                        apply(h, r, cur);
                    } }) {
                @Override public String hint() { return Lang.t("Sets white balance to 'color-temp'", "Beyaz dengesini 'color-temp' yapar"); }
            });
        }
        if (c.wbAB.ok()) p.add(intItem(h, cur, Lang.t("WB shift A-B", "WB kaydırma A-B"), c.wbAB, Recipe.K_WB_AB));
        if (c.wbGM.ok()) p.add(intItem(h, cur, Lang.t("WB shift G-M", "WB kaydırma G-M"), c.wbGM, Recipe.K_WB_GM));
        p.add(new Menu.ChoiceItem("Picture Effect", list(c.pictureEffects, new Getter() {
            public String get() { return cur[0].pictureEffect; }
            public void set(String v) { Recipe r = new Recipe(); r.pictureEffect = v; apply(h, r, cur); }
        })) {
            @Override public String hint() { return Lang.t("Creative Style is ignored while on; JPEG only (dropped in RAW)", "Açıkken Creative Style yok sayılır; sadece JPEG (RAW'da düşer)"); }
        });
        p.add(new Menu.ActionItem(Lang.t("Effect settings", "Efekt ayarları"), null, new Runnable() {
            public void run() { h.push(effectPage(h, cur)); }
        }) {
            @Override public boolean enabled() { return !supportedDefs(c, RecipeExtras.forEffect(cur[0].pictureEffect)).isEmpty(); }
        });
        p.add(new Menu.ChoiceItem("DRO", list(c.droModes, new Getter() {
            public String get() { return cur[0].droMode; }
            public void set(String v) { Recipe r = new Recipe(); r.droMode = v; apply(h, r, cur); }
        })));
        if (c.droLevel.ok()) p.add(intItem(h, cur, Lang.t("DRO level", "DRO seviyesi"), c.droLevel, Recipe.K_DRO_LEVEL));
        if (c.expComp.ok()) {
            final float evPerIndex = c.expCompStep > 0 ? c.expCompStep : 1f / 3f; // not 'step': IntItem has a field of that name
            p.add(new Menu.IntItem(Lang.t("Exposure compensation", "Pozlama telafisi"), c.expComp.min, c.expComp.max, 1, null,
                    new Menu.IntGetter() { public int get() { return nz(cur[0].extraInt(RecipeExtras.K_EXPOSURE), 0); } },
                    new Menu.IntSetter() { public void set(int v) { Recipe r = new Recipe(); r.setExtra(RecipeExtras.K_EXPOSURE, v); apply(h, r, cur); } }) {
                @Override public String value() {
                    float ev = nz(cur[0].extraInt(RecipeExtras.K_EXPOSURE), 0) * evPerIndex;
                    return (ev > 0 ? "+" : "") + String.format("%.1f EV", ev);
                }
                @Override public String hint() { return Lang.t("No effect in M mode (unless ISO AUTO)", "M modunda etkisiz (ISO AUTO değilse)"); }
            });
        }
        if (c.autoShutterLowLimit) {
            // Index into CameraMath.SHUTTER; the body gets the matching MIN_SHUTTER_RAW value.
            p.add(new Menu.IntItem(Lang.t("ISO AUTO min. shutter", "ISO AUTO min. enstantane"), 0, CameraMath.SHUTTER.length - 1, 1, null,
                    new Menu.IntGetter() { public int get() { return Math.max(0, CameraMath.minShutterIndex(nz(cur[0].extraInt(RecipeExtras.K_MIN_SHUTTER), 0))); } },
                    new Menu.IntSetter() { public void set(int v) { Recipe r = new Recipe(); r.setExtra(RecipeExtras.K_MIN_SHUTTER, CameraMath.MIN_SHUTTER_RAW[v]); apply(h, r, cur); } }) {
                @Override public String value() {
                    Integer raw = cur[0].extraInt(RecipeExtras.K_MIN_SHUTTER);
                    return raw == null ? "?" : CameraMath.formatMinShutter(raw);
                }
                @Override public String hint() { return Lang.t("P/A + ISO AUTO: no slower shutter is chosen (e.g. street 1/250)", "P/A + ISO AUTO: bundan yavaş enstantane seçilmez (ör. sokak 1/250)"); }
            });
        }
        final List<RecipeExtras.Def> depth = new ArrayList<RecipeExtras.Def>();
        for (String t : RecipeExtras.DEPTH_TYPES) {
            RecipeExtras.Def d = RecipeExtras.find(RecipeExtras.depthKey(t));
            if (c.extraRanges.containsKey(d.key)) depth.add(d);
        }
        if (!depth.isEmpty()) {
            p.add(new Menu.ActionItem(Lang.t("Colour depth", "Renk derinliği"), Lang.t("Saturation per colour (6 channels)", "Renk bazlı doygunluk (6 kanal)"), new Runnable() {
                public void run() { h.push(extrasPage(h, cur, Lang.t("Colour depth", "Renk derinliği"), depth)); }
            }));
        }

        p.add(new Menu.ActionItem(Lang.t("Save as profile", "Profil olarak kaydet"), Lang.t("The current settings become a new profile", "Şu anki ayarlar yeni profil olur"), new Runnable() {
            public void run() {
                String name = h.profiles().nextName(Lang.t("Profile", "Profil"));
                h.profiles().put(name, h.camera().readRecipe());
                h.toast(Lang.t("Saved: ", "Kaydedildi: ") + name);
            }
        }));
        p.add(new Menu.ToggleItem(Strings.EXIT_POLICY, Strings.EXIT_KEEP, Strings.EXIT_RESTORE, new Menu.Toggle() {
            public boolean get() { return h.keepOnExit(); }
            public void set(boolean v) { h.setKeepOnExit(v); }
        }) {
            @Override public String hint() { return Lang.t("Restore: goes back to the launch settings on exit", "Geri yükle: çıkınca açılıştaki ayarlara döner"); }
        });
        return p;
    }

    /** Applies a partial recipe after checking it against the body, then re-reads the camera. */
    static void apply(Host h, Recipe partial, Recipe[] cur) {
        List<String> warn = new ArrayList<String>();
        Recipe ok = Recipes.sanitize(partial, h.camera().caps(), warn);
        try {
            if (!ok.isEmpty()) h.camera().applyRecipe(ok);
        } catch (RuntimeException e) {
            h.toast(Lang.t("Camera refused: ", "Kamera reddetti: ") + e.getMessage());
        }
        h.settingsWritten();
        if (cur != null) cur[0] = h.camera().readRecipe();
        if (!warn.isEmpty()) h.toast(warn.get(0));
        h.refresh();
    }

    // ---------------------------------------------------------------- extras pages

    static boolean effectOn(Recipe r) { return r.pictureEffect != null && !"off".equals(r.pictureEffect); }

    static List<RecipeExtras.Def> supportedDefs(Caps c, List<RecipeExtras.Def> defs) {
        List<RecipeExtras.Def> out = new ArrayList<RecipeExtras.Def>();
        for (RecipeExtras.Def d : defs) {
            if (d.isInt ? c.extraRanges.containsKey(d.key) : c.extraValues.containsKey(d.key)) out.add(d);
        }
        return out;
    }

    static Menu.Page effectPage(Host h, Recipe[] cur) {
        String effect = cur[0].pictureEffect;
        return extrasPage(h, cur, Lang.t("Effect: ", "Efekt: ") + effect, supportedDefs(h.camera().caps(), RecipeExtras.forEffect(effect)));
    }

    /** One item per extra: IntItem for ranges, ChoiceItem for option lists. Writes at once. */
    static Menu.Page extrasPage(final Host h, final Recipe[] cur, String title, List<RecipeExtras.Def> defs) {
        Caps c = h.camera().caps();
        Menu.Page p = new Menu.Page(title) {
            @Override public void onShow() { cur[0] = h.camera().readRecipe(); }
        };
        for (final RecipeExtras.Def d : defs) {
            String label = d.shortLabel();
            if (d.isInt) {
                Caps.Range r = c.extraRanges.get(d.key);
                p.add(new Menu.IntItem(label, r.min, r.max, 1, null,
                        new Menu.IntGetter() { public int get() { return nz(cur[0].extraInt(d.key), 0); } },
                        new Menu.IntSetter() { public void set(int v) { Recipe x = new Recipe(); x.setExtra(d.key, v); apply(h, x, cur); } }));
            } else {
                p.add(new Menu.ChoiceItem(label, list(c.extraValues.get(d.key), new Getter() {
                    public String get() { return cur[0].extra.get(d.key); }
                    public void set(String v) { Recipe x = new Recipe(); x.setExtra(d.key, v); apply(h, x, cur); }
                })));
            }
        }
        return p;
    }

    // ---------------------------------------------------------------- helpers

    private interface Getter { String get(); void set(String v); }

    private static Menu.Choices list(final List<String> values, final Getter g) {
        return new Menu.Choices() {
            public int size() { return values.size(); }
            public String label(int i) { return values.get(i); }
            public int current() { return values.indexOf(g.get()); }
            public void choose(int i) { g.set(values.get(i)); }
        };
    }

    private static Menu.IntItem intItem(final Host h, final Recipe[] cur, String label, Caps.Range r, final String key) {
        return new Menu.IntItem(label, r.min, r.max, 1, null,
                new Menu.IntGetter() { public int get() { return nz(field(cur[0], key), 0); } },
                new Menu.IntSetter() { public void set(int v) {
                    java.util.Map<String, String> m = new java.util.LinkedHashMap<String, String>();
                    m.put(key, String.valueOf(v));
                    apply(h, Recipe.fromMap(m), cur);
                } });
    }

    private static Integer field(Recipe r, String key) {
        String v = r.toMap().get(key);
        try { return v == null ? null : Integer.valueOf(v); } catch (NumberFormatException e) { return null; }
    }

    static int nz(Integer v, int def) { return v == null ? def : v; }
}
