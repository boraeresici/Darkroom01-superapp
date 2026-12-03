package pmca.superapp.modes;

import pmca.superapp.SuperActivity;
import pmca.superapp.camera.Caps;
import pmca.superapp.core.BodyQuirks;
import pmca.superapp.platform.Platform;
import pmca.superapp.ui.CleanHdmi;
import pmca.superapp.core.LiveAnalysis;
import pmca.superapp.ui.HudView;
import pmca.superapp.ui.LiveAssist;
import pmca.superapp.ui.Menu;
import pmca.superapp.ui.Strings;
import pmca.superapp.ui.Theme;

import java.util.Map;

/** Root menu and the small pages that are not modes of their own. */
public final class Modes {
    private Modes() {}

    public static Menu.Page root(final SuperActivity a) {
        final Caps c = a.camera().caps();
        Menu.Page p = new Menu.Page(Strings.APP + " — " + Strings.MODES);
        p.add(new Menu.ActionItem(Strings.RECIPE, "Creative Style, WB, kaydırma, efekt, DRO", new Runnable() {
            public void run() { a.push(RecipeMode.page(a)); }
        }));
        p.add(new Menu.ActionItem(Strings.PROFILES, "Sınırsız ön ayar", new Runnable() {
            public void run() { a.push(ProfilesMode.page(a)); }
        }));
        SequenceModes.addTo(p, a, c);
        p.add(new Menu.ActionItem(Strings.ASTRO, "500 / NPF kuralı, sonsuza odak, Bulb/Interval'a aktar", new Runnable() {
            public void run() { a.push(AstroMode.page(a)); }
        }));
        p.add(new Menu.ActionItem(Strings.CLEAN_HDMI, "Arayüzsüz görüntü (webcam / kayıt cihazı)", new Runnable() {
            public void run() { a.push(cleanHdmi(a)); }
        }));
        p.add(new Menu.ActionItem(Strings.DISPLAY, "Izgara, çerçeve, histogram, zebra, peaking, gece modu", new Runnable() {
            public void run() { a.push(display(a)); }
        }));
        p.add(new Menu.ActionItem(Strings.DEBUG, null, new Runnable() {
            public void run() { a.push(info(a)); }
        }));
        p.add(new Menu.ActionItem(Strings.BACK_TO_LIVE, "MENU ile geri gelinir", new Runnable() {
            public void run() { a.showLive(); }
        }));
        p.add(new Menu.ActionItem(Strings.EXIT, null, new Runnable() {
            public void run() { a.exitApp(); }
        }) {
            @Override public String hint() {
                return a.keepOnExit() ? "Ayarlar kamerada kalır" : "Açılıştaki ayarlar geri yüklenir";
            }
        });
        return p;
    }

