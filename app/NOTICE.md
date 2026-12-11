# Üçüncü taraf atıfları

Darkroom[01] SuperApp uygulama kodu **GNU GPL v3.0** (`../LICENSE`) lisanslıdır. Ortak dosya/API sözleşmeleri ve test
fixture'ları (`../docs/specs/`) ise eşlikçi uygulamalarla lisans sınırını temiz tutmak için ayrı olarak **MIT**
(`../docs/specs/LICENSE`) lisanslıdır.

Aşağıdaki MIT lisanslı projelerden **kalıp ve veri** alındı (refs/ altında klonlu). MIT, GPL v3.0 ile tam uyumludur;
telif satırının ve lisans metninin korunmasını ister. Kod kopyalanan projelerin tam metni `licenses/` altında
(repoya girer); diğerleri için `../refs/<proje>/LICENSE*`.

| Kaynak | Lisans | Ne alındı | Nerede |
|---|---|---|---|
| obs1dium/BetterManual — © 2016 Martin Tofall | MIT | 1/3 stop enstantane tablosu (`CameraUtil.SHUTTER_SPEEDS`, 1/4000'e uzatıldı); ISO AUTO min. enstantane değer tablosu (`CameraUtil.MIN_SHUTTER_VALUES`, 8" değerindeki eksik basamak düzeltildi: 845956 → 8459560); diyaframın ×100 okunması; önizleme kurulumu (`setPreviewDisplay` + `startPreview`); `startDirectShutter` kullanımı; enstantane ile bracket fikri | `camera/CameraMath.java`, `camera/SonyBackend.java`, `modes/SequenceModes.java` |
| jonasjuffinger/TimeLapse — © 2017 Jonas Juffinger | MIT | `burstableTakePicture()` → `onShutter` içinde `cancelTakePicture()` kalıbı; otomatik kapanma (`DAConnectionManagerService.apo`) yayını; ekranı kapatma (`switchDisplayOutputTo(DEVICE_ID_NONE / PANEL)`, `Display.java`) | `camera/SonyBackend.java`, `platform/Platform.java`, `platform/SonyDisplay.java` |
| ma1co/PMCADemo, OpenMemories-Framework — © 2015/2016 ma1co | MIT | `BaseActivity` tuş eşleme yaklaşımı (`KeyEvent.getScanCode()` + `ScalarInput`), `AppInfoReceive` yayını | `ui/KeyMap.java`, `platform/Platform.java` |
| ma1co/PMCA-HDMICam (dired fork) — © 2015 ma1co | MIT | Temiz HDMI yaklaşımı: canlı görüntünün üstüne hiçbir şey çizmemek; `DisplayManager` ekran durumu dinleyicisi ile HDMI algılama | `ui/CleanHdmi.java`, `platform/SonyDisplay.java` |
| nathanrcast/pmca-timelapse @ 30bbb55 — © 2017 Jonas Juffinger, © 2023 Frosbe, © 2026 nathanrcast and TimeLapse+ contributors | MIT | **Kod kopyalandı (değiştirilerek):** Holy Grail karar ve durum sınıfları `ExposureRamp`, `RampController`; `LenrGuard`, `StartTime`/`StartMode`, `WallTime`/`WallClock`/`FallbackWallClock`, `ShotLogCsv`/`ShotRecord` (LOG.CSV biçimi), `CapsFormat` ve testleri (81 test); tanılama dökümünün akışı (`CapsDumpActivity.dumpValues`); ölçüm kaynağı (`ProgramLineRangeOverListener.onEVRange`, `ExposureBridge`) ve uygulama sırası (`holyGrailSlot` / `applyRamp`). Lisans metni: `licenses/pmca-timelapse.txt` | `core/` (yukarıdaki sınıflar), `modes/HolyGrail.java`, `modes/IntervalLog.java`, `camera/SonyBackend.java`, `camera/SonyCapsDump.java`, `platform/Platform.java`, `test/src/pmca/superapp/core/` |
| ma1co/OpenMemories-Framework — © 2016 ma1co | MIT | Kamera RTC okuma (`DateTime.CameraDateTime`: `TimeUtil` UTC takvimi + saat dilimi farkı). Lisans: `licenses/openmemories-framework.txt` | `platform/SonyClock.java` |
| largen-l/sony-pmca-film-inverter | MIT | Kod yok, bulgu: kamera açıkken kartta açık tutulan dosya ilk çekimden sonra kaydı durduruyor (`probe5-8.md`) → her yazımda aç-yaz-kapat | `platform/CardWriter.java` |
| rony-x2/OM-Kamera @ c059200 — © 2026 Dennis Deutschkämer | MIT | **Kod kopyalandı (değiştirilerek):** önizleme dizisinden JPEG canlı kare (`LiveView.frame`/`stop`), zebra + peaking analizi ve `luma` (`LiveAnalysis.analyse`), işçi thread döngüsü (`LiveAnalysis.loop`). Lisans metni: `licenses/om-kamera.txt` | `camera/SonyLiveFrames.java`, `core/LiveAnalysis.java`, `ui/LiveAssist.java` |
| rony-x2/OM-Kamera @ c059200 — © 2026 Dennis Deutschkämer | MIT | **Kod uyarlandı:** SNTP paketi ve ofset hesabı (`CameraClock.ntp`/`readTs`/`writeTs`); el tutuşu enstantane kuralı 1/(crop × odak) ± durak (`AutoIso.limit`) | `core/Sntp.java`, `camera/CameraMath.java` |
| rony-x2/OM-Kamera, hhb/sony-pmca-webcontrol | MIT | Kod yok, bulgu: `shiftFocusPosition` a6000'i donduruyor (OM-Kamera `Sequencer.java:1003`, webcontrol `docs/API.md:100`) | `core/BodyQuirks.java` |

**Kod alınmayan referans:** voxivoid/recipe-lab-sony-pmca **GPL-3.0**. Ondan kod kopyalanmadı; yalnızca WB kaydırma için
hangi `Camera.Parameters` anahtarlarının kullanıldığı teyit edildi (`light-balance-for-white-balance`,
`color-compensation-for-white-balance`). Bu anahtarlar zaten firmware'den çıkarılan
`rea-datas/maps/pkeys_*.tsv` dosyasında var. Başlangıç tarifleri (`core/Recipes.java`) bizim değerlerimiz.

**Ölçüm kaynağı (APK'da değil):** RawTherapee Film Simulation Collection 2015-09-20 (HaldCLUT). Hazırlayanlar:
Pat David, Pavlov Dmitry, Michael Ezra. Lisans: **CC BY-SA 4.0**. LUT dosyaları ne repoda ne APK'da var. Yalnızca
laptopta `tools/lut_fit.py` ile ölçüldü. `tools/lut_results/*.json` bu ölçümlerin sayısal özeti. Film tariflerinin
(`core/Recipes.java`) yönü bu ölçümlerden geliyor, değerler bizim yorumumuz (02_tarifler_ve_renk.md §6).

Sony davranışları (DAConnectionManager.finish, AppInfoReceive alanları) a6000 firmware'indeki Sony
launcher kodundan okundu (00_on_kontrol.md §6b).

NPF kuralı (Frédéric Michaud, Société Astronomique de France) yalnızca formül olarak kullanıldı (`CameraMath.npf`).
