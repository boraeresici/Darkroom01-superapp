# Darkroom[01] SuperApp (a6000 + a6500, tek APK)

Mimari ve kararlar: `../prd/00_on_kontrol.md` §3 (yerel). Atıflar: `NOTICE.md`.

## Derleme ve test

```sh
./build.sh          # javac → apicheck → d8 --min-api 10 → aapt → zipalign → apksigner v1 → doğrulama
./build.sh test     # önce JVM testleri (test/run.sh), sonra derleme
test/run.sh         # sadece testler
```

Çıktı: `build/superapp.apk` ve sürümlü kopyası `build/superapp-<VERSION>.apk`. Her derlemenin sonunda `tools/verify.sh` boyutu, minSdk=10'u, yalnızca v1 imzayı
ve APK'da `com.sony.*` olmadığını kontrol eder.

`tools/apicheck.py`: elimizde API 10 android.jar'ı yok. Bu araç derlenen her sınıfın çağırdığı
android/java API'lerini SDK'daki `api-versions.xml` ile karşılaştırır ve API 10'dan yeni olan her şeyde
derlemeyi durdurur.

İmza anahtarı: `keys/superapp.keystore` (ilk derlemede üretilir, parola `superapp`). PMCA sertifika
zincirine bakmaz, ama **aynı anahtarla** imzalanmayan bir güncelleme kurulu sürümün üstüne yazılmaz.
Bu dosyayı saklayın.

## Klasörler