    static Menu.Page display(final SuperActivity a) {
        final HudView hud = a.hud();
        Menu.Page p = new Menu.Page(Strings.DISPLAY);
        p.add(new Menu.ToggleItem("Izgara (C1)", Strings.ON, Strings.OFF, new Menu.Toggle() {
            public boolean get() { return hud.grid; }
            public void set(boolean v) { hud.grid = v; a.savePrefs(); hud.invalidate(); }
        }));
        p.add(new Menu.ChoiceItem("Çerçeve (C2)", new Menu.Choices() {
            public int size() { return HudView.FRAMES.length; }
            public String label(int i) { return HudView.FRAMES[i]; }
            public int current() { return hud.frame; }
            public void choose(int i) { hud.frame = i; a.savePrefs(); hud.invalidate(); }
        }));
        p.add(new Menu.ToggleItem("Histogram", Strings.ON, Strings.OFF, new Menu.Toggle() {
            public boolean get() { return hud.histogram; }
            public void set(boolean v) { hud.histogram = v; a.savePrefs(); hud.invalidate(); }
        }));
        if (a.rollSupported()) {
            p.add(new Menu.ToggleItem(Strings.LEVEL, Strings.ON, Strings.OFF, new Menu.Toggle() {
                public boolean get() { return hud.level; }
                public void set(boolean v) { hud.level = v; a.savePrefs(); hud.invalidate(); }
            }) {
                @Override public String hint() { return "Yatay çizgi; ±1° içinde yeşil (a6500)"; }
            });
        }
        final LiveAssist la = a.liveAssist();
        final String laHint = "Canlı kareden, ~4 kare/sn; menüde, sekansta ve deklanşöre basınca durur ⚠";
        p.add(new Menu.ChoiceItem("Zebra", new Menu.Choices() {
            public int size() { return LiveAnalysis.ZEBRA_IRE.length; }
            public String label(int i) { return LiveAnalysis.zebraLabel(i); }
            public int current() { return la.zebraIdx; }
            public void choose(int i) { la.zebraIdx = i; la.applySettings(); a.savePrefs(); }
        }) {
            @Override public String hint() { return "Bu parlaklığın üstü çizgili. " + laHint; }
        });
        p.add(new Menu.ChoiceItem("Odak tepe (peaking)", new Menu.Choices() {
            public int size() { return LiveAnalysis.PEAK_LABELS.length; }
            public String label(int i) { return LiveAnalysis.PEAK_LABELS[i]; }
            public int current() { return la.peakIdx; }
            public void choose(int i) { la.peakIdx = i; la.applySettings(); a.savePrefs(); }
        }) {
            @Override public String hint() { return "Netlikteki kenarlar renkli. " + laHint; }
        });
        p.add(new Menu.ChoiceItem("Peaking rengi", new Menu.Choices() {
            public int size() { return LiveAnalysis.PEAK_COLOR_LABELS.length; }
            public String label(int i) { return LiveAnalysis.PEAK_COLOR_LABELS[i]; }
            public int current() { return la.peakColorIdx; }
            public void choose(int i) { la.peakColorIdx = i; la.applySettings(); a.savePrefs(); }
        }));
        p.add(new Menu.ToggleItem("False color", Strings.ON, Strings.OFF, new Menu.Toggle() {
            public boolean get() { return la.falseColor; }
            public void set(boolean v) { la.falseColor = v; la.applySettings(); a.savePrefs(); }
        }) {
            @Override public String hint() {
                return "Pozlama haritası: mor/mavi gölge, yeşil orta gri, pembe ten, sarı/kırmızı patlama";
            }
        });
        p.add(new Menu.Item("Canlı kare") {
            public String value() { return la.status(); }
            public boolean enabled() { return false; }
        });
        p.add(new Menu.ToggleItem("Kırmızı gece arayüzü", Strings.ON, Strings.OFF, new Menu.Toggle() {
            public boolean get() { return Theme.isRed(); }
            public void set(boolean v) { Theme.setRed(v); a.savePrefs(); hud.invalidate(); }
        }) {
            @Override public String hint() { return "Sadece bizim katman; canlı görüntü değişmez"; }
        });
        return p;
    }

    static Menu.Page cleanHdmi(final SuperActivity a) {
        final CleanHdmi c = a.clean();
        Menu.Page p = new Menu.Page(Strings.CLEAN_HDMI);
        p.add(new Menu.Item("HDMI") {
            public String value() { return a.hdmiConnected() ? "bağlı" : "bağlı değil"; }
            public boolean enabled() { return false; }
        });
        p.add(new Menu.ActionItem("Şimdi başlat", "Çıkmak için MENU", new Runnable() {
            public void run() { a.enterClean(); }
        }) {
            @Override public boolean activate() { if (c.isActive()) c.exit(); else a.enterClean(); return true; }
            @Override public String value() { return c.isActive() ? "açık" : "›"; }
            @Override public String hint() {
                return c.isActive() ? "Kapatmak için ●" : "Tüm ekranda: canlı görüntü dışında hiçbir şey çizilmez";
            }
        });
        p.add(new Menu.ToggleItem("Yöntem", "Sadece HDMI (⚠)", "Tüm ekranlar", new Menu.Toggle() {
            public boolean get() { return c.method == CleanHdmi.Method.HDMI_ONLY; }
            public void set(boolean v) { c.method = v ? CleanHdmi.Method.HDMI_ONLY : CleanHdmi.Method.ALL; a.saveCleanPrefs(); }
        }) {
            @Override public String hint() { return "Sadece HDMI: LCD'de arayüz kalır (setOSDOutput, cihazda denenecek)"; }
        });
        p.add(new Menu.ToggleItem("HDMI takılınca otomatik", Strings.ON, Strings.OFF, new Menu.Toggle() {
            public boolean get() { return c.auto; }
            public void set(boolean v) { c.auto = v; a.saveCleanPrefs(); }
        }));
        return p;
    }

