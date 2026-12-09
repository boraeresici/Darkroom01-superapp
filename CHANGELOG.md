# Değişiklikler

Sürüm numarası tek kaynaktan gelir: kökteki `VERSION`. `app/AndroidManifest.xml` içindeki `versionName` buna eşit
olmalı (`app/build.sh` kontrol eder), `versionCode` her sürümde 1 artar. Biçim: MAJOR.MINOR.PATCH. Cihazda
doğrulanana kadar 0.x.

## 0.5.3 — 2026-12-09

HUD durum simgeleri, çalışan sekansta kare sayacı, uzaktan API'nin kamerasız kalanı. Kamerada denenmedi ⚠.

- **Sekans sayacı:** çalışırken büyük sayı artık adımı değil kareyi sayar. Bulb, interval, focus stack ve bracketing
  kare başına birden çok adım kullanır (bekleme, ölçüm, odak kaydırma…); 5 pozlamalık bulb'da 2. pozlama "3 / 9"
  yerine "2 / 5" görünür (`Sequencer.Framed`, `Sequencer.counter`)

Durum simgeleri (prd/10 D-9). Kamerada denenmedi ⚠.

- **HUD durum simgeleri:** sağ üstte, kendi basit vektör çizimimizle (Sony simgesi ya da bitmap yok): bulb sayacı
  (tutulan pozlamada geçen / ayarlı süre, dolan daire), odak (MF; AF arıyor / kilitli / başarısız), ısı uyarısı, kart
  (kalan kare, yazma işareti, kart yok / dolu), pil (%). Bilinmeyen değer gizli; acil durumlar kırmızı yanıp söner,
  kırmızı gece arayüzünde hepsi kırmızı tonlarında. DISP ve temiz HDMI simgeleri de gizler
