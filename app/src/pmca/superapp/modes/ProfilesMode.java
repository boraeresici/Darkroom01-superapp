package pmca.superapp.modes;

import pmca.superapp.core.Lang;
import pmca.superapp.core.ProfileStore;
import pmca.superapp.core.Recipe;
import pmca.superapp.core.Recipes;
import pmca.superapp.ui.Menu;
import pmca.superapp.ui.Strings;

import java.util.ArrayList;
import java.util.List;

/**
 * Unlimited presets. ENTER on a profile loads it into the camera; RIGHT opens its actions
 * (load / overwrite with current settings / delete). Starter recipes can be added once.
 */
public final class ProfilesMode {
    private ProfilesMode() {}

    public static Menu.Page page(final Host h) {
        final Menu.Page p = new Menu.Page(Strings.PROFILES) {
            @Override public void onShow() { rebuild(this, h); }
        };
        rebuild(p, h);
        return p;
    }

    private static void rebuild(final Menu.Page p, final Host h) {
        p.items.clear();
        final ProfileStore store = h.profiles();
        for (int i = 0; i < store.size(); i++) {
            final int idx = i;
            final ProfileStore.Profile pr = store.get(i);
            p.add(new Menu.Item(pr.name) {
                public String value() { return summary(pr.recipe); }
                public boolean activate() { load(h, pr); return true; }
                public boolean adjust(int dir) { h.push(actions(h, idx)); return true; }
                public String hint() { return Lang.t("● load   ▶ options", "● yükle   ▶ seçenekler"); }
            });
        }
        p.add(new Menu.ActionItem(Lang.t("+ Save the current settings", "+ Şu anki ayarları kaydet"), null, new Runnable() {
            public void run() {
                String name = store.nextName(Lang.t("Profile", "Profil"));
                store.put(name, h.camera().readRecipe());
                h.toast(Lang.t("Saved: ", "Kaydedildi: ") + name);
                rebuild(p, h);
                h.refresh();
            }
        }));
        p.add(new Menu.ActionItem(Lang.t("+ Add the starter recipes", "+ Başlangıç tariflerini ekle"), Lang.t("Our own values; fine-tune on the camera", "Kendi değerlerimiz; kamerada ayarlayın"), new Runnable() {
            public void run() {
                int n = 0;
                for (ProfileStore.Profile s : Recipes.starters()) {
                    boolean exists = false;
                    for (ProfileStore.Profile e : store.all()) if (e.name.equals(s.name)) { exists = true; break; }
                    if (!exists) { store.put(s.name, s.recipe, s.meta); n++; }
                }
                h.toast(n + Lang.t(" recipes added", " tarif eklendi"));
                rebuild(p, h);
                h.refresh();
            }
        }));
        p.clampCursor();
    }

    private static Menu.Page actions(final Host h, final int idx) {
        final ProfileStore store = h.profiles();
        final ProfileStore.Profile pr = store.get(idx);
        Menu.Page a = new Menu.Page(pr.name);
        a.add(new Menu.ActionItem(Lang.t("Load", "Yükle"), null, new Runnable() {
            public void run() { load(h, pr); h.pop(); }
        }));
        a.add(new Menu.ActionItem(Lang.t("Update with the current settings", "Şu anki ayarlarla güncelle"), null, new Runnable() {
            public void run() { store.put(pr.name, h.camera().readRecipe()); h.toast(Lang.t("Updated", "Güncellendi")); h.pop(); }
        }));
        a.add(new Menu.ActionItem(Lang.t("Delete", "Sil"), null, new Runnable() {
            public void run() { store.remove(idx); h.toast(Lang.t("Deleted: ", "Silindi: ") + pr.name); h.pop(); }
        }));
        for (String line : details(pr.recipe)) a.add(new Menu.InfoItem(line, null));
        return a;
    }

    static void load(Host h, ProfileStore.Profile pr) {
        List<String> warn = new ArrayList<String>();
        Recipe ok = Recipes.sanitize(pr.recipe, h.camera().caps(), warn);
        try {
            h.camera().applyRecipe(ok);
            h.toast(warn.isEmpty() ? (Lang.t("Loaded: ", "Yüklendi: ") + pr.name) : (pr.name + " — " + warn.get(0)));
        } catch (RuntimeException e) {
            h.toast(Lang.t("Camera refused: ", "Kamera reddetti: ") + e.getMessage());
        }
        h.settingsWritten();
    }

    private static String summary(Recipe r) {
        StringBuilder sb = new StringBuilder();
        if (r.colorMode != null) sb.append(r.colorMode);
        if (r.jpegOnly()) sb.append(sb.length() > 0 ? " " : "").append("+").append(r.pictureEffect).append(" (JPEG)");
        return sb.toString();
    }

    private static List<String> details(Recipe r) {
        List<String> l = new ArrayList<String>();
        for (java.util.Map.Entry<String, String> e : r.toMap().entrySet()) l.add(e.getKey() + " = " + e.getValue());
        return l;
    }
}