    static Menu.Page info(final SuperActivity a) {
        Caps c = a.camera().caps();
        Menu.Page p = new Menu.Page(Strings.DEBUG);
        p.add(new Menu.ActionItem("Tanılama dökümü kaydet", "Kartta DARKROOM/CAPS-<model>.TXT; yalnız okur, birkaç sn sürer", new Runnable() {
            public void run() { a.dumpDiagnostics(); }
        }));
        p.add(new Menu.InfoItem("Super App sürümü", appVersion(a)));
        p.add(new Menu.InfoItem("Gövde", c.bodyName));
        p.add(new Menu.InfoItem("Android API", String.valueOf(c.sdk)));
        p.add(new Menu.InfoItem("Çalışma ortamı", Platform.isSony() ? "Sony Scalar" : "FakeBackend"));
        p.add(new Menu.InfoItem("Eşlenen tuş kodu", String.valueOf(a.keyMap().mappedScanCodes())));
        p.add(new Menu.InfoItem("ISO tuş kodu", String.valueOf(a.keyMap().isoScanCode())));
        p.add(new Menu.InfoItem("Creative Style", c.colorModes.size() + " değer"));
        p.add(new Menu.InfoItem("Picture Effect", c.pictureEffects.size() + " değer"));
        p.add(new Menu.InfoItem("Kontrast / Doygunluk", c.contrast + " / " + c.saturation));
        p.add(new Menu.InfoItem("WB A-B / G-M", c.wbAB + " / " + c.wbGM));
        p.add(new Menu.InfoItem("Renk sıcaklığı", c.colorTemp.toString()));
        p.add(new Menu.InfoItem("Focus shift", (c.focusShift ? ("evet " + c.focusShiftStep) : "hayır")
                + (c.focusShiftReported != c.focusShift ? " (gövde: evet, a6000 kapısı)" : "")));
        p.add(new Menu.InfoItem("Focus drive param", c.focusDriveParam + " / hız " + c.maxFocusDriveSpeedParam));
        p.add(new Menu.InfoItem("Kalite (storage-fmt)", String.valueOf(a.camera().debugParams().get(BodyQuirks.STORAGE_FMT))));
        p.add(new Menu.InfoItem("Tanınmayan tuşlar", a.keyMap().unknownSummary()));
        p.add(new Menu.InfoItem("Dahili interval", c.builtinInterval ? ("evet, " + c.builtinIntervalMs.size() + " süre") : "hayır"));
        p.add(new Menu.InfoItem("Bulb", c.bulb ? "evet" : "hayır"));
        p.add(new Menu.InfoItem("Sessiz deklanşör", c.silentShutter ? "evet" : "hayır"));
        p.add(new Menu.InfoItem("ISO AUTO min. enstantane", c.autoShutterLowLimit ? "evet" : "hayır"));
        p.add(new Menu.InfoItem("Canlı kare (zebra/peaking)", a.liveAssist().status()));
        p.add(new Menu.InfoItem("Su terazisi", a.rollSupported() ? "evet (ham " + a.lastRoll() + ")" : "hayır"));
        p.add(new Menu.InfoItem("Odak uzaklığı (ham)", String.valueOf(a.camera().focalLengthRaw())));
        p.add(new Menu.InfoItem("Diyafram (×100)", String.valueOf(a.camera().apertureX100())));
        p.add(new Menu.InfoItem("Piksel aralığı", String.format("%.2f µm (%d px)", c.pixelPitchUm(), c.pictureWidthPx)));
        Map<String, String> params = a.camera().debugParams();
        p.add(new Menu.InfoItem("Parametre anahtarı", String.valueOf(params.size())));
        p.add(new Menu.InfoItem("Bu oturumda yazılan", a.camera().touchedKeys().toString()));
        return p;
    }

    public static String appVersion(SuperActivity a) {
        try {
            android.content.pm.PackageInfo pi = a.getPackageManager().getPackageInfo(a.getPackageName(), 0);
            return pi.versionName + " (" + pi.versionCode + ")";
        } catch (Exception e) {
            return "?";
        }
    }
}