- **Kurallar `core/StatusIcons`'ta** (saf Java): sıra, seviye (normal / iyi / uyarı / alarm), yanıp sönme, metin
  (iki dilde), kalan kare tahmini (`storage-fmt`'e göre kare başına bayt ⚠), bulb ayarlı süreyi 5 sn aşınca alarm.
  `BulbTimer` bulb adımında başlar, kare gelince ya da durdurulunca biter
- **Kaynaklar:** kart `Environment` + `StatFs` ile (`platform/CardStatus`, Android API 1) ⚠, yazma işareti bizim
  kart yazıcımızın kuyruğu (`CardWriter.busy`), pil mevcut pil yayınından, MF `focus-mode` parametresinden
  (`CameraBackend.readStatus`, yalnız menü açıkken ve sekans dışında okunur). AF durumu ve ısı için yeni Sony
  çağrısı eklenmedi ⚠: bu simgeler kaynak gelene kadar gizli
- README örnek ekranları: canlı görüntüde MF, kart, pil; "Sekans çalışırken" artık bulb sayacını gösteriyor
  (`app/tools/mkscreens.py`)
- Testler: `CoreTests` +4 (`testStatusIconsHiddenWhenUnknown`, `testStatusIconsOrderAndText`,
  `testStatusIconsUrgentRules`, `testStatusIconsHelpers`); `ModeTests` bulb testleri sayacı da kontrol ediyor

Uzaktan API'nin kamerasız kalanı (prd/10 §3, D-1). Şartname sürümü 1 kalır: eklemeler `caps` ile duyurulur, eski
okuyucu bilmediği alanı ve olayı atlar. Kameradaki sunucu ve olayların kamera tarafı hâlâ cihaz ister ⚠.

- **Küçük resim:** `GET /api/thumb?file=<DCF adı>` resmin küçük resmini JPEG bayt olarak verir (`image/jpeg`).
  `core/EmbeddedJpeg` RAW'ın (TIFF IFD zinciri, SubIFD) ya da JPEG'in Exif bölümündeki en küçük gömülü JPEG'i bulur.
  Geçersiz ad `400`, kartta olmayan resim ya da küçük resmi olmayan dosya `404`. `/api/screennail` ayrıldı, cihaz
  doğrulanana kadar `404` (D-6)
- **Profil uygulama:** `POST /api/recipe/apply` (`name=<profil>`) kayıtlı profili ayar paketi yükleme kurallarıyla
  yazar: yalnız farklı anahtarlar, `Flat.restoreOrder` sırası, `storage-fmt` asla. Cevap `/api/set` gibi
  written / unchanged / refused; gövdenin bildirmediği anahtar refused
- **Olaylar:** `GET /api/events?since=<seq>&wait=<ms>` uzun yoklama (NanoHTTPD'de SSE pratik değil). `prop`, `shot`,
  `contents_changed`, `roll`, `warn`; son 256 olay halkada (`core/RemoteEvents`), geride kalan istemciye
  `reset:true`. Bekleme en çok 25 sn, saat enjekte edilir (testler sanal zamanda)
- **Simülatör ve altın cevaplar:** sahte kamera küçük resmi test kartından okur, yazma ve çekimde olay üretir;
  simülatör uzun yoklama için iş parçacığı havuzuyla çalışır. `docs/specs/fixtures/api` altında 9 yeni altın cevap

## 0.5.2 — 2026-12-08

0.7'nin kamerasız çekirdeği. Kamerada görünen bir değişiklik yok: yeni sınıflar henüz hiçbir ekrana bağlı değil. Kameradaki HTTP sunucusu (NanoHTTPD), `BitmapRegionDecoder` ile banyo, ekranlar ve Wi-Fi cihaz
gerektirir ⚠.

- **Banyo çekirdeği (G4):** `core/Lut3D` (`.cube` alt kümesi, tetrahedral, güç 0–100), `core/Grain` (yalnız tam sayı,
  sabit tohum), `core/Develop` (`develop.*` ayarları, bant satırları, `_D` kopya adı), `core/DevelopGate`.
  Şartname `docs/specs/develop.md`; Python (`mkcard.py`), Java ve Remote (Rust) aynı pikseli verir
- **Uzaktan API çekirdeği (G7):** `core/RemoteApi` (system, pair, status, props, set, action, profiles, rolls,
  contents), `core/Pairing` (6 haneli kod, 5 dk, 5 hatada 60 sn kilit), `core/Json`. `set` yalnız ayar paketi beyaz
  listesini kabul eder, `storage-fmt` asla. Şartname `docs/specs/remote-api.md`
- **Simülatör:** `app/test/sim.sh` API'yi bilgisayarda sahte kamerayla sunar; `--fixtures` altın cevapları
  `docs/specs/fixtures/api` altına yazar, `run.sh` bunları kontrol eder

## 0.5.1 — 2026-12-08

- **Ad: Darkroom[01]** ("Darkroom zero-one"), slug / CLI `darkroom01`. Kamera menüsünde ve uygulama listesinde
  "Darkroom[01]", APK `darkroom01-<sürüm>.apk`. Paket `pmca.superapp` ve karttaki `DARKROOM/` klasörü aynı kaldı
  (güncelleme eskisinin üstüne kurulur, profiller ve rulolar korunur). Eşlik eden uygulama: Darkroom[01] Remote

0.6'nın kamerasız kısmı (prd/10 D-2…D-5). Rulo ekranları cihaz denemelerinden sonra.

- **EL Zone:** canlı yardımda "Renk haritası" seçimi (Kapalı / False color / EL Zone). EL Zone 18 % griye göre her durağa
  bir renk verir (−6…+3, 250 üstü kırmızı = patlama); sRGB ters eğrisiyle hesaplanır, kameranın ton eğrisi ⚠.
  `LiveAnalysis.elStop / elZone`, tercih `colorMap` (eski `falseColor` tercihi okunur)
- **Ayar paketleri:** Profiller sayfasında "+ Ayar paketi kaydet": tarif + EV, ISO, çekim modu, odak modu, uzun
  pozlama NR (`core/SettingsPack`, `packs.txt`). Yüklerken yalnız farklı olanlar `Flat.restoreOrder` sırasıyla yazılır;
  kalite (`storage-fmt`) hiçbir zaman pakete girmez. Paket satırındaki beyaz liste dışı anahtarlar atılır
- **Kart ızgarası:** Ekran → Izgara: Kapalı / Üçte bir / Kart (`DARKROOM/GRID.TXT`: `v`, `h`, `l`, `c` satırları,
  çerçeve oranı). Hatalı satırlar sayılıp atlanır, en fazla 64 öğe (`core/GridSpec`)
- **Kare işaretleri (çekirdek):** `core/FrameNotes`: KEEP / OK / NG, `DARKROOM/FRAMES.CSV` (son satır kazanır). Ekran
  rulo modu ile
- **Kart dosyası şemaları:** `docs/specs/`: `roll.md` (ROLL.TXT, ROLLS.CSV, rulonun kareleri), `frames.md`
  (FRAMES.CSV), `film-meta.md`, `content-item.schema.json`. Her şemanın sürümü var; eski okuyucuyu bozan değişiklik
  sürümü artırır. Darkroom[01] Remote ve başka araçlar bunları okur
- **Ortak test kartı:** `docs/specs/fixtures/card` + `expected.json` (`app/tools/mkcard.py`): biten, atılan ve açık
  rulo, klasör geçen rulo, JPEG+RAW / yalnız JPEG / yalnız RAW, rulosuz kareler, gömülü önizlemeli sentetik ARW.
  `CoreTests.testSpecFixture` (Java ROLLS.CSV satırını aynen yazar) ve `mkcard.py --check` (`darkroom_contact.py`
  aynı kareleri bulur) `test/run.sh` içinde
- Testler: `CoreTests` +5 (`testElZoneStops`, `testFrameNotes`, `testSettingsPackWhiteList`, `testGridSpec`,
  `testSpecFixture`), `ModeTests.testSettingsPackSaveAndLoad`

## 0.5.0 (2026-12-08, test build `dist/Darkroom-Superapp-0.5.0.apk`), kamerada denenmedi

Film rafı ve rulo modunun kameradan bağımsız altyapısı (ekranlar 0.6.0'da, cihaz denemelerinden sonra). Ekranda yeni
bir şey yok; diğer PMCA gövdeleri için hazırlık (aşağıda) bu sürümde.

- **Rulo çekirdeği:** `core/Roll`: kare sayma (sınırlı ruloda son kare / fazla kare, sınırsız rulo), push/pull ve
  gösterilen ISO, rulo no (`R0001`…), `DARKROOM/ROLL.TXT` satırı (film adında `;` `=` `%` güvenli) ve
  `DARKROOM/ROLLS.CSV` satırı (13 sütun, RFC 4180 tırnaklama)
- **Film bilgisi:** `core/FilmMeta`: raf (Negatif / Slayt / S-B / Anlık / Benim, başta Son kullanılanlar), kutu ISO,
  önerilen kare, banyo, etiketler; son kullanılanlar listesi (ekle, sınırla, silinen profili düşür). Başlangıç
  tariflerinin rafı ve kutu ISO'su tanımlı
- **Profil dosyası:** film bilgisi tarif sütununun sonunda `film.*` anahtarlarıyla (`;film.kind=neg;film.iso=400`).
  0.4.0 ve öncesi bu satırları aynen okur (bilmediği anahtarları atlar); ayrı TAB sütunu eski sürümde son tarif
  değerini bozardı. Tarifi güncellemek film bilgisini korur
- **Kart dizini mantığı:** `core/CardIndex`: kameranın medya dizini satırlarından (`rec_order`, DCF klasör/dosya no,
  JPEG/RAW var mı) yeni kareler, rulonun ilk/son dosyası, JPEG ↔ RAW eşleştirme. Kamera tarafı (AvindexStore okuma)
  0.6.0'da ⚠
- **Format uyarısı:** `core/FormatCheck`: yalnız RAW'da tarif ve kontak baskı uyarısı, a6000 RAW-only + uygulama
  deklanşörü riski, RAW+JPEG notu
- **Ölçüm iğnesi:** `core/MeterNeedle`: 1/3 EV → açı (±2 EV), sönümleme, yön çevirme (⚠ işaret cihazda), EV metni
- **Laptop: `app/tools/darkroom_contact.py`:** `ROLLS.CSV` + DCIM → rulo klasörü ve `contact.jpg` (çekilmeyen kareler
  boş), `--date-stamp` (yalnız kopyalarda), `--with-raw`, `--roll`, `--out`; DCIM klasör geçişini doğru sayar.
  `--selftest` `test/run.sh` içinde
- Testler: `CoreTests` 13 yeni test (`testRoll*`, `testFilmMeta*`, `testProfileStore*`, `testCardIndex*`,
  `testFormatCheck`, `testMeterNeedle`, `testStarterShelves`, `testRecentList`)

### Diğer PMCA gövdeleri için hazırlık

- **Sensör tablosu (BODIES F1):** `core/SensorTable`, PMCA'lı 28 gövdenin sensör genişliği (APS-C 23.5, FF 35.6–35.9,
  1" 13.2, 1/2.3" 6.17 mm), model adına tam eşleşme; bilinmeyen gövde APS-C'ye düşer. `Caps.sensorWidthMm` NPF piksel
  aralığında kullanılıyor (a6000/a6500 sonucu değişmedi). Cihaz bilgisi → "Sensör genişliği". Test:
  `CoreTests.testSensorTable`
- **Tek gövde listesi (F3):** `core/BodyList` (ad, model, sensör, durum). `SensorTable`, Hakkında sayfası (Bu gövde,
  Hedef gövdeler, Denenmedi alt sayfası, Çalışmaz) ve döküm buradan okur. `CoreTests.testBodyList`, `docs/BODIES.md`
  tablosu tam olarak aynı modelleri ve sensör genişliklerini içermiyorsa düşer (`test/run.sh` yolu `-Dbodies.md` ile verir)
- **Tuş ipuçları gövdeye göre (F2):** `KeyMap.has / withKey / liveHint`. C1, C2 ya da DISP olmayan gövdede menü
  etiketi ve canlı görüntü bildirimi o tuşu anmaz. ⚠ Ölçüt ScalarInput sabitinin varlığı; tuşsuz gövdede sabitin
  olmadığı henüz doğrulanmadı. `Strings.HINT_LIVE` kaldırıldı. Test: `testKeyMapFollowsBody`
- **Tanılama dökümüne "Porting" bölümü (F0):** BodyList görüşü, sensör ve piksel aralığı, ekran ölçüleri, etkin ekran
  (vizör testi), tüm ScalarInput tuşları kod ya da `absent` ile, BULB / pozlama modu / enstantane / vizör / kayıt
  biçimi parametreleri (`CapsFormat.paramsMatching`, testli)
- **Bilgi sayfaları kaydırılabilir (F3b):** `Menu.Page.browseAll`. Hakkında, Cihaz bilgisi ve denenmemiş gövdeler
  sayfasında imleç bilgi satırlarında da durur; ekranın altındaki satırlara (ör. Sensör genişliği) inilebilir. Önceden
  yalnız bilgi satırı olan uzun sayfaların alt kısmı görünmüyordu
- **Yerel ayardan bağımsız model eşleşmesi:** `BodyList.find` ve `BodyQuirks.isGen1` `toUpperCase(Locale.ROOT)` kullanır
  (Türkçe yerel ayarda "i" → "İ" sorunu); a5000 sensörü 23.2 mm
- **`docs/BODIES.md`:** gövde listesi, gövde başına test listesi, kurulum yolu kontrolü, gövdeye göre gizlenen
  özellikler ve küçük düzeltme planı (F0–F8). README'den bağlantılı

## 0.4.0 (2026-12-04, test build `dist/darkroom-0.4.0.apk`), kamerada denenmedi

Dal `feat/recipe-hw`. prd/07 (rakip APK incelemesi) G1–G3, G6 çekirdeği ve 05/06 listesindeki iki ucuz P2.

- **İki aşamalı tarif yazımı (07 G3):** önce stil anahtarları (`color-mode`, `picture-effect`, `pro-color-mode`), sonra
  geri kalanı; ardından geri okuma. Kameranın almadığı her değer `anahtar=istenen→gelen` olarak ekranda bildirilir
  (`core/RecipeWriter`). Yöntem JPEGCAM'den (lisanssız, kod alınmadı). FakeBackend'de "stil değişince ince ayarlar
  sıfırlanır" simülasyonu (testlerde açık)
- **WB kaydırma anahtar seti:** firmware'de iki set var (`light-balance-…/color-compensation-…` ve
  `white-balance-shift-lb/-cc/-mode`). Tarif sayfasında seçilebilir, saklanır; shift setinde G-M işareti ters ⚠
  (`core/WbShift`). Hangisinin kamera WB menüsüyle eşleştiği ilk kamera oturumunda karşılaştırılacak
- **Renk matrisi (07 G1):** `rgb-matrix-mode` + `rgb-matrix` (9 tamsayı, 1024 = 1.0, ±2048 ⚠ tahmin). Sayfa: aç/kapa,
  6 hazır ayar (kendi değerlerimiz), 9 hücre, satır toplamı ipucu. FakePreview matrisi gösterir (`core/RgbMatrix`)
- **Gelişmiş (donanım) (07 G2):** keskinlik kazancı, lens düzeltme seviyeleri (gölgelenme, renk sapması, distorsiyon),
  a6500'de Pro Color (yansıma ile). Yalnız gövdenin bildirdiği aralık/değerler; `true/false` Açık/Kapalı görünür
- **Holy Grail + ekran karartma:** Holy Grail açıkken ekran açık kalır (ekran çıkışı kapalıyken ölçüm durabilir ⚠),
  kullanıcıya nedeni bildirilir
- **ISO AUTO min. enstantane odağa göre:** 1 / (1.5 × odak), ±2 EV kaydırma (OM-Kamera `AutoIso.limit`, MIT); zum
  değişince yeniden yazılır, odak bilinmiyorsa dokunmaz, elle ayar bu modu kapatır
- **`lut_fit.py`:** `layer1Matrix` çıktısı: stil + kontrast + EV ve matrisin `rgb-matrix` metni (renk kaydırıcıları
  yerine, çift uygulamayı önlemek için)
- **Çekirdek, arayüzü sonra:** `core/GreyCardWb` (07 G6, kapalı döngü gri kart WB: K + G-M, kart patlamış/karanlık/
  gri değil kontrolleri) ve `core/Sntp` + `core/OffsetWallClock` (NTP saat ofseti, OM-Kamera MIT; kamera saatine
  asla yazmaz). Gri kartın canlı kare bağlantısı ve NTP'nin Wi-Fi/INTERNET katmanı (G7 ile) sonraki iş
- Testler: CoreTests 44, ModeTests 43, junit-uyum 90; `lut_fit` selftest

## 0.3.0 (2026-12-03, test build `dist/darkroom-0.3.0.apk`), kamerada denenmedi

- **a6000 odak kapısı:** `shiftFocusPosition` a6000'i donduruyor (OM-Kamera, webcontrol). `BodyQuirks` a6000'de
  gövde ne derse desin kapatır; `SonyBackend.shiftFocus` ikinci kez kontrol eder. Focus stack ve "Sonsuza odakla"
  a6000'de görünmez
- **RAW-only koruması:** a6000'de kalite yalnız RAW iken uygulama deklanşörlü her sekans önce sorar: RAW+JPEG'e geç
  (çıkışta geri döner) / yine de başlat / vazgeç
- **Tanınmayan tuş logu:** eşlenmemiş her tuş logcat'e ve Cihaz bilgisi sayfasına (gimbal / uzaktan kumanda eşlemesi için)
- Cihaz bilgisi: gövdenin ham focus-shift cevabı, `focus-drive-supported`, `max-focus-drive-speed`, `storage-fmt`
- **Holy Grail (Interval):** pmca-timelapse'in (MIT) `ExposureRamp` + `RampController` karar kodu ve 32 testi alındı
  (testler `org.junit` uyum katmanıyla değiştirilmeden koşuyor). Ölçüm `ProgramLineRangeOverListener.onEVRange`;
  her karede en fazla 1/3 adım: kararırken önce enstantane (aralığın yarısına kadar) sonra ISO, aydınlanırken tersi.
  Maks. ISO ayarı. FakeBackend'de sahte gün batımı. Lisans metni `app/licenses/`
- UAT: §12 (P0 korumaları, gimbal gözlemi), §13 (Holy Grail), U-5.2.x a6500'e daraltıldı
- **Interval eklentileri (pmca-timelapse, MIT, 67 test):** başlangıç saati (kamera RTC'si, `TimeUtil`; geçtiyse ertesi
  gün), uzun pozlama NR koruması (koşu boyunca kapatır ve geri açar, ya da aralığı yükseltir), kartta
  `DARKROOM/LOG.CSV` çekim günlüğü (pmca-timelapse biçimi; yalnız kareler arasında, her seferinde aç-yaz-kapat)
- **Tanılama dökümü:** Cihaz bilgisi → "Tanılama dökümü kaydet" → `DARKROOM/CAPS-<MODEL>.TXT`: bizim görüşümüz
  (Caps, tuşlar, saat, a6000 kapıları) + yalnız okuyan Sony API taraması (getter'lar, flatten, sınıf/metot/sabit
  listeleri; pmca-timelapse CapsDump, MIT). Her çağrının adı çağrıdan önce karta yazılır
- **Ad: Darkroom Super App** (uygulama listesi; menü başlığında "Darkroom"). Paket `pmca.superapp` aynı kaldı,
  kurulu sürümün üstüne yazılır. README: örnek ekranlar (`docs/img/*.svg`, `app/tools/mkscreens.py`), Mermaid menü
  akışı, özellik tablosu
- **Canlı kare: zebra / focus peaking / false color** (dal `feat/live-assist`, OM-Kamera MIT): `CameraSequence`
  önizleme dizisinden JPEG kare, ayrı thread'de yarı boyutta çözülür, HUD'a şeffaf maske. Ekran sayfası: Zebra
  %70–100, peaking Az/Orta/Çok + 4 renk, false color. Menüde, sekansta, deklanşöre basınca ve HUD gizliyken durur
  (önizleme dizisi kapatılır); gövde kare vermezse 3 denemede vazgeçer ve bildirir. a6500'de denenmedi ⚠. UAT §16
- **İki dil:** varsayılan İngilizce, Ekran (HUD) → Language / Dil ile Türkçe. Metinler kullanıldıkları yerde iki dilli
  (`core/Lang.t("en", "tr")`); dil değişince menü baştan kurulur, seçim saklanır. Log, CSV ve tanılama dökümü İngilizce
- **Hakkında (About) sayfası:** sürüm, hedef gövdeler (a6000, a6500), denenmemiş (a6300, a5100, a5000) ve çalışmayan
  gövdeler (a6100/a6400/a6600/a6700: PlayMemories Camera Apps yok), uyarı, atıflar
- **Test kurulumu:** `./build.sh dist` APK'yı `dist/darkroom-<sürüm>.apk` + `SHA256SUMS` olarak repoya koyar. README:
  uyumluluk tablosu, kurulum adımları, kamera test durumu tablosu (CAUTION notundan bağlantılı)
- **Lisans ve sorumluluk reddi:** kökte MIT `LICENSE`. README: "Development status" (geliştirme sürüyor, test
  build'leri kararlı sürüm değil) ve "Disclaimer" (garanti ve sorumluluk yok, yazarlar da henüz kendi kameralarında
  denemedi, kurulum Sony desteği dışında, Sony ile ilişki yok); CAUTION notu buna bağlanır
- **Derleme:** `ScalarCompat` uygulama kaynağına alındı (`app/src/pmca/compat/`); dışarıdan yalnız Sony stub jar
  gerekir, yolu `SONY_SDK` ya da git dışındaki `app/local.sdk`. Sürüm 0.3.0, versionCode 3

## 0.2.0 (2026-12-02), kamerada denenmedi

- **ISO AUTO min. enstantane** (Recipe/profil alanı, `auto-shutter-low-limit`; BetterManual tablosu, 8" değeri düzeltildi)
- **Ekranı karart:** Interval, Focus stack ve Bulb sırasında; tuşla 5 sn uyanma, pil yüzdesi, çökmede ekranı açma
- **Astro:** 500 / NPF kuralı, elle odak ve diyafram, sonsuza odakla, Bulb ve Interval'a aktarma
- **Su terazisi** (yalnızca a6500, `OrientationRollListener` ScalarCompat üzerinden)
- **Temiz HDMI çıkışı:** tüm ekranlar ya da ⚠ sadece HDMI, kablo takılınca otomatik
- **Tarif genişletmeleri:** pozlama telafisi, 6 kanal renk derinliği, Picture Effect alt ayarları
- `tools/lut_fit.py`: LUT → tarif ayarları (yalnızca laptop). Instax/film tarifleri ayrı oturumda sürüyor (DEVAM_PROMPT C2)
- Cihaz bilgisi sayfasında uygulama sürümü
- UAT senaryoları: `04_uat_senaryolari.md`

## 0.1.0 (2026-12-02), kamerada denenmedi

- İskelet: CameraBackend (SonyBackend / FakeBackend), tuş haritası, menü, HUD
- Recipe ve Profiller, SessionGuard (açılışta snapshot, çıkışta geri yükleme, çökme kurtarma)
- Sekans motoru: Interval (a6000 yazılım, a6500 dahili), Focus stack, Bracket, Bulb
- Derleme hattı: javac → apicheck (API 10) → d8 → aapt → zipalign → apksigner v1