| Klasör | İçerik |
|---|---|
| `src/pmca/superapp/camera/` | `CameraBackend` arayüzü, `SonyBackend` (CameraEx), `FakeBackend` (telefon/emülatör), `Caps`, `CameraMath` |
| `src/pmca/superapp/core/` | `Recipe`, `ProfileStore`, `SessionGuard` (açılışta snapshot, çıkışta geri yükleme, çökme kurtarma), `Sequencer` |
| `src/pmca/superapp/ui/` | `KeyMap` (ScalarInput tuşlarının çalışma anında okunması ve klavye eşlemesi), `Navigator`, `Menu`, `MenuView`, `HudView`, `FakePreviewView` |
| `src/pmca/superapp/modes/` | Recipe (+ pozlama telafisi, renk derinliği, efekt alt ayarları), Profiller, Interval, Focus stack, Bracket, Bulb, Temiz HDMI sayfası |
| `src/pmca/superapp/platform/` | Sony çalışma ortamı tespiti (sınıf varlığıyla, `Build.MODEL` değil), launcher yayınları, çıkış, `DisplayControl` (`SonyDisplay` / `FakeDisplay`) |
| `tools/lut_fit.py` | LUT (.cube / HaldCLUT) → tarif ayarları. Sadece laptop; LUT dosyaları APK'ya girmez |
| `src/pmca/compat/` | `ScalarCompat` (a6500'e özgü çağrılar, reflection). Sony stub jar repoda değil: yolu `SONY_SDK` ya da `local.sdk` |
| `test/` | JVM testleri (`CoreTests`, `ModeTests`) |

## Çalışma kuralları (kodda uygulanıyor)

- **Kalıcılık:** açılışta `flatten()` alınır. Çıkışta yalnızca **bizim yazdığımız anahtarlar** eski
  değerine döner (kullanıcının kamerada değiştirdiği ISO gibi değerlere dokunulmaz). Recipe sayfasında
  "Çıkışta ayarlar: Kalıcı bırak" seçilirse geri yükleme yapılmaz. Uygulama çökerse ya da pil
  çıkarılırsa bir sonraki açılışta yedek dosyasından geri yüklenir.
- **Tuşlar:** `ScalarInput.ISV_*` değerleri adlarıyla reflection üzerinden okunur. ISO a6000'de 603,
  a6500'de 681. `divergent_constants.txt` içindeki diğer sabitler de aynı yolla (`ScalarCompat.staticInt`) okunur.
- **Deklanşör:** boştayken `startDirectShutter` açıktır, yani kameranın kendi deklanşörü çalışır.
  Sekans sırasında kapatılır ve resim önizleme süresi 0 yapılır.
- **Hata modeli:** her sekans adımında hata olursa 2 kez yeniden denenir. Adımlarda zaman aşımı
  vardır, çekimden önce `getInhibitionInfo()` kontrol edilir.

## Laptop'ta test (FakeBackend)

Scalar sınıfları yoksa uygulama otomatik olarak FakeBackend ile açılır. Bu modda sahte önizleme
recipe değişikliklerini kabaca gösterir.

```sh
adb install --bypass-low-target-sdk-block -r build/superapp.apk   # Android 14+: targetSdk 10 için gerekli
adb shell am start -n pmca.superapp/.SuperActivity                  # a6000 gibi
adb shell am start -n pmca.superapp/.SuperActivity --ez fake6500 true   # a6500 gibi (dahili interval)
adb logcat -s SuperApp FakeCam
```

| Klavye | Kamera tuşu | | Klavye | Kamera tuşu |
|---|---|---|---|---|
| ok tuşları | yön tuşları | | `[` `]` | kontrol tekerleği |
| Enter | orta tuş | | `,` `.` | üst kadran |
| Esc / Backspace / M | MENU (geri) | | Space | deklanşör (tam) |
| `1` `2` | C1 (ızgara) / C2 (çerçeve) | | `D` | DISP (HUD) |
| `F` | Fn | | `Q` | çıkış |
| `H` | HDMI tak/çıkar (sadece FakeBackend) | | `S` | deklanşör yarım bas |
| `9` `0` | eğimi ±1° değiştir (su terazisi, sadece `fake6500`) | | | |

Emülatör için sistem imajı gerekir (bu makinede şu an yok): Android Studio → Device Manager →
API 37 imajını indirin.

## Temiz HDMI çıkışı

Kök menü → "Temiz HDMI çıkışı". İki yöntem:

- **Tüm ekranlar** (varsayılan, PMCA-HDMICam yöntemi): HUD, menü ve bildirimler gizlenir, canlı görüntünün
  üstüne hiçbir şey çizilmez. MENU, orta tuş ya da Sil çıkar; diğer tuşlar yutulur. Otomatik kapanma kapatılır.
- **Sadece HDMI** ⚠: `DisplayManager.setOSDOutput(HDMI, OFF)` ile yalnızca HDMI'daki OSD kapatılır, gövde ekranı
  menüyle kullanılabilir. Çağrı başarısız olursa "Tüm ekranlar"a düşer.

"HDMI takılınca otomatik" açıksa kablo takıldığında başlar, çıkarıldığında biter.

## Tarif genişletmeleri ve LUT analizi

Recipe sayfası artık pozlama telafisini (EV), 6 kanal renk derinliğini ve Picture Effect alt ayarlarını da
yazar. Seçenekler yalnızca gövdenin `*-values` / min-max ile bildirdiği kadarıyla gösterilir (`Recipes.sanitize`).

```sh
python3 tools/lut_fit.py film.cube        # ölçüm + katman 1 (Sony adımları) + katman 2 (96 nokta eğri, 3x3 matris)
python3 tools/lut_fit.py --selftest       # test/run.sh de çalıştırır
```

Çıktıdaki `layer1."color-mode"` önerilen Creative Style tabanı (mono LUT → `mono`). `outsideLayer1`, katman 1'in
yapamadığı etkileri listeler: split tone, siyahın kalkması, beyazın bastırılması. Film LUT ölçümleri
`tools/lut_results/` altında (yalnızca sayılar; LUT dosyaları repoda yok, 02 §6).

`SCALE_*` katsayıları tahmindir ⚠: gövdede her ayarı ±1 yapıp renk kartı çekerek kalibre edilmeli (02 §5 adım 4).

## Kullanıcı şikayetlerinden eklenenler (03 §4.1–4.4)

- **ISO AUTO min. enstantane** (Recipe sayfası): `auto-shutter-low-limit`. Değer tablosu BetterManual'dan;
  menüde "1/250" gibi görünür. Recipe/profil alanıdır, çıkışta geri yüklenir.
- **Ekranı karart** (Interval, Focus stack, Bulb sayfaları): sekans başladıktan 5 sn sonra LCD/vizör kapanır
  (`switchDisplayOutputTo(NONE)`). Bir tuş ekranı 5 sn açar ve pil yüzdesini gösterir; o tuş sekansı durdurmaz.
  Sekans bitince, durunca ya da `onPause`'da ekran açılır. Uygulama çökerse yakalanmamış hata işleyicisi, bir sonraki
  açılışta da `DEVICE_ID_NONE` kontrolü ekranı açar. HDMI bağlıyken karartma yapılmaz.
- **Astro** (kök menü): 500 ve NPF kuralı (odak lensten ya da elle, diyafram lensten ya da elle, piksel aralığı en
  geniş resim boyutundan), "Sonsuza odakla" (MF + `shiftFocusPosition` uzak uca), "Bulb'a aktar", "Interval'a aktar"
  (enstantaneyi ve aralığı ayarlar).
- **Su terazisi** (Ekran sayfası, yalnızca a6500): `DisplayManager.setOrientationRollListener` `ScalarCompat` ile;
  HUD'da yatay çizgi, ±1° içinde yeşil. a6000'de seçenek görünmez.

## Kameraya kurulum

a6000: `pmca-console install -f build/superapp.apk`. a6500: `prd/00_on_kontrol.md` §4.

## ⚠ Cihazda doğrulanacaklar

1. **Bulb:** BULB'da `burstableTakePicture()` deklanşörü tutuyor, `cancelTakePicture()` bırakıyor mu?
   (`startDirectShutter` bulb **değil**; bkz. `prd/00_on_kontrol.md` §1.)
2. **a6500 dahili interval:** `setIntervalRecTime` + `setIntervalRecMode(true)` + `startIntervalRec` sırası
   ve `IntervalRecListener` callback'i.
3. **`adjustShutterSpeed(+n)`** enstantaneyi uzatıyor mu? (Enstantane bracket'te işaret buna bağlı.)
4. **`getInhibitionInfo()`** boştayken 0 mı dönüyor?
5. **WB kaydırma:** `light-balance`/`color-compensation` anahtarları beyaz dengesi menüsündeki A-B/G-M
   değerleriyle aynı mı? Yoksa `white-balance-shift-lb/cc` (+ `white-balance-shift-mode`) mı gerekiyor?
6. **Font:** gövdenin fontunda Türkçe karakterler (ş, ğ, ı) ve ▲▼◀▶● simgeleri görünüyor mu? (Türkçe arayüzde; varsayılan İngilizce. `core/Lang`, `ui/Strings.java`)
7. **Toplu `setParameters`:** gövde bir anahtarı reddederse ne oluyor? Kod bu durumda tek tek yazmayı deniyor.
8. **Sadece HDMI temiz çıkış:** `setOSDOutput(DEVICE_ID_HDMI, OSD_OUTPUT_OFF)` iki gövdede de çalışıyor mu,
   çıkışta OSD geri geliyor mu?
9. **Tarif ekleri:** `color-depth-*`, `pe-*` alt anahtarları ve `exposure-compensation` gövdede gerçekten
   yazılıyor ve JPEG'e yansıyor mu? (02 §5 adım 4)
10. **lut_fit kalibrasyonu:** `SCALE_*` ve Creative Style taban tablosu (`STYLES`) katsayıları. WB işaret yönü:
    G-M + yeşil mi macenta mı? (lut_fit + = yeşil varsayıyor, FakePreviewView + = macenta.) Film tarifleri
    (02 §6) bu kalibrasyona göre güncellenecek (UAT U-8.5–8.7).
11. **ISO AUTO min. enstantane:** BetterManual tablosundaki ham değerler gövdede menüdeki değerle eşleşiyor mu,
    P ve A modunda etkili mi, uygulamadan çıkınca geri yükleniyor mu? (`getSupportedIsoAutoMinShutterSpeedModes` NoSuchMethod notu.)
12. **Ekranı karart:** `switchDisplayOutputTo(NONE)` LCD ve vizörde paneli kapatıyor mu, `PANEL`/`FINDER` ile geri
    geliyor mu, göz sensörü sonra normal çalışıyor mu? Kapalıyken tuş olayları uygulamaya geliyor mu?
13. **Odak uzaklığı birimi:** `FocalLengthChangeListener` ve `LensInfo.FocalLength` ham değeri mm mi? (16-50 kit lensle
    Cihaz bilgisi → "Odak uzaklığı (ham)"; `CameraMath.focalMm`.) Zoom yapılmadan dinleyici değer veriyor mu?
14. **Diyafram:** `getAperture()` ×100 mü (f/3.5 → 350)?
15. **Sonsuza odakla:** `shiftFocusPosition(+)` uzak yöne mi gidiyor, lens sonunda `false` dönüyor mu, süre makul mü?
16. **Su terazisi (a6500):** roll değerinin birimi ve işareti (`HudView.ROLL_UNITS_PER_DEGREE`), güncelleme sıklığı.
17. **Canlı kare (zebra / peaking / false color):** `CameraSequence.startPreviewSequence` JPEG kare veriyor mu
    (a6000 üç kaynakta evet, a6500 bilinmiyor)? Önizleme dizisi açıkken gövdenin kendi deklanşörü çalışıyor mu
    (uygulama S1'de durduruyor)? Maske hizası, kare süresi, `LiveAnalysis.PEAK_THRESHOLD` eşikleri. (UAT §16)
18. **Durum simgeleri (`core/StatusIcons`, `HudView.drawIcons`):** kart durumu `Environment.getExternalStorageState()` ve
    `StatFs` ile (`platform/CardStatus`): kart çıkarılınca / kilitliyken ne dönüyor, kalan kare tahmini
    (`StatusIcons.BYTES_*`) gövdenin sayısına yakın mı? AF arıyor / kilitli / başarısız için
    `CameraEx.AutoFocusDoneListener`, ısı uyarısı için `didep.Temperature` stub'da var ama henüz çağrılmıyor:
    bu simgeler kaynak gelene kadar gizli.
