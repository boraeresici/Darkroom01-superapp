package pmca.superapp.modes;

import pmca.superapp.core.Lang;
import pmca.superapp.SuperActivity;
import pmca.superapp.camera.Caps;
import pmca.superapp.core.BodyList;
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
        p.add(new Menu.ActionItem(Strings.RECIPE, Lang.t("Creative Style, WB, shift, effect, DRO", "Creative Style, WB, kaydırma, efekt, DRO"), new Runnable() {
            public void run() { a.push(RecipeMode.page(a)); }
        }));
        p.add(new Menu.ActionItem(Strings.PROFILES, Lang.t("Unlimited presets", "Sınırsız ön ayar"), new Runnable() {
            public void run() { a.push(ProfilesMode.page(a)); }
        }));
        SequenceModes.addTo(p, a, c);
        p.add(new Menu.ActionItem(Strings.ASTRO, Lang.t("500 / NPF rule, focus to infinity, send to Bulb/Interval", "500 / NPF kuralı, sonsuza odak, Bulb/Interval'a aktar"), new Runnable() {
            public void run() { a.push(AstroMode.page(a)); }
        }));
        p.add(new Menu.ActionItem(Strings.CLEAN_HDMI, Lang.t("UI-free picture (webcam / recorder)", "Arayüzsüz görüntü (webcam / kayıt cihazı)"), new Runnable() {
            public void run() { a.push(cleanHdmi(a)); }
        }));
        p.add(new Menu.ActionItem(Strings.DISPLAY, Lang.t("Grid, frame, histogram, zebra, peaking, night mode, language", "Izgara, çerçeve, histogram, zebra, peaking, gece modu"), new Runnable() {
            public void run() { a.push(display(a)); }
        }));
        p.add(new Menu.ActionItem(Strings.DEBUG, null, new Runnable() {
            public void run() { a.push(info(a)); }
        }));
        p.add(new Menu.ActionItem(Strings.ABOUT, null, new Runnable() {
            public void run() { a.push(about(a)); }
        }));
        p.add(new Menu.ActionItem(Strings.BACK_TO_LIVE, Lang.t("MENU brings the menu back", "MENU ile geri gelinir"), new Runnable() {
            public void run() { a.showLive(); }
        }));
        p.add(new Menu.ActionItem(Strings.EXIT, null, new Runnable() {
            public void run() { a.exitApp(); }
        }) {
            @Override public String hint() {
                return a.keepOnExit() ? Lang.t("Settings stay on the camera", "Ayarlar kamerada kalır") : Lang.t("Settings from launch are restored", "Açılıştaki ayarlar geri yüklenir");
            }
        });
        return p;
    }

    public static Menu.Page display(final SuperActivity a) {
        final HudView hud = a.hud();
        Menu.Page p = new Menu.Page(Strings.DISPLAY);
        p.add(new Menu.ChoiceItem(Strings.LANGUAGE + " / Language", new Menu.Choices() {
            public int size() { return Lang.CODES.length; }
            public String label(int i) { return Lang.NAMES[i]; }
            public int current() { return Lang.isTurkish() ? 1 : 0; }
            public void choose(int i) { a.setLanguage(Lang.CODES[i]); }
        }) {
            @Override public String hint() { return Lang.t("Menus and messages; the menu restarts from the top", "Menüler ve bildirimler; menü baştan açılır"); }
        });
        p.add(new Menu.ChoiceItem(a.keyMap().withKey(Lang.t("Grid", "Izgara"), pmca.superapp.ui.KeyMap.Action.C1), new Menu.Choices() {
            public int size() { return 3; }
            public String label(int i) {
                return i == 0 ? Strings.OFF : i == 1 ? Lang.t("Thirds", "Üçte bir") : Lang.t("Card (GRID.TXT)", "Kart (GRID.TXT)");
            }
            public int current() { return !hud.grid ? 0 : hud.gridCustom ? 2 : 1; }
            public void choose(int i) {
                hud.grid = i > 0;
                hud.gridCustom = i == 2;
                if (i == 2) {
                    hud.customGrid = a.loadGrid();
                    if (hud.customGrid.isEmpty()) a.toast(Lang.t("No lines in ", "Çizgi yok: ") + pmca.superapp.core.GridSpec.FILE + Lang.t(": thirds shown", "; üçte bir gösteriliyor"));
                    else if (hud.customGrid.skipped > 0) a.toast(hud.customGrid.skipped + Lang.t(" grid lines skipped", " ızgara satırı atlandı"));
                }
                a.savePrefs();
                hud.invalidate();
            }
        }) {
            @Override public String hint() {
                return Lang.t("Card grid: v 0.5 / h 0.382 / l x1 y1 x2 y2 / c x y r, fractions of the frame", "Kart ızgarası: v 0.5 / h 0.382 / l x1 y1 x2 y2 / c x y r, çerçevenin oranı");
            }
        });
        p.add(new Menu.ChoiceItem(a.keyMap().withKey(Lang.t("Frame", "Çerçeve"), pmca.superapp.ui.KeyMap.Action.C2), new Menu.Choices() {
            public int size() { return HudView.FRAMES.length; }
            public String label(int i) { return HudView.frameName(i); }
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
                @Override public String hint() { return Lang.t("Horizon line; green within ±1° (a6500)", "Yatay çizgi; ±1° içinde yeşil (a6500)"); }
            });
        }
        final LiveAssist la = a.liveAssist();
        final String laHint = Lang.t("From live frames, ~4 fps; pauses in menus, sequences and on the shutter ⚠", "Canlı kareden, ~4 kare/sn; menüde, sekansta ve deklanşöre basınca durur ⚠");
        p.add(new Menu.ChoiceItem("Zebra", new Menu.Choices() {
            public int size() { return LiveAnalysis.ZEBRA_IRE.length; }
            public String label(int i) { return LiveAnalysis.zebraLabel(i); }
            public int current() { return la.zebraIdx; }
            public void choose(int i) { la.zebraIdx = i; la.applySettings(); a.savePrefs(); }
        }) {
            @Override public String hint() { return Lang.t("Stripes above this brightness. ", "Bu parlaklığın üstü çizgili. ") + laHint; }
        });
        p.add(new Menu.ChoiceItem(Lang.t("Focus peaking", "Odak tepe (peaking)"), new Menu.Choices() {
            public int size() { return LiveAnalysis.PEAK_THRESHOLD.length; }
            public String label(int i) { return LiveAnalysis.peakLabel(i); }
            public int current() { return la.peakIdx; }
            public void choose(int i) { la.peakIdx = i; la.applySettings(); a.savePrefs(); }
        }) {
            @Override public String hint() { return Lang.t("Edges in focus are coloured. ", "Netlikteki kenarlar renkli. ") + laHint; }
        });
        p.add(new Menu.ChoiceItem(Lang.t("Peaking colour", "Peaking rengi"), new Menu.Choices() {
            public int size() { return LiveAnalysis.PEAK_COLORS.length; }
            public String label(int i) { return LiveAnalysis.peakColorLabel(i); }
            public int current() { return la.peakColorIdx; }
            public void choose(int i) { la.peakColorIdx = i; la.applySettings(); a.savePrefs(); }
        }));
        p.add(new Menu.ChoiceItem(Lang.t("Colour map", "Renk haritası"), new Menu.Choices() {
            public int size() { return 3; }
            public String label(int i) { return LiveAnalysis.mapLabel(i); }
            public int current() { return la.colorMap; }
            public void choose(int i) { la.colorMap = i; la.applySettings(); a.savePrefs(); }
        }) {
            @Override public String hint() {
                return la.colorMap == LiveAnalysis.MAP_EL_ZONE
                        ? Lang.t("One colour per stop from 18 % grey (grey = 0, blue under, yellow/orange over, red clipped)", "18 % griye göre her durak bir renk (gri = 0, mavi altı, sarı/turuncu üstü, kırmızı patlama)")
                        : Lang.t("False colour: purple/blue shadows, green mid grey, pink skin, yellow/red highlights", "False color: mor/mavi gölge, yeşil orta gri, pembe ten, sarı/kırmızı patlama");
            }
        });
        p.add(new Menu.Item(Lang.t("Live frames", "Canlı kare")) {
            public String value() { return la.status(); }
            public boolean enabled() { return false; }
        });
        p.add(new Menu.ToggleItem(Lang.t("Red night UI", "Kırmızı gece arayüzü"), Strings.ON, Strings.OFF, new Menu.Toggle() {
            public boolean get() { return Theme.isRed(); }
            public void set(boolean v) { Theme.setRed(v); a.savePrefs(); hud.invalidate(); }
        }) {
            @Override public String hint() { return Lang.t("Our overlay only; the live view is unchanged", "Sadece bizim katman; canlı görüntü değişmez"); }
        });
        return p;
    }

    /** "a6000 (target)", "a7 II (untested ⚠)" or the raw model name when it is not in BodyList. */
    static String thisBody(SuperActivity a) {
        String model = a.camera() == null ? "" : a.camera().caps().bodyName;
        BodyList.Body b = BodyList.find(model);
        if (b == null) return (model == null || model.length() == 0 ? "?" : model) + Lang.t(" (not in list)", " (listede yok)");
        return b.name + (b.status == BodyList.Status.TARGET ? Lang.t(" (target)", " (hedef)") : Lang.t(" (untested ⚠)", " (denenmedi ⚠)"));
    }

    /** One row per untested body: name and model, sensor width as the value. */
    static Menu.Page untestedBodies(java.util.List<BodyList.Body> bodies) {
        Menu.Page p = new Menu.Page(Lang.t("Untested bodies", "Denenmemiş gövdeler"));
        p.browseAll = true;
        for (BodyList.Body b : bodies) {
            p.add(new Menu.InfoItem(b.name + "  " + b.model, String.format("%.1f mm", b.sensorMm)));
        }
        return p;
    }

    /** Version, supported bodies, the not-yet-tested warning and credits. */
    static Menu.Page about(final SuperActivity a) {
        Menu.Page p = new Menu.Page(Strings.ABOUT);
        p.browseAll = true;
        p.add(new Menu.InfoItem("Darkroom[01]", appVersion(a)));
        p.add(new Menu.InfoItem(Lang.t("This body", "Bu gövde"), thisBody(a)));
        p.add(new Menu.InfoItem(Lang.t("Made for", "Hedef gövdeler"), BodyList.names(BodyList.Status.TARGET)));
        final java.util.List<BodyList.Body> untested = BodyList.withStatus(BodyList.Status.UNTESTED);
        p.add(new Menu.ActionItem(Lang.t("Untested", "Denenmedi") + " (" + untested.size() + ")",
                Lang.t("Have the app platform, never tried; see docs/BODIES.md", "Uygulama platformu var, hiç denenmedi; bkz. docs/BODIES.md"),
                new Runnable() {
                    public void run() { a.push(untestedBodies(untested)); }
                }));
        p.add(new Menu.InfoItem(Lang.t("Cannot run", "Çalışmaz"), BodyList.NO_PMCA));
        p.add(new Menu.Item(Lang.t("Why", "Neden")) {
            public String value() { return Lang.t("no PlayMemories Camera Apps", "PlayMemories Camera Apps yok"); }
            public boolean enabled() { return false; }
            @Override public String hint() {
                return Lang.t("The app needs the camera's app platform; newer bodies dropped it",
                        "Uygulama kameranın uygulama platformuna ihtiyaç duyar; yeni gövdelerde yok");
            }
        });
        p.add(new Menu.Item(Lang.t("Status", "Durum")) {
            public String value() { return Lang.t("⚠ not camera-tested", "⚠ kamerada denenmedi"); }
            public boolean enabled() { return false; }
            @Override public String hint() {
                return Lang.t("Use a spare card and battery; your own risk", "Yedek kart ve pille kullanın; risk sizde");
            }
        });
        p.add(new Menu.InfoItem(Lang.t("License", "Lisans"), "GPL-3.0 (specs: MIT)"));
        p.add(new Menu.InfoItem(Lang.t("MIT code from", "MIT kod"), "OM-Kamera, pmca-timelapse, OpenMemories"));
        p.add(new Menu.InfoItem("", "BetterManual, TimeLapse, PMCA-HDMICam"));
        return p;
    }

    static Menu.Page cleanHdmi(final SuperActivity a) {
        final CleanHdmi c = a.clean();
        Menu.Page p = new Menu.Page(Strings.CLEAN_HDMI);
        p.add(new Menu.Item("HDMI") {
            public String value() { return a.hdmiConnected() ? Lang.t("connected", "bağlı") : Lang.t("not connected", "bağlı değil"); }
            public boolean enabled() { return false; }
        });
        p.add(new Menu.ActionItem(Lang.t("Start now", "Şimdi başlat"), Lang.t("MENU to leave", "Çıkmak için MENU"), new Runnable() {
            public void run() { a.enterClean(); }
        }) {
            @Override public boolean activate() { if (c.isActive()) c.exit(); else a.enterClean(); return true; }
            @Override public String value() { return c.isActive() ? Lang.t("on", "açık") : "›"; }
            @Override public String hint() {
                return c.isActive() ? Lang.t("● to turn off", "Kapatmak için ●") : Lang.t("On every screen: nothing but the live view is drawn", "Tüm ekranda: canlı görüntü dışında hiçbir şey çizilmez");
            }
        });
        p.add(new Menu.ToggleItem(Lang.t("Method", "Yöntem"), Lang.t("HDMI only (⚠)", "Sadece HDMI (⚠)"), Lang.t("All screens", "Tüm ekranlar"), new Menu.Toggle() {
            public boolean get() { return c.method == CleanHdmi.Method.HDMI_ONLY; }
            public void set(boolean v) { c.method = v ? CleanHdmi.Method.HDMI_ONLY : CleanHdmi.Method.ALL; a.saveCleanPrefs(); }
        }) {
            @Override public String hint() { return Lang.t("HDMI only: the LCD keeps the UI (setOSDOutput, to try on the body)", "Sadece HDMI: LCD'de arayüz kalır (setOSDOutput, cihazda denenecek)"); }
        });
        p.add(new Menu.ToggleItem(Lang.t("Auto when HDMI is plugged in", "HDMI takılınca otomatik"), Strings.ON, Strings.OFF, new Menu.Toggle() {
            public boolean get() { return c.auto; }
            public void set(boolean v) { c.auto = v; a.saveCleanPrefs(); }
        }));
        return p;
    }

    static Menu.Page info(final SuperActivity a) {
        Caps c = a.camera().caps();
        Menu.Page p = new Menu.Page(Strings.DEBUG);
        p.browseAll = true;
        p.add(new Menu.ActionItem(Lang.t("Save diagnostics dump", "Tanılama dökümü kaydet"), Lang.t("DARKROOM/CAPS-<model>.TXT on the card; read-only, takes a few s", "Kartta DARKROOM/CAPS-<model>.TXT; yalnız okur, birkaç sn sürer"), new Runnable() {
            public void run() { a.dumpDiagnostics(); }
        }));
        p.add(new Menu.InfoItem(Lang.t("App version", "Super App sürümü"), appVersion(a)));
        p.add(new Menu.InfoItem(Lang.t("Body", "Gövde"), c.bodyName));
        p.add(new Menu.InfoItem("Android API", String.valueOf(c.sdk)));
        p.add(new Menu.InfoItem(Lang.t("Runtime", "Çalışma ortamı"), Platform.isSony() ? "Sony Scalar" : "FakeBackend"));
        p.add(new Menu.InfoItem(Lang.t("Mapped key codes", "Eşlenen tuş kodu"), String.valueOf(a.keyMap().mappedScanCodes())));
        p.add(new Menu.InfoItem(Lang.t("ISO key code", "ISO tuş kodu"), String.valueOf(a.keyMap().isoScanCode())));
        p.add(new Menu.InfoItem("Creative Style", c.colorModes.size() + Lang.t(" values", " değer")));
        p.add(new Menu.InfoItem("Picture Effect", c.pictureEffects.size() + Lang.t(" values", " değer")));
        p.add(new Menu.InfoItem(Lang.t("Contrast / Saturation", "Kontrast / Doygunluk"), c.contrast + " / " + c.saturation));
        p.add(new Menu.InfoItem("WB A-B / G-M", c.wbAB + " / " + c.wbGM));
        p.add(new Menu.InfoItem(Lang.t("Colour temperature", "Renk sıcaklığı"), c.colorTemp.toString()));
        p.add(new Menu.InfoItem("Focus shift", (c.focusShift ? (Lang.t("yes ", "evet ") + c.focusShiftStep) : Lang.t("no", "hayır"))
                + (c.focusShiftReported != c.focusShift ? Lang.t(" (body: yes, a6000 gate)", " (gövde: evet, a6000 kapısı)") : "")));
        p.add(new Menu.InfoItem("Focus drive param", c.focusDriveParam + Lang.t(" / speed ", " / hız ") + c.maxFocusDriveSpeedParam));
        p.add(new Menu.InfoItem(Lang.t("Quality (storage-fmt)", "Kalite (storage-fmt)"), String.valueOf(a.camera().debugParams().get(BodyQuirks.STORAGE_FMT))));
        p.add(new Menu.InfoItem(Lang.t("Unrecognised keys", "Tanınmayan tuşlar"), a.keyMap().unknownSummary()));
        p.add(new Menu.InfoItem(Lang.t("Built-in interval", "Dahili interval"), c.builtinInterval ? (Lang.t("yes, ", "evet, ") + c.builtinIntervalMs.size() + Lang.t(" durations", " süre")) : Lang.t("no", "hayır")));
        p.add(new Menu.InfoItem("Bulb", c.bulb ? Lang.t("yes", "evet") : Lang.t("no", "hayır")));
        p.add(new Menu.InfoItem(Lang.t("Silent shutter", "Sessiz deklanşör"), c.silentShutter ? Lang.t("yes", "evet") : Lang.t("no", "hayır")));
        p.add(new Menu.InfoItem(Lang.t("ISO AUTO min. shutter", "ISO AUTO min. enstantane"), c.autoShutterLowLimit ? Lang.t("yes", "evet") : Lang.t("no", "hayır")));
        p.add(new Menu.InfoItem(Lang.t("Live frames (zebra/peaking)", "Canlı kare (zebra/peaking)"), a.liveAssist().status()));
        p.add(new Menu.InfoItem(Lang.t("Level", "Su terazisi"), a.rollSupported() ? Lang.t("yes (raw ", "evet (ham ") + a.lastRoll() + ")" : Lang.t("no", "hayır")));
        p.add(new Menu.InfoItem(Lang.t("Focal length (raw)", "Odak uzaklığı (ham)"), String.valueOf(a.camera().focalLengthRaw())));
        p.add(new Menu.InfoItem(Lang.t("Aperture (×100)", "Diyafram (×100)"), String.valueOf(a.camera().apertureX100())));
        p.add(new Menu.InfoItem(Lang.t("Sensor width", "Sensör genişliği"), String.format("%.2f mm", c.sensorWidthMm)
                + (c.sensorKnown ? "" : Lang.t(" (unknown body: APS-C)", " (bilinmeyen gövde: APS-C)"))));
        p.add(new Menu.InfoItem(Lang.t("Pixel pitch", "Piksel aralığı"), String.format("%.2f µm (%d px)", c.pixelPitchUm(), c.pictureWidthPx)));
        Map<String, String> params = a.camera().debugParams();
        p.add(new Menu.InfoItem(Lang.t("Parameter keys", "Parametre anahtarı"), String.valueOf(params.size())));
        p.add(new Menu.InfoItem(Lang.t("Written this session", "Bu oturumda yazılan"), a.camera().touchedKeys().toString()));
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
