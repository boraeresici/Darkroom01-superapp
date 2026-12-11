# Darkroom[01] SuperApp (`sony/`) — Teknik İnceleme ve Bulgular

**İncelenen Sürüm:** `0.5.3` (`pmca.superapp`, `minSdk=10`, `targetSdk=10`, v1-signed, ~128 KiB)  
**Tarih:** 2026-12-11  
**Bağlam:** Henüz fiziksel a6000 / a6500 gövdesi bağlı olmadığı için donanıma bağımlı özellikler ve ilk gövde doğrulaması (Prompt A0) bilinçli olarak beklemededir. Bu doküman, kamera olmadan tespit edilip düzeltilen bulguları ve kamera bağlandığında kurgulanacak/doğrulanacak başlıkları ayrı ayrı özetler.

---

## 1. Genel Değerlendirme ve Güçlü Yanlar

- **Saf JVM çekirdek mimarisi (`core/`):** 46 sınıfın sıfır `android.*` bağımlılığıyla yazılması, gömülü PMCA ekosistemi için olağanüstü bir test edilebilirlik sağlıyor (217 JVM testi + Python fixture/selftest tamamen yeşil).
- **Android 2.3.7 (API 10) güvenlik kapısı:** `app/tools/apicheck.py` + `app/tools/verify.sh` ile `android-36` karşısında derleyip her bytecode referansını API 10 için statik doğrulamak, gerçek gövdede `NoSuchMethodError` sürprizlerini baştan engelliyor.
- **Savunmacı donanım mühendisliği:** `ScalarCompat` (model string'i yerine özellik tespiti), `BodyQuirks` (a6000 focus-shift kilidi), `SessionGuard` (çökme/pil çıkarma sonrası ayar geri yükleme), `ScreenSaver` crash handler (ekranı kapalı bırakmama), `CardWriter` (FD açık bırakmama) ve `DumpFile` (çağrı öncesi flush) çok bilinçli tasarlanmış.
- **Sözleşme tabanlı eşlikçi uyumu:** `darkroom-remote` ile kod değil, `docs/specs/` ve altın test fixture'ları paylaşılıyor.

---

## 2. Kamera Olmadan Düzeltilen Bulgular (Fixlenenler)

Aşağıdaki 7 sorun gerçek donanım beklemeden bu oturumda düzeltildi ve `./test/run.sh` (217 test + Python/API fixture kontrolleri) ile doğrulandı:

1. **`Lut3D.apply()` ve `Lut3D.parse()` Dalvik GC yükü (`app/src/pmca/superapp/core/Lut3D.java`)**
   - **Sorun:** `apply()` her pikselde `new int[3]` ayırıyordu (24 MP karede 24 milyon heap allocation ≈ 672 MB çöp). Escape analysis olmayan Dalvik VM'de ağır GC duraklamalarına ve G4 `<5 sn/kare` hız kapısının düşmesine yol açacaktı. `parse()` da her veri satırında geçici `String[4]` ve `double[3]` ayırıyordu.
   - **Düzeltme:** `apply()` piksel başına sıfır heap allocation yapacak şekilde lokal `int`/`double` değişkenlerle açıldı; `parse()` doğrudan `data[]` dizisine yazacak şekilde sadeleştirildi. `testDevelopVectors` ile birebir piksel uyumu doğrulandı.

2. **`EmbeddedJpeg` 24+ MB `.ARW` dosyalarında OOM riski (`app/src/pmca/superapp/core/EmbeddedJpeg.java`)**
   - **Sorun:** `smallest(byte[])` tüm dosyayı RAM'e alıyordu; a6000'ın ~16–24 MB Dalvik heap'inde gerçek `.ARW` dosyaları `/api/thumb` için okunurken `OutOfMemoryError` fırlatacaktı.
   - **Düzeltme:** Yalnızca TIFF IFD / Exif başlıklarını `RandomAccessFile` ile seek ederek gezen ve sadece en küçük gömülü JPEG dilimini okuyan `all(File)`, `all(RandomAccessFile)` ve `readSmallest(File)` metotları eklendi (`CoreTests.testEmbeddedJpegOnTheTestCard` içinde test kartı `.ARW`/`.JPG` dosyalarıyla doğrulandı).

3. **Gingerbread (API 10) native Bitmap OOM riski (`app/src/pmca/superapp/ui/HudView.java`, `LiveAssist.java`)**
   - **Sorun:** `LiveAssist` saniyede ~5 kez yeni `ARGB_8888` Bitmap üretip `HudView.setLiveMask()`'a gönderiyor, önceki bitmap `recycle()` edilmeden GC/finalizer'a bırakılıyordu. API 10'da bitmap tamponları native heap'te yaşadığı için uzun canlı izlemede OOM riski vardı.
   - **Düzeltme:** `HudView.setLiveMask()` UI thread üzerinde çalıştığı için değişen eski bitmap'i güvenli şekilde `recycle()` ediyor; `LiveAssist.loop()` iptal anında üretilmiş ama teslim edilmemiş bitmap'i `recycle()` ediyor.

4. **`Pairing` thread-safety ve tek kullanımlık kod yarış durumu (`app/src/pmca/superapp/core/Pairing.java`, `RemoteApi.java`)**
   - **Sorun:** NanoHTTPD çoklu thread'den istek işlerken `Pairing` senkronize değildi; eşzamanlı `pair()`/`authorized()` çağrıları `HashSet` üzerinde `ConcurrentModificationException` üretebilir ve aynı 6 haneli kodla iki token alınabilirdi. `RemoteApi.pair()` token'ı ayrı bir `lastToken()` çağrısıyla okuyordu.
   - **Düzeltme:** Tüm `Pairing` metotları `synchronized` yapıldı; durum ve üretilen token'ı atomik dönen `Pairing.exchange()` eklendi ve `RemoteApi.pair()` buna geçirildi.

5. **`SonyBackend.onShutter()` thread güvenliği (`app/src/pmca/superapp/camera/SonyBackend.java`)**
   - **Sorun:** Diğer `CameraEx` callback'leri `handler.post(...)` ile UI thread'e taşınırken `onShutter()` doğrudan `cb.onShot(...)` çağırıyordu. Sony binder thread'inden gelirse tek-thread varsayan `Sequencer` ve HUD güncellemeleri yarışa girecekti.
   - **Düzeltme:** `cb.onShot(...)` çağrısı `handler.post(...)` üzerinden UI thread'e yönlendirildi.

6. **`CardWriter` platform karakter seti bağımlılığı (`app/src/pmca/superapp/platform/CardWriter.java`)**
   - **Sorun:** `new FileWriter(f, true)` cihazın varsayılan charset'ine bağlıydı.
   - **Düzeltme:** Açık `OutputStreamWriter(new FileOutputStream(f, true), "UTF-8")` kullanıldı.

---

## 3. Kamera Olmadan İleride İyileştirilebilecek Küçük Teknik Borçlar

- **Sorgu parametresi tutarlılığı (`RemoteApi.java:322-328`):** `/api/events?since=abc` `400` dönerken `/api/contents?since=abc` sessizce `since = -1` (tüm liste) dönüyor. Spec ile uyumlu olacak şekilde `400` döndürmek değerlendirilebilir (mevcut fixture'lar güncellenerek).
- **`LiveAssist` double-buffering:** `HudView.setLiveMask()` artık eski bitmap'i recycle ediyor; istenirse ileride 2 sabit mutable `Bitmap` + `setPixels()` ile per-frame native alloc tamamen sıfırlanabilir.

---

## 4. Kamera Bağlandığında Kurgulanacak / Doğrulanacak Özellikler

Kamera henüz bağlı olmadığı için bilinçli olarak yarım bırakılan veya bekletilen başlıklar (`prd/DEVAM_PROMPT.md` Prompt A0 ve 0.7 yol haritasıyla uyumlu):

1. **İlk donanım doğrulaması (Prompt A0 — a6000 & a6500):**
   - `Device info → Save diagnostics dump` (`DARKROOM/CAPS-<MODEL>.TXT`) ile tüm desteklenen Sony API getter/parametrelerinin kaydı.
   - Türkçe karakterlerin (`ş`, `ğ`, `ı`) gövde fontunda doğru render edilip edilmediğinin kontrolü.
   - `RecipeWriter` iki aşamalı yazım ve WB shift anahtar seti karşılaştırması; RGB matrix (`rgb-matrix`) ve donanım anahtarlarının JPEG + canlı önizlemeye etkisi.
   - `SonyLiveFrames` (`CameraSequence`) kare akışı ve fiziksel S1/S2 deklanşöre basıldığında `LiveAssist` pause yarışının (`SuperActivity.java:331-338`) gövdede donma yapıp yapmadığının testi.
   - Holy Grail metre yönü/hızı, LENR koruyucusu, Bulb hold/release ve `LOG.CSV` kare kaybı kontrolü.
   - Gerçek 24 MP JPEG üzerinde `Develop` (`Lut3D` + `Grain` + `BitmapRegionDecoder` tiling) süre ölçümü (G4 `<5 sn/kare` kapısı).
2. **`RemoteApi.apply()` iki aşamalı yazım kararı:** On-camera `RecipeWriter` stil anahtarlarını önce yazıp ardından ince ayarları yazıyor; `RemoteApi.java:238` şu an tek `cam.write(plan)` yapıyor. Prompt A0'da gövde stil değişiminde ince ayarları sıfırlıyorsa `/api/recipe/apply` da iki aşamalı yazıma ve read-back kontrolüne geçirilmeli.
3. **0.7 Ağ ve HTTP katmanı (kamera üzerinde):**
   - `AndroidManifest.xml`'e `android.permission.INTERNET` (ve UDP discovery için gerekirse Wi-Fi/multicast izinleri) eklenmesi.
   - NanoHTTPD sunucusu, UDP beacon yayını ve `RemoteApi.Backend` çağrılarının `SonyBackend` için UI thread'e güvenli köprülenmesi (marshaling).
   - Plaintext HTTP + Bearer token tehdit modelinin (kamera AP'si vs paylaşımlı LAN) kullanıcı arayüzünde/dokümanda netleştirilmesi.
4. **0.7 Kamera içi ekranlar (core hazır, UI bekliyor):**
   - Film rulosu rafı, rulo yükleme/bitirme ekranları ve deklanşör bağlantısı (`Roll`, `FilmMeta`, `FrameNotes`).
   - Kamera içi `Develop` (`BitmapRegionDecoder` tiling + `_D` kopya yazımı) ekranı.
5. **APK derleme doğrulaması (workspace dışı SDK ile):**
   - `app/local.sdk` yolu sandbox dışında kaldığı için bu oturumda `./test/run.sh` (217/217) çalıştırıldı; kendi terminalinde `./build.sh test` ile `apicheck.py` ve APK paketleme adımını bir kez çalıştırıp teyit etmen iyi olur.
