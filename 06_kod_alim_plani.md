# Kod Alım Planı ve Gimbal Araştırması (2026-12-03)

Bu belge [05_referans_repolar.md](05_referans_repolar.md)'deki önerileri **kod düzeyine** indirir: hangi dosya hangi
repodan alınır, bizim mimariye (saf Java, `CameraBackend` + `FakeBackend`, `core/` JVM testli) nasıl uyar. Kural:
sıfırdan yazma yok; MIT kod alınır ve `app/NOTICE.md`'ye eklenir, GPL / lisanssız kod alınmaz.

Klonlar (`refs/`, git'e girmez):

| Klasör | Repo | Commit | Lisans |
|---|---|---|---|
| `refs/OM-Kamera` | rony-x2/OM-Kamera | c059200 | MIT (© 2026 Dennis Deutschkämer) |
| `refs/sony-pmca-webcontrol` | hhb/sony-pmca-webcontrol | 55224bf | MIT |
| `refs/pmca-timelapse` | nathanrcast/pmca-timelapse | 30bbb55 | MIT |
| `refs/sony-pmca-film-inverter` | largen-l/sony-pmca-film-inverter | ebc76b7 | MIT |
| `refs/a6000-Mods` | Kagander/a6000-Mods | 2335146 | MIT (native, P3) |
| `refs/sonia` | victor141516/sonia | 8b734f4 | MIT |
| `refs/sony-a6000-double-exposure` | PedroArthurr/sony-a6000-double-exposure | 4116d95 | MIT |

Boyut karşılaştırması: Super App 4 248 satır; OM Kamera 20 533 satır (tek parça `Ui.java` 2 899, `CameraSession`
1 888). OM Kamera'yı **çatal olarak almak** mimarimizi (test edilebilir `core/`, Fake/Sony backend ayrımı) kaybettirir;
bu yüzden **modül modül alım** öneriliyor.

---

## 1. Kod incelemesinde çıkan yeni P0 bulgusu

### 1.1 `shiftFocusPosition` a6000'de kamerayı donduruyor ⚠ kritik
- **İki bağımsız kaynak:** OM-Kamera `Sequencer.java:1003` ("The a6000 has no focus drive for apps;
  shiftFocusPosition freezes it completely") ve webcontrol `docs/API.md:100`, `docs/DESIGN.md:69`
  ("shiftFocusPosition() hangs on ILCE-6000").
- **Bizde:** `SonyBackend.shiftFocus()` → `cam.shiftFocusPosition(steps)`; çağıranlar `SequenceModes.java:202`
  (focus stack) ve `AstroMode.java:168` (sonsuza odakla). İkisi de `c.focusShift` ile kapılı
  (`SonyBackend.java:323`, `isSupportedFocusShift()`), ama a6000'in buna ne döndürdüğü bilinmiyor. `true` dönerse
  donma riski açık. (İlk sürümdeki "kontrol yok" ifadesi yanlıştı; Fable düzeltmesi.)
- **Çelişki:** OM Kamera a6000'de `focus-drive-supported=false` diyip focus bracket'i tamamen kapatıyor; webcontrol ise
  a6000'de `startOneShotFocusDrive` + odak konumu geri bildirimiyle (`setFocusDriveListener`) kapalı döngü yapıyor ve
  a6000'i "tam destek" listeliyor. Kesin olan: **a6000'de `shiftFocusPosition` çağrılmamalı.**
- **Düzeltme:**
  0. a6000'de (model adına göre) `shiftFocusPosition`'ı **sert kapat**, `focusShift` değerinden bağımsız.
  1. `Caps`'e `focusDrive` ekle: `isFocusDriveSupported() && getMaxFocusDriveSpeed() > 0` (OM-Kamera
     `CameraSession.java:878`, parametre anahtarları `focus-drive-supported` / `max-focus-drive-speed` iki gövdenin
     `pkeys_*.tsv`'sinde ✅ var).
  2. a6000'de `shiftFocusPosition` hiç çağrılmasın. Focus stack ve Astro "sonsuza odakla" ya gizlensin ya da
     webcontrol'ün `startOneShotFocusDrive` kapalı döngüsüne geçsin (§2.3). ⚠ Cihazda: a6000'de
     `startOneShotFocusDrive` ve `FocusDriveListener` gerçekten çalışıyor mu (`focus-drive-supported` değeri ne)?
  3. 04_uat_senaryolari.md'ye "a6000 focus stack: kamera donmamalı" senaryosu ekle.

### 1.2 RAW-only koruması (05 §3 P0, teyit)
Referanslarda hazır uygulama yok (OM Kamera ve pmca-timelapse kalite anahtarına dokunmuyor). Kanıt Recipe Lab #100,
ama Recipe Lab `Camera.takePicture` yolunu kullanıyor, biz `burstableTakePicture`: **bizim yolda kanıtlanmadı**.
Koruma ucuz olduğu için yine yazılır; kaliteyi sessizce değiştirmek yerine kullanıcıya sorulur. Bizim `SessionGuard` + `CameraBackend.write()` ile ~30 satırlık yeni kod: çekimden önce kalite
anahtarını oku, RAW-only ise RAW+JPEG'e yaz, okuyup doğrula, değilse çekme. Anahtar zaten haritada: `storage-fmt`
(`pkeys_6000V321.tsv:189`), değerler `jpeg` / `raw` / `rawjpeg`, `setPictureStorageFormat`.

### 1.3 Deklanşör akışımız doğru
`SonyBackend`: `burstableTakePicture()` → `onShutter` içinde `cancelTakePicture()`. OM Kamera da aynısını yapıyor
(`CameraSession.java:1445`: "for a single shot it has to be ended with cancelTakePicture, otherwise the next
burstableTakePicture fails"). Değişiklik gerekmiyor.

---

## 2. Modül modül alım listesi

### 2.1 Canlı kare + zebra / peaking / RGB histogram (P1) — OM-Kamera
| Kaynak | Satır | Bizde nereye | Uyarlama |
|---|---|---|---|
| `LiveView.java` | 95 | `camera/SonyBackend` içine `liveFrame()` | `CameraSequence.open` → `startPreviewSequence(PREVIEW_FRAME_FORMAT=256, 640 px, JPEG ≤100 KB)` → `getPreviewSequenceFrames(1)` → `DeviceBuffer.read` → `release`. 5 sn boşta `stopPreviewSequence` |
| `LiveAnalysis.java` | 223 | `core/LiveAnalysis` (analiz saf Java: `analyse()`, `histogram()`, `luma()`) + `ui/HudView` (maske çizimi) | Bitmap çözme Android'e bağlı; `int[]` piksel → maske kısmı JVM'de test edilebilir. False color için `analyse()`'a ton haritası eklenir |
| — | — | `CameraBackend.liveFrame()` | `FakeBackend`: sabit test JPEG'i |

⚠ film-inverter (a6500) "the camera gives apps no live-view frames" diyor (`MainActivity.java:49`), ama bu yalnızca
bir yorum; repoda `startPreviewSequence` çağrısı yok, yani denenmemiş. a6000 için üç kaynak var: OM Kamera,
webcontrol ve double-exposure tanılaması (640×424, ~30 KB, ~5,5 kare/sn, çözme 84 ms). a6500'de test yok.
`getPreviewSequenceFrames` bloke eder: **ayrı thread şart** (bizim `Sequencer` Handler tabanlı). Cihazda iki gövdede de denenmeli; çalışmazsa HUD
özellikleri gövdeye göre gizlenir (`Caps`).

### 2.2 Doğrudan başlatma (P2'ye indirildi, cihaz teyidine bağlı) — OM-Kamera
⚠ Recipe Lab belgesine göre (`docs/PICTURE-PROFILES.md:56-60`) bu yayın **açılıştan 20–25 sn sonra da** ve her uygulama
açılışında `onResume`'dan sonra geliyor; `RECEIVE_BOOT_COMPLETED` izni gerekiyor. Doğruysa Super App çekim ortasında
kamerayı ele geçirebilir. Zamanlama cihazda görülmeden eklenmez.

`AppListReceiver.java` (50 satır) aynen; manifest'e `<receiver>` + `com.android.server.DAConnectionManagerService.BootCompleted`
intent-filter. Kapanışta `markLeft()` çağrısı (`SuperActivity.onPause`). Ayar: Menü → "Doğrudan başlat" (varsayılan kapalı).

### 2.3 Kapalı döngü odak (P0/P1) — webcontrol
| Kaynak | Bizde | Not |
|---|---|---|
| `CameraGoalController.setFocusPosition`, `chooseFocusSpeed`, `predictFocusStep` (~120 satır) | `core/FocusLoop` (saf Java; konum geri bildirimi ve sürüş bir arayüzden gelir → JVM testi yazılır) | Adım modeli `(0.0491 + 0.2667·0.9634^z)·2.615^speed` yalnızca **E PZ 16-50**'de ölçülmüş. Başka lenste yanlış hız seçer ama döngü konumu okuduğu için yine yakınsar (sadece yavaş) |
| `MacroServerActivity` `setFocusDriveListener` (satır 248) | `SonyBackend` | `FocusPosition` geri bildirimi; lens MF'de olmalı |
| Elle müdahale algılama (ters yön → iptal), 24 sıfır adımda `stalled` | aynen | |

### 2.4 Holy Grail + zamanlama yardımcıları (P1) — pmca-timelapse `core/`
`core/` paketi **yalnızca `java.util` / `java.text`** kullanıyor ve kendi JVM testleriyle geliyor
(`ExposureRampTest` 338 satır, `SchedulerTest` 784 satır). Bizim `Sequencer` zaten mutlak zamana göre bekliyor
(`Sequencer.java:65`), o yüzden `Scheduler` alınmaz; şunlar alınır:

| Dosya | Satır | İşlev |
|---|---|---|
| `ExposureRamp.java` + test | 294 | Kare başına tek adım: aydınlanırken önce enstantane (slot sınırına kadar) sonra ISO; kararırken önce ISO sonra enstantane |
| `RampController.java`, `StepTable(s).java` | — | Ortalama, bekleme, tablo |
| `LenrGuard.java` | — | Uzun pozlama NR'yi koşu boyunca kapat; çökmeden sonra "bayat bayrak" ile geri aç (bizim `SessionGuard` deseniyle aynı) |
| `StartTime.java`, `StartMode.java` | — | "Şimdi / gecikme / saat hh:mm" başlangıç |
| `ShotLogCsv.java`, `ShotRecord.java` | — | `LOG.CSV` — ⚠ kamera açıkken açık tutulan dosya "oturumda ilk çekimden sonra kayıt yok" hatasına yol açıyor (film-inverter `probe5-8.md:111-120`, Recipe Lab): tamponla, çekim anı dışında aç-yaz-kapat; masaüstü `tools/assemble.sh` + `tools/analyze_log.py` de alınır |
| `BracketTiming.java` | — | Bracket + interval süre uyarısı |

Paket adı `pmca.superapp.core.tl` altına taşınır, NOTICE'a MIT atfı.

### 2.5 Ton eğrisi (P2'ye indirildi) — film-inverter
⚠ Risk: film-inverter'da 98 tablo oluşturulunca / 12 tablo sızınca kamera kilitlendi (güç tuşu yanıtsız, pil çıkarma,
"Recovering data"; `docs/api-usage/probe5-8.md:28-33`). `SessionGuard` gamma tablosunu kapsamaz. Kapı:
`isExtendedGammaTableSupported()`. Kanıt yalnızca a6500'den.

`MainActivity.applyCurve()` (satır 1719–1745) ve geri yükleme (1819–1823):
- `cameraEx.createGammaTable()` → `byte[getSize()]`, **1024 × u16 LE, 0..1023** → `t.write(b)` → `setExtendedGammaTable(t)`.
- **Oturum başına en fazla 2 tablo, dönüşümlü kullan** ("more hung the camera"); çıkışta `setExtendedGammaTable(null)`,
  150 ms bekle, tabloları `release()`.
- İstekleri sınırla (`CURVE_MIN_MS`).
Bizde: `Recipe`'ye isteğe bağlı `curve` alanı, `SonyBackend.applyCurve(int[1024])`, `FakeBackend` kaydeder.
Ayrıca film-inverter WB'yi `white-balance-shift-mode=true` + `white-balance-shift-lb/cc` ile yazıyor: 00 §2'deki
"hangi anahtar menüdeki değere karşılık geliyor" sorusuna ikinci bir veri noktası.

### 2.6 P2 adayları
| Özellik | Kaynak dosya | Satır | Not |
|---|---|---|---|
| SMB 2/3 yükleme | OM `Smb2.java` | 966 | Saf Java, imza + şifreleme. Ağ işi ana thread dışında (a6500 / API 16 kuralı) |
| FTP yükleme | OM `FtpUpload.java` | 609 | |
| Auto ISO odak uzaklığına bağlı min. enstantane | OM `AutoIso.java` | 248 | Bizdeki `RecipeExtras.K_MIN_SHUTTER` ile birleşir |
| NTP saat ofseti | OM `CameraClock.java` | 598 | a6000 uygulamadan saat ayarlayamıyor |
| Tarayıcı uzaktan kontrol | webcontrol `MacroHttpServer` + `RpcDispatcher` (NanoHTTPD) veya OM `DebugServer` | 620 + 659 | Yansımalı RPC'yi **beyaz liste ile** al; `shiftFocusPosition` listeden çıkarılmalı |
| CAPS / tanılama | pmca-timelapse `CapsDumpActivity` + `CapsFormat` (+ test) | 678 + 359 | Bizim `pmca-info.apk` ile birleştir |
| Çoklu pozlama tanılaması | double-exposure (heap, JPEG çözme hızı ölçümü) | — | Katman 2 (kamera içi karanlık oda) kararından önce |
| Google Photos / TLS | sonia (Mbed TLS, native) | — | Native gerektirir; yalnızca HTTPS zorunluysa |

### 2.7 Alınmayacaklar
- OM Kamera `Ui.java`, `OverlayView.java`, `MainActivity.java`: kendi menü / HUD sistemimiz var, tek parça yapı.
- OM Kamera `RawCore` / `librawcore.so`, `Heif.java`: native, P2-10 kararına kadar bekler.
- a6000-Mods: P3, ayrı karar.

---

## 3. Gimbal: Zhiyun Weebill 3S

### 3.1 Resmi uyumluluk listesi
Kaynak: Zhiyun *WEEBILL-3S Camera Compatibility List (Camera Control)* V1.00, 10 Mayıs 2023, gimbal firmware V1.70
([PDF](https://www.lacameraembarquee.fr/img/cms/fiches-produit/WEEBILL-3S%20Compatibility%20List%20(Camera%20Control).pdf)),
ve *WEEBILL-S Camera Compatibility List* V1.95
([PDF](https://oss.zhiyun-tech.com/zyplay/instructions_edit/supportmodel/WEEBILL-S-Camera-Compatibility%20List%20-%20EN.pdf)).
Sütun eşlemesi PDF metninden çıkarıldı ⚠.

| Gövde | Liste | Kamera FW | Kablo | Foto | Video kayıt | Zoom | Yarım basış AF | Canlı önizleme, enstantane/diyafram/ISO/EV | Elektronik takip odağı |
|---|---|---|---|---|---|---|---|---|---|
| **a6500** | Weebill 3S | **V1.06** (bizim hedef sürüm) | Type-C → Multi USB (LN-UCUS-A03) | ✅ | ✅ | ✅ | ✅ | ❌ | ❌ |
| **a6000** | Weebill 3S | — | — | **Listede yok** | | | | | |
| a6000 | Weebill S (eski model) | **v3.21** (bizim hedef sürüm) | Micro USB → Multi USB | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ |

Listedeki notlar: kameranın **USB Connection = "PC Remote"** olmalı; önce gimbal sonra kamera açılmalı; elektronik
odak için "Zoom setting = On: Digital zoom" ve JPEG. Bluetooth odak/zoom yalnızca yeni gövdelerde (a6400, a6600,
A7 III…); a6000 ve a6500'de Bluetooth kumanda yok.

### 3.2 Geliştirme gerekir mi?
**Stok kamera arayüzüyle kullanım için hayır.** Gimbal Sony'nin kendi Multi terminal / PC Remote protokolüyle
konuşuyor; bunu kamera firmware'i işliyor. a6500 için kesin (3S listesinde V1.06). a6000 için belirsiz: 3S listesinde
yok, Weebill S'te 3.21 ile ama farklı kabloyla (Micro USB → Multi) listeli. ⚠ denenmeli.

**Super App açıkken gimbal kontrolünün çalışıp çalışmadığı bilinmiyor; ikisi birbirini dışlıyor olabilir.**
Şimdilik yapılacak tek iş log; eşleme ve entegrasyon cihaz oturumundan sonra.

| Konu | Durum | Yapılacak |
|---|---|---|
| Gimbal deklanşör / kayıt tuşları uygulamaya nasıl geliyor? | Bilinmiyor. Gimbal **USB PC Remote** ile konuşuyor, IR ile değil; `ISV_KEY_IR_*` (552/553/643/579/580) Sony IR kumandası içindir. Daha olası adaylar: `KeyLogicCode.FUNC_REMOTE_CAPTURE` 1080, `HALF_SHUTTER` 1079, `MOVIE` 1099 (`fw_6000V321.norm:1705-1721`) | Önce yalnızca **tanınmayan tuş ve olay logu** (P0, sıfır risk); eşleme cihaz oturumundan sonra. IR eşlemesi IR kumanda için ayrı, küçük bir kazanım |
| PC Remote (USB PTP) açıkken PMCA uygulaması çalışıyor mu? | Bilinmiyor; **birbirini dışlıyor olabilir**: `CAUTION_ID_FACTOR_USB_REMOTE_APP_INACTIVE_MSG` 3230 ve `..._PC_FUNC_ACTIVE_MSG` 3229 (`fw_6000V321.norm:5354-5355`, adından çıkarım), ayrıca `CAUTION_ID_EXEC_INH_USBMODE` | ⚠ Cihazda: gimbal bağlıyken Super App açılıyor mu, sekans sırasında gimbal tuşu sekansı bozuyor mu. `inhibition()` kontrolümüz bunu yakalamalı |
| Kurulum çakışması | `pmca-console install` Mass Storage / MTP ister, gimbal PC Remote ister | Rehbere: kurulumdan sonra USB Connection'ı PC Remote'a al |
| Güç | a6000 çekim sırasında USB'den güç almıyor (03 #16); gimbal kabloyla şarj etmez | Bilgi: uzun interval'da dummy pil |
| Fırsat | Gimbal kayıt tuşu = Super App'te "sekansı başlat/durdur" | İsteğe bağlı, tuş kodu teyidinden sonra |

Bluetooth tarafında geliştirme **gerekmiyor / mümkün değil**: a6000 ve a6500'ün Bluetooth kumanda desteği yok.

---

## 4. Uygulama sırası (Fable değerlendirmesinden sonra)

1. ✅ (0.3.0, `dev/0.3`) P0: `storage-fmt` koruması (kullanıcıya sorar); a6000'de `shiftFocusPosition` için sert kapı; tanınmayan tuş ve
   olay kodu logu (cihaz oturumunun verimini belirler). UAT senaryoları. Kamera gerekmez.
2. ✅ (0.3.0) pmca-timelapse `core/`: ExposureRamp + RampController → Holy Grail; LenrGuard, StartTime (kamera RTC),
   ShotLogCsv (`DARKROOM/LOG.CSV`, aç-yaz-kapat). 67 referans testi `org.junit` uyum katmanıyla.
3. ✅ (0.3.0) Tanılama / CAPS dökümü: Cihaz bilgisi → `DARKROOM/CAPS-<MODEL>.TXT` (UAT §15). ⚠ sorularının çoğunu tek
   cihaz oturumunda yanıtlar.
4. Canlı kare + zebra / peaking / false color (ayrı thread).
5. Kapalı döngü odak: önce a6500, cihaz teyidinden sonra.
6. Doğrudan başlatma: yayın zamanlaması cihazda görülene kadar bekler.
7. Ton eğrisi: önce a6500'de, sayaçlı 2 tabloluk havuz, çıkış sırası, `isExtendedGammaTableSupported()` kapısı.
8. Gimbal eşlemesi: log sonuçlarına göre.

Ucuz P2'ler araya girebilir: Auto ISO min. enstantane (odak uzaklığına bağlı), NTP saat ofseti (ikisi de saf Java).

## 5. Lisans uyumu (eksikti)

- `app/NOTICE.md` şu an tam metin için `../refs/`'e işaret ediyor; `refs/` git'e girmiyor. Kod kopyalanınca MIT metni
  ve telif satırı repoya (`app/licenses/`) ve tercihen APK'ya girmeli.
- Kopyalanan her dosyanın başına kaynak repo + commit + "değiştirildi" notu.
- pmca-timelapse: `LICENSE.txt` yalnızca "© 2017 Jonas Juffinger"; nathanrcast katkısı ve Holy Grail'in Frosbe
  kökeni (Frosbe/SonyHolyGrailTimelapse lisansı teyit edilmeli) atfa eklenmeli.
- webcontrol NanoHTTPD 2.1.1 (BSD-3) getiriyor: alınırsa ayrı atıf.
- `refs/pmca-livestream` lisanssız: kod alınmaz.
- Yansımalı JSON-RPC ve kök kabuk 00 §3 "asla" listesinin ruhuyla çatışıyor: alınırsa sıkı beyaz liste, ağdan komut yok.

## 6. Bağımsız değerlendirme notu

Bu belge ve 05, Fable modeliyle kaynak koddan bağımsız doğrulandı (2026-12-03). Doğrulananlar: CameraSequence API'si
(iki gövde + stub), a6000 canlı kare (üç kaynak), `shiftFocusPosition` donması (iki kaynak), GammaTable kuralları,
pmca-timelapse `core/` saf Java, tüm MIT lisanslar ve commit'ler, Weebill 3S a6500 satırı (sütun eşlemesi sonucu
değiştirmiyor), IR kodları. Düzeltilenler yukarıda işlendi.
