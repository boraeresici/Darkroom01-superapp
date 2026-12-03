# Referans Repo Analizi: Projeyi İleri Taşıyacak Bulgular (2026-12-03)

Kaynaklar: GitHub `topic:magic-lantern` (30 repo), `ArcaneLantern` org'u (18 repo), `sony a6500` (8) ve `sony a6000`
(46) aramaları. Bunlardan ~45 repo okundu. Super App ile ilgili olanlar kod düzeyinde incelendi.

İşaretler: **✅ doğrulandı** = bizim firmware haritalarımızda (`rea-datas/maps/fw_*.norm`, Sony kaynakları) ya da
repo kodunda kontrol edildi. **📄 README** = yalnızca projenin kendi beyanı, cihazda ⚠ doğrulanmalı.
**Lisans** sütunu kodun alınıp alınamayacağını belirler (bkz. memory: MIT alınır, GPL alınmaz).

---

## 1. Özet: oyunu değiştiren 6 bulgu

| # | Bulgu | Neyi değiştiriyor | Kaynak | Lisans |
|---|---|---|---|---|
| 1 | **a6000'de canlı görüntü pikseli alınabiliyor**: `CameraSequence.startPreviewSequence` + `PREVIEW_FRAME_FORMAT=256` (JPEG, 640 px) → `getPreviewSequenceFrames` | 00_on_kontrol §2'deki "a6000'de false color / zebra / peaking / hareket tetikleme **yapılamaz**" hükmü düşüyor. API iki gövdede ve **bizim stub jar'ımızda zaten var** ✅ | rony-x2/OM-Kamera `LiveView.java`, `LiveAnalysis.java` | MIT ✅ |
| 2 | **Yarı otomatik başlatma**: Sony, Uygulama listesi açılırken `com.android.server.DAConnectionManagerService.BootCompleted` broadcast'i gönderiyor; bir `BroadcastReceiver` Super App'i liste yerine doğrudan açabiliyor (20 sn içinde tekrar açınca normal liste) | idea.md / 00 §1'deki "otomatik başlatma yok, yalnızca C1/C2 kısayolu" sonucunu iyileştiriyor. Broadcast Sony kodunda var ✅ (`AvindexProviderReceiver.java`) | OM-Kamera `AppListReceiver.java` | MIT ✅ |
| 3 | **a6000'de RAW-only + uygulamadan deklanşör = kamera yeniden başlıyor** | Bizim Interval / Bracket / Focus stack / Bulb modlarımızda bu koruma **yok** (grep ile kontrol edildi) → **hata, P0** | voxivoid/recipe-lab #100 (kapalı, log ile doğrulanmış), stellaglitch/A6000_Rewired | (bilgi) |
| 4 | **a6000'de S-Log2 / LogC3 / Classic Chrome, ISP seviyesinde**: ISP gamma SRAM'i `PA 0xF3215300` (96×u32), renk matrisi `0xF321550C`; RAM'e yazılıyor, flash'a değil, pil çıkınca stok | "a6000'de Picture Profile yok" sınırının üstüne çıkan tek yol. Ama **native + root + RAM yaması**: proje mimarimizin (saf Java, `ScalarProperties.setInt` yasak) dışında | Kagander/a6000-Mods (uygulama), voxivoid/a6000-qemu `mods/look` (adresler) | MIT / GPL-2 |
| 5 | **a6000 QEMU emülatörü**: stok 3.21 firmware'ini değiştirmeden açıyor, tuşlar, USB (pmca-console bağlanıyor), HDMI, Wi-Fi, SD çalışıyor | "Tam simülatör yok" (idea.md §3) artık kısmen yanlış. **Ama PMCA/Android uygulama çalışma zamanı ve canlı görüntü henüz yok** (⬜), kendi kameranızın NAND dökümü gerekiyor | voxivoid/a6000-qemu | GPL-2 (araç olarak kullanılır, gömülmez) |
| 6 | **Uygulamadan ayrılıp yaşayan native "watcher" süreç** + Backup.bin ayar ID'leri: stok kamera arayüzündeyken C1 basışını izleyip ayar değiştiriyor, normal kapat/aç'ta yaşıyor, pil çıkınca ölüyor | "Aynı anda tek uygulama" kısıtını kısmen aşan desen: stok arayüzde çalışan arka plan davranışları (ör. tuşla tarif değiştirme) | Ar1anb/evf-toggle-sony-a6000 | **Lisans yok** → yalnızca fikir ve ID'ler (olgu) |

---

## 2. Varsayımlarımızı değiştiren bulgular (belge düzeltmeleri)

| Bizim belgedeki iddia | Yeni kanıt | Kaynak | Ne yapılmalı |
|---|---|---|---|
| 00 §2: "a6000'de canlı görüntü analizi yalnızca histogram, false color/zebra yapılamaz" | `CameraSequence` preview JPEG kareleri a6000 3.21'de çalışıyor; OM Kamera bununla zebra, peaking, RGB histogram yapıyor (3–5 maske/sn, 640 px kare yarım boyutta çözülüyor) | OM-Kamera (a6000 3.21'de test edilmiş 📄), API ✅ | 00 §2 tablosunu güncelle, 03 §4.7'yi yeniden değerlendir |
| 00 §1: "otomatik başlatma yok" | Uygulama listesi açılınca doğrudan Super App (BootCompleted receiver). Açılışta tam otomatik değil, ama MENU→Uygulama tek adım | OM-Kamera ✅ | Ayar olarak ekle (varsayılan kapalı) |
| 03 #13 / HUD: "su terazisi a6000'de gizli" | Doğru. a6000'in yönelim sensörü **optik ve ikili**, eğim açısı vermiyor. İki bağımsız kaynak teyit ediyor | nicolvus R88, OM-Kamera README | Değişiklik yok, belgeye kaynak ekle |
| idea.md: "tam kamera simülatörü yok" | a6000-qemu stok firmware'i açıyor; PMCA uygulama çalışma zamanı henüz yok | voxivoid/a6000-qemu | FakeBackend stratejisi geçerli; QEMU ileride kurulum / USB / HDMI testleri için |
| 03 #18: "a6000'de sessiz deklanşör yok, firmware yaması riskli" | Özel firmware (CFW 3.30+) ile elektronik deklanşör **çalışıyor** ama: bir kamera tuğlalandı (SWD ile kurtarıldı), CFW'de video oynatılmıyor, `iso` build açılış döngüsüne giriyor | nicolvus/a6000-fw-decomp, RafalB82/sony-a6000-re | Super App kapsamına **alınmaz**; kullanıcı rehberinde "bilinçli risk" diye link verilebilir |
| (yok) | a6000 firmware'i imzasız, yalnızca CRC32 (RafalB82, nicolvus); ama suxia2008 "içerik değişince `Invalid data`" diyor | Çelişkili | Firmware yazma zaten kapsam dışı; not olarak kalsın |
| (yok) | a6500'de "canlı görüntü oturumu başına tek kayıt" gözlemi: Film Inverter her çekimden sonra kamerayı kapatıp açıyor (~6 sn/kare) | largen-l/sony-pmca-film-inverter 📄 | ⚠ a6500 interval/stack sekanslarında cihazda kontrol et (README "Cihazda doğrulanacaklar"a ekle) |
| (yok) | SD kart dosya sistemi (FuFsys) uygulamanın yalnızca **önceden var olan** klasörlere yazmasına izin veriyor | phaseneko/OpenFilm6K 📄 | Bizi şu an etkilemiyor (profiller `getFilesDir()`'de). SD'ye log/export eklenirse dikkat |
| (yok) | Uygulama içinden yapılan bazı ayarlar (C1 işlevi, FINDER/MONITOR) Backup.bin ID'leriyle okunup yazılabiliyor: `0x01070c71` C1 işlevi, `0x01070b09` monitör kapalı, `0x010708e0` aktif ekran. a6000'de gizli **ND filtre menüsü** var (C1 = `0x40`) | Ar1anb/evf-toggle 📄 | Bilgi. Backup.bin yazma bizim "asla çağrılmayacaklar" listemizin ruhuna aykırı; yalnızca okuma düşünülebilir |

---

## 3. Önerilen iş listesi (öncelik sırasıyla)

### P0: Hata düzeltmesi
1. **RAW-only koruması** (tüm sekans modları + uygulama içi deklanşör). Çekimden önce Quality'yi oku; RAW-only ise
   RAW+JPEG'e geçir, kamera onaylamazsa çekme; çıkışta geri yükle (SessionGuard zaten bunu yapabilir).
   Kaynak: Recipe Lab #100 (`QUALITY=0` ile her çekimde yeniden başlama logu), A6000_Rewired README "Using The App".
   Ayrıca UAT'a senaryo olarak ekle (04_uat_senaryolari.md).

1b. **a6000'de `shiftFocusPosition` çağrılmamalı**: iki bağımsız kaynak (OM-Kamera, webcontrol) kamerayı
   dondurduğunu söylüyor. Bizim focus stack ve Astro "sonsuza odakla" bunu kullanıyor (`isSupportedFocusShift` kapısının a6000'de ne döndüğü bilinmiyor). Ayrıntı ve düzeltme:
   [06_kod_alim_plani.md](06_kod_alim_plani.md) §1.1.

### P1: Yüksek değer, düşük risk, saf Java (mimariye uygun)
2. **Canlı görüntü kareleri → HUD**: `CameraSequence` preview JPEG ile a6000 + a6500'de
   **zebra, focus peaking, false color, RGB histogram**. OM Kamera `LiveView.java` + `LiveAnalysis.java` (MIT, ~320 satır)
   neredeyse doğrudan alınabilir. CameraBackend'e `liveFrame()` ekle, FakeBackend'de sabit bir JPEG döndür.
   Dikkat: çekim sırasında dizi durdurulmalı (`isCapturing`), boştayken 5 sn sonra durdur (pil).
   ⚠ film-inverter a6500 için "kamera uygulamalara canlı kare vermiyor" diyor; a6500'de test yok, cihazda doğrulanmalı.
3. **Doğrudan başlatma** (⚠ 06 §2.2: yayın açılıştan 20–25 sn sonra da geliyor, cihaz teyidine kadar P2) (ayar, varsayılan kapalı): `AppListReceiver` + manifest'te
   `DAConnectionManagerService.BootCompleted` intent-filter. 20 sn kaçış penceresi. Kaynak: OM-Kamera (MIT).
4. **Holy Grail interval** (gün batımı/doğumu pozlama rampası: önce enstantane, sonra ISO, kare başına ≤1/3 EV,
   ortalama + bekleme). Ayrıca: "At time" başlangıç, LENR'i koşu boyunca kapatma, kare zamanlamasını `t0 + n·interval`
   (geç kalan kare atlanır, yetişilmez), `LOG.CSV`. Kaynak: nathanrcast/pmca-timelapse (MIT; Frosbe/SonyHolyGrailTimelapse
   kökenli), OM-Kamera `TimelapsePlan.java` (MIT).
5. **Focus stack'i kapalı döngüye çevir**: `startOneShotFocusDrive(dir, speed)` hız başına adım boyu doğrusal değil
   (hız 1–2 ≈ 0.1, 5 ≈ 7–8, 7 ≈ 50 birim) ve hedefe varmadan `stalled` durabiliyor (16 hedefin 8'i). Her adımdan sonra
   `FocusPosition` geri okunmalı, hedefe ulaşılmadıysa yeniden dene, varılamadıysa çekme ya da logla.
   Kaynak: hhb/sony-pmca-webcontrol `docs/FOCUS_DRIVE_CALIBRATION.md` + `CameraGoalController.java` (MIT).
   Bizim `AstroMode` ve focus stack şu an açık döngü `shiftFocusPosition` kullanıyor.
6. **Ton eğrisi katmanı (Recipe)** (⚠ 06 §2.5: fazla tablo kamerayı kilitliyor, P2'ye indirildi): Film Inverter "kameranın kendi işlemcisi ters ton eğrisi uyguluyor, canlı görüntü
   ve JPEG pozitif" diyor → `setExtendedGammaTable` gerçekten çalışıyor olabilir. Tariflere özel eğri (soluk siyah,
   film omuzu) eklenebilir. Kaynak: largen-l/sony-pmca-film-inverter (MIT). ⚠ Cihazda doğrula.

### P2: Orta değer veya orta zorluk
7. **Wi-Fi tarayıcı uzaktan kontrol + MJPEG canlı görüntü + JSON-RPC** (03 §4.5'in üstüne): kamera kendi
   ev Wi-Fi'ına bağlanıp `http://<ip>:8080` sunuyor. Kaynak: hhb/sony-pmca-webcontrol (MIT, NanoHTTPD,
   React UI), OM-Kamera `DebugServer`/`Network` (MIT).
8. **NAS / SMB / FTP otomatik yükleme** (03 §4.5, şikayet #19): OM Kamera'nın saf Java SMB 2.0–3.1.1 istemcisi
   (`Smb2.java`) ve `FtpUpload.java` (MIT). Alternatif: zhanghao0730/a6000-raw-transfer'ın "sıfır hesaplama" tasarımı
   (EXIF içi küçük resim ve ARW gömülü önizlemeyi doğrudan servis etmek; HTTP + UPnP/DLNA; Sony'nin özel
   `wifi-direct` servisini yansıma ile açmak) — **lisans yok**, yalnızca fikir.
9. **Çoklu pozlama** (Sony'nin ücretli uygulaması kapandı): ghost overlay (%25/50/75), 4 harman (Add/Film, Average,
   Lighten, Darken), lineer ışıkta harman, geri al. Fikir: Globiii/multiexpo (**tüm hakları saklı**, kod alınmaz),
   PedroArthurr/sony-a6000-double-exposure (MIT, henüz yalnızca tanılama: heap, JPEG çözme hızı ölçümü — bu ölçümler
   faydalı).
10. **Kamera içi RAW birleştirme**: son N RAW'ı ortalama (gürültü), toplam, maksimum (yıldız izi), focus stacking;
    DNG/TIFF çıktı. Kaynak: OM-Kamera `RawCore`/`librawcore.so` (MIT, native C). NDK gerektirir.
11. **CAPS / tanılama dosyası**: model, firmware, hangi API'lerin var olduğu, değer listeleri, tuş logu → kartta tek
    dosya. pmca-timelapse "Camera info" ve Recipe Lab "Save a report" bunu yapıyor. Bizim `pmca-info.apk`'yı Super
    App içine almak cihaz oturumunu hızlandırır.
12. **Auto ISO min. enstantane'yi odak uzaklığına bağlama** ("1/odak × k"). OM-Kamera `AutoIso.java` (MIT).
13. **NTP saat düzeltmesi**: a6000 uygulamadan saat ayarlayamıyor; OM Kamera ofseti tutuyor (MIT).

### P3: Araştırma / yüksek risk (ayrı karar gerektirir)
14. **ISP Look (S-Log2, LogC3, Classic Chrome) a6000'de**: iki yol var.
    - Kagander/a6000-Mods (MIT): Tweak gerektirmeden, Sony IPC üzerinden ayrıcalıklı kabuk (OpenMemories-Platform
      `api/shell.c`), `im.elf`'in `/proc/<pid>/mem`'ine bayt doğrulamalı yazma, hata olursa geri alma, Setup menüsü
      sayfa 6'ya "Look" satırı ekleme. Gerçek a6000'de test edilmiş 📄.
    - voxivoid `mods/look` (GPL-2): ISP gamma SRAM `0xF3215300`, kamera eğriyi ~50 kez/sn geri yazdığı için
      "tut" döngüsü gerekiyor.
    Bu, "Recipe" katmanının üstünde **Katman 0** olur. Mimari etkisi: NDK r16b, **NEON yasak** (kullanıcı alanında
    SIMD → Sony istisna izleyicisi sistemi durduruyor), firmware 3.21'e kilitli, gövde başına adres. a6500 için adres
    yok. Önce Super App'ten ayrı, isteğe bağlı bir "Pro" modülü olarak değerlendirilmeli.
15. **Arka plan watcher süreci** (EVFToggle deseni): stok arayüzdeyken tuşla tarif / profil değiştirme. NDK +
    Backup.bin (OpenMemories-Platform backup sürücüsü) gerektirir. Kod lisanssız → kendimiz yazarız.
16. **Kök kabuk teşhisi**: OSAL `BOOTIN_EXEC` mesajı ile Linux tarafında sabit, salt okunur sorgular (uptime, bellek,
    logcat). OM-Kamera `RootShell` + `rootshell.c` (MIT, Tweak kökenli). Cihaz oturumunda log toplamak için çok
    değerli, ağdan komut alınmamalı.

### Kapsam dışı tutulacaklar
- Özel firmware (CFW) ile sessiz deklanşör, Picture Profile PP1–PP10, genişletilmiş ISO (nicolvus): flash yazar,
  bir kez tuğlaladı. 00 §3 "asla" listesiyle uyumlu olarak dışarıda.
- a6000 open gate (nathan-real, MIT): 3:2 klip alındı ama yalnızca 800 satır, daha keskin deneme canlı görüntüyü
  dondurdu. `/dev/mem` yazıyor.
- ArcaneLantern open-gate kitleri: a7 IV, a6700, FX3, FX30 gibi **PMCA'sız** gövdeler, service mode üzerinden RAM
  yaması (GPL-3). Bizim hedef gövdelerimiz değil; ama "salt okunur ön kontrol → bayt doğrulamalı yazma → döküm"
  güvenlik deseni (a6700 kiti) ISP Look işinde örnek alınmalı.
- RAW video (RuiFu7/a6500-raw-research): sonuç yok, içerik tamamen yapay zekâ üretimi olduğunu kendisi söylüyor.

---

## 4. Repo kataloğu

### 4.1 PMCA uygulamaları (doğrudan rakip / kod kaynağı)

| Repo | Ne yapıyor | Bizim için | Lisans |
|---|---|---|---|
| [rony-x2/OM-Kamera](https://github.com/rony-x2/OM-Kamera) | Sony'nin çekim arayüzünü tümüyle değiştiren uygulama: zebra, peaking, büyüteç, Fn menü (18 slot), My Menu, Holy Grail, BULB time-lapse, kamera içi RAW birleştirme, tarayıcı uzaktan kontrol, **MCP arayüzü**, SMB/FTP yükleme, doğrudan başlatma. a6000 3.21 ve a7II'de test edilmiş | **En kapsamlı rakip ve en değerli kod kaynağı** (P1-2,3,4; P2-7,8,10,12,13; P3-16) | **MIT** ✅ |
| [hhb/sony-pmca-webcontrol](https://github.com/hhb/sony-pmca-webcontrol) | Ev Wi-Fi'ında MJPEG canlı görüntü, yansımalı JSON-RPC (`/api/call`), SSE olayları, kapalı döngü odak/pozlama/zoom, focus stacking + OpenFocus birleştirme | Focus drive kalibrasyon verisi (P1-5), uzaktan kontrol (P2-7) | **MIT** ✅ |
| [nathanrcast/pmca-timelapse](https://github.com/nathanrcast/pmca-timelapse) | TimeLapse+: Holy Grail, At-time, LENR, BRC3, DOFF, CAPS dosyası, ffmpeg derleme ve log analiz araçları | P1-4, P2-11. a6500 birincil hedef | **MIT** ✅ |
| [largen-l/sony-pmca-film-inverter](https://github.com/largen-l/sony-pmca-film-inverter) | a6500'de negatif film tarama: ters ton eğrisi ile pozitif canlı görüntü, film tabanı WB kalibrasyonu, XMP sidecar | P1-6 (ton eğrisi), a6500 "tek kayıt / oturum" uyarısı | **MIT** ✅ |
| [Kagander/a6000-Mods](https://github.com/Kagander/a6000-Mods) | Sony Setup menüsüne Mods sayfası: Look (LogC3/S-Log2/B&W/Classic Chrome) ISP'de, RAM'de | P3-14 | **MIT** ✅ |
| [victor141516/sonia](https://github.com/victor141516/sonia) | a6000'den Google Photos'a Wi-Fi yükleme, kaldığı yerden devam, Mbed TLS (native) | P2-8 için TLS deseni (API 10'un eski HTTPS'i yetmiyor) | **MIT** ✅ |
| [PedroArthurr/sony-a6000-double-exposure](https://github.com/PedroArthurr/sony-a6000-double-exposure) | Çoklu pozlama, şimdilik yalnızca tanılama (heap, JPEG çözme hızı, önizleme boyutu) | P2-9 ölçüm yöntemi | **MIT** ✅ |
| [Globiii/multiexpo](https://github.com/Globiii/multiexpo) | a6500 çoklu pozlama, 4 harman, ghost, seri | P2-9 UX fikri | **Tüm hakları saklı** ❌ |
| [Ar1anb/evf-toggle-sony-a6000](https://github.com/Ar1anb/evf-toggle-sony-a6000) | C1 ile EVF/LCD geçişi; ayrılmış native watcher; Backup.bin ID'leri | P3-15 deseni, §2 ID'leri | Lisans yok ❌ (fikir) |
| [zhanghao0730/a6000-raw-transfer](https://github.com/zhanghao0730/a6000-raw-transfer) | Kamera hotspot'u + HTTP + UPnP/DLNA ile RAW aktarımı, QR kod paneli | P2-8 fikri | Lisans yok ❌ |
| [stellaglitch/A6000_Rewired](https://github.com/stellaglitch/A6000_Rewired) | ARW sensör verisi üstünde "circuit bending", cRAW çözücü/kodlayıcı, çoklu pozlama | RAW-only uyarısı (P0), cRAW kod çözme referansı | Lisans dosyası yok (README GPL diyor) ❌ |
| [phaseneko/OpenFilm6K](https://github.com/phaseneko/OpenFilm6K) | Kamera çeker → telefon LUT + halation + grain ile işler; filigran | FuFsys uyarısı, `SyncAndroidService.SUSPEND` receiver'ı ile kapat/aç sonrası geri gelme | GPL-3 ❌ |
| [voxivoid/recipe-lab-sony-pmca](https://github.com/voxivoid/recipe-lab-sony-pmca) ve Çince çatalları (jcx396905-gif, wslzgf, lamagra1998) | Tarif uygulaması, 77 tarif | Issue #100 (P0). Çatallar yalnızca çeviri | GPL-3 ❌ |
| [Congg-Luann/Sony-Film_Simulation](https://github.com/Congg-Luann/Sony-Film_Simulation) | Ücretli "film simülasyonu", 6 eksenli renk derinliği iddiası | Kaynak kodu yok, iddialar doğrulanamaz | Kapalı ❌ |
| [poernahi/AstroILCE](https://github.com/poernahi/AstroILCE) | a6000 astro araçları (2021) | README boş, düşük değer | — |

### 4.2 Firmware tersine mühendislik ve test altyapısı

| Repo | Ne yapıyor | Bizim için | Lisans |
|---|---|---|---|
| [voxivoid/a6000-qemu](https://github.com/voxivoid/a6000-qemu) | Stok 3.21'i açan QEMU makinesi; web gövde arayüzü, USB sanal kablo (pmca-console bağlanıyor), NFC, Wi-Fi, HDMI, kök kabuk | Kurulum ve USB akışını kamerasız denemek; ISP Look adresleri (`mods/look`, `docs/A6000_ISP_REGISTER_MAP.md`) | GPL-2 (araç) |
| [nicolvus/a6000-fw-decomp](https://github.com/nicolvus/a6000-fw-decomp) | CFW: elektronik deklanşör, PP1–PP10, Film Sim; QEMU GUI koşum aracı; SWD kurtarma | Kapsam dışı ama gizli menü/özellik haritası (`FUNCIONES.md`) referans | MIT (yalnızca betikler) |
| [RafalB82/sony-a6000-re](https://github.com/RafalB82/sony-a6000-re) | Donanım, bölümler, Backup.bin (16 102 özellik, `tools/backup.py`), DFE, lens protokolü, SWD | Backup.bin ID'lerini çözmek için `backup.py`; "manuel lensle odak onayı imkânsız" kanıtı | MIT |
| [CliffVale/sony-a6000-firmware-research](https://github.com/CliffVale/sony-a6000-firmware-research) | `updatershell` ile salt okunur NAND dökümü (OK tuşu tuzağı), Android `/data` FAT16 kazıma | Cihaz oturumunda yedek alma (00 §4 adım 2) | MIT |
| [nathan-real/sony-a6000-open-gate](https://github.com/nathan-real/sony-a6000-open-gate) | RAM'de 3:2 video denemesi, kısmi başarı | Kapsam dışı | MIT |
| [dhihacker/a6000-firmware-platform](https://github.com/dhihacker/a6000-firmware-platform), [nzzlinh/...](https://github.com/nzzlinh/sony-a6000-firmware-research), [suxia2008/...](https://github.com/suxia2008/sony-a6000-fw-toolkit) | Ghidra/SQLite analiz platformu, CRC32 vaka çalışması, TPZL yeniden paketleme | Bizim `rea-works` hattına alternatif; suxia'nın "Invalid data" sonucu §2'de | MIT / karışık |
| [RuiFu7/a6500-raw-research](https://github.com/RuiFu7/a6500-raw-research) | a6500 RAW video araştırması, sonuç yok | Değer düşük | — |

### 4.3 Kurulum ve masaüstü yardımcıları

| Repo | Ne yapıyor | Bizim için |
|---|---|---|
| [kkkhs/sony-pmca-app-installer](https://github.com/kkkhs/sony-pmca-app-installer) (MIT) | Windows'ta 21 APK'lık katalogla tek tık kurulum | Dağıtım fikri: Super App için `pmca-source.yaml` (PMCA-RE Reloaded kaynak deposu, pmca-timelapse örneği) |
| [masterflai/pmca-re-reloaded](https://github.com/masterflai/pmca-re-reloaded) | `pmca-console sources add <repo>` ile repodan kurulum | Super App'i bir kaynak olarak yayımlamak |
| [skittleson/burst-superres](https://github.com/skittleson/burst-superres) (MIT) | Seri çekimden 2× süper çözünürlük (masaüstü/tarayıcı) | Super App'e "süper çözünürlük serisi" modu: 4–8 kare, pozlama kilitli, el titreşimi kaydırması → birleştirme laptopta |
| [dykomenko/camera-wifi-transfer](https://github.com/dykomenko/camera-wifi-transfer) (GPL-3), [DavidPisces/Relay](https://github.com/DavidPisces/Relay) | Sony'nin PTP/IP "Send to Computer" protokolüyle aktarım | Uygulama gerektirmeyen alternatif; rehberde anılabilir |
| [engelju/cam-switcher](https://github.com/engelju/cam-switcher) (MIT) | Cam Link + ffmpeg ile a6000 HDMI kayıt testi | Temiz HDMI (⚠8) testinde kullanılabilir |

---

## 5. Magic Lantern ekosisteminden alınacak fikirler (kod değil: hepsi GPL-2/3)

| Fikir | Örnek | Super App karşılığı |
|---|---|---|
| **Film rulosu deneyimi**: raftan film seç, kare sayacı (36), çekim sonrası önizleme yok, ruloyu "banyo et" | HNGSeries/mfilm (68 stok), Vedanttttt05/retro-film | Recipe modunda "Rulo" alt modu: tarif + kare sınırı + inceleme kapalı. Kolay, saf UI |
| **Kamera içi karanlık oda**: her çekimden sonra arka planda grain, halation, solma, vinyet, tarih damgası ile yeni JPEG | retro-film (`AFROLL/<FILM>/`), marcpauner Soup Engine, OpenFilm6K (telefon tarafında) | Katman 2 (02_tarifler_ve_renk.md). a6000 heap'i ve hızı PedroArthurr tanılamasıyla ölçülmeli |
| **Aynı C kodu kamera + PC simülatörü** | retro-film, marcpauner `labui` | Bizim FakeBackend + JVM testleri aynı yaklaşım; HUD ekranlarını PC'de PNG'ye çizen bir test eklenebilir |
| **Cropmarks / kendi bitmap çerçeveleri**, **anamorfik desqueeze önizleme** | simoneluconi/magiclantern-eosr | HUD çerçeve listesine karttan PNG yükleme; desqueeze yalnızca a6500'de canlı kareyle (P1-2) mümkün |
| Yaratıcı canlı efektler (ayna, kaleydoskop) | m-a-x-s-e-e-l-i-g/mirror-worlds, kaleido | Canlı kare (P1-2) ile önizleme + çekim sonrası işleme |
| ETTR, hareket algılamayla tetikleme, ses seviyesi göstergesi | ML ana özellikleri | ETTR: histogramla (iki gövdede ✅). Hareket tetikleme: canlı kare farkı (P1-2 sonrası) |
| Donanım test paketi (`hw_test`, 40 test) | peva3/magiclantern_70D | Super App içine "Cihaz testi" sayfası: pmca-info + README ⚠ listesini otomatik koşan tanılama |

---

## 6. Önerilen sonraki adım

1. P0 RAW-only korumasını şimdi yaz (kamera gerekmez, FakeBackend ile test edilir).
2. P1-2 (canlı kare HUD) ve P1-3 (doğrudan başlatma) için OM-Kamera'dan MIT kodu al, `app/NOTICE.md`'ye ekle.
3. Cihaz oturumu listesine (00 §5, app/README "Cihazda doğrulanacaklar") ekle:
   `CameraSequence` preview iki gövdede, a6500'de "tek kayıt / oturum", `setExtendedGammaTable` etkisi, RAW-only koruması.
4. P3-14 (ISP Look) için ayrı karar: Super App'e mi, ayrı isteğe bağlı APK'ya mı?
