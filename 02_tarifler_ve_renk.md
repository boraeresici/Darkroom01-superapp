# Tarifler ve Renk: Durum ve Plan (2026-12-02)

Bu belge tarif (recipe) motorunun nasıl geliştirileceğini anlatıyor. Instax gibi film görünümleri, bu görünümler için
hangi referans kaynakların kullanılabileceği ve APK'nın renge hangi katmanlardan müdahale edebileceği burada.
Devam etmek için: [DEVAM_PROMPT.md](DEVAM_PROMPT.md), Prompt C.

## 1. Şu anki durum

- Model: [app/src/pmca/superapp/core/Recipe.java](app/src/pmca/superapp/core/Recipe.java). Alanlar: Creative Style,
  kontrast, doygunluk, keskinlik, WB, renk sıcaklığı, WB A-B/G-M, Picture Effect, DRO modu ve seviyesi.
  Anahtar adları `Camera.Parameters`'ın kullandığı adlarla (wire key) aynı.
- Başlangıç tarifleri: [core/Recipes.java](app/src/pmca/superapp/core/Recipes.java) `starters()`. Bunlar kendi
  yorumumuz, kamerada ince ayar bekliyor.
  `sanitize()` gövdenin desteklemediği değerleri atıyor ya da sınıra çekiyor.
- Eksik alanlar: pozlama telafisi, Picture Effect alt ayarları, renk bazlı doygunluk (color depth), RGB matrisi.

## 2. Renge müdahale katmanları

| # | Katman | Ne sağlar | Risk | Durum |
|---|---|---|---|---|
| 1 | `Camera.Parameters` (menüdeki ve gizli anahtarlar) | Creative Style, kaydırıcılar, WB, pozlama telafisi, efekt alt ayarları, **renk bazlı doygunluk** | Düşük. Kamera menüsünden yapılabilen türden ayarlar, kalıcı, her modda çalışır | **Sıradaki iş** |
| 1b | `rgb-matrix` / `rgb-matrix-mode` / `rgb-matrix-supported` | API üzerinden 3×3 renk matrisi (?) | Düşük-orta. Biçimi ve etkisi bilinmiyor | ⚠ Cihazda okunacak (Recipe Lab `rgb-matrix-mode`'u hep `false` yazıyor) |
| 2 | Görüntü işlemcisi (ISP) SRAM: 96 noktalı ton eğrisi + 3×3 renk matrisi, `/dev/mem` ve root shell ile | Bir film LUT'unun büyük kısmı (ton + global renk) | Yüksek. Kameranın kodu bellekte yamanır (`bx lr`), adresler modele/firmware'e özel. Sadece RAM'de, kapatıp açınca sıfırlanır | ⚠ a6500 1.06 satırı var ama doğrulanmamış. Açık onay gerekir |
| 3 | Çekim sonrası JPEG'e tam 3D LUT + çerçeve/gren (NDK, şerit şerit) | Birebir LUT, **Instax çerçevesi**, gren | Düşük ama yavaş (kare başına birkaç saniye). Sadece uygulama açıkken çalışır, canlı önizlemede görünmez | Sonraya ("Instax modu") |

Katman 1 için anahtarlar (`rea-datas/maps/pkeys_*.tsv`, iki gövdede de var):
- `color-depth-{red,green,blue,cyan,magenta,yellow}`, sınırları `min-/max-color-depth-*`, `color-depth-type-values`
- `pe-toy-camera-effect`, `pe-toy-camera-tuning`, `pe-soft-high-key-effect`, `pe-soft-focus-effect-level`,
  `pe-part-color-effect`, `pe-posterization-effect`, `pe-rough-mono-effect-level`, `pe-hdr-art-effect-level`,
  `pe-watercolor-effect-level`, `pe-illust-effect-level`, `pe-miniature-focus-area` (desteklenen değerler `*-values`)
- Pozlama telafisi: standart Android anahtarı `exposure-compensation`
- a6500'e özel: `cinema-tone`, `extended-gamma-table-supported`. a6500'ün yerleşik Picture Profile menüsünü
  (gamma, black level, knee, color depth) uygulamadan kontrol edip edemediğimiz cihazda araştırılacak.

Bilinen kural: Picture Effect kapalı değilken kamera Creative Style'ı yok sayar ve efekt yalnızca JPEG çekimde
uygulanır (RAW ya da RAW+JPEG'de sessizce düşer).

## 3. Referans kaynaklar (Instax ve film görünümleri)

- **Açık kaynak bir Instax profili bulunamadı.** Instax kimyasal bir film, kopyalanacak bir firmware tarifi yok.
  Instax mini Evo'nun filtreleri farklı bir görüntü işleme hattında çalışıyor, RE edilmeyecek.
- En yakın referans: **G'MIC "Films: Instant [Pro]"**, Pat David'in paketi
  (https://gmic.eu/color_presets/instant_pro_sample_1.html).
  - İçeriği: Fuji FP-100C (`--` … `+++`, Alt, Cool, Negative), FP-3000B, Polaroid 665/669/690.
  - FP-100C, Fuji'nin soyulan tip (peel-apart) anlık filmi. Instax'a renk olarak en yakını bu, aynısı değil.
- **G'MIC "Films: Instant [Consumer]"**: Polaroid PX-70, PX-680, PX-100UV+, Time Zero
  (https://gmic.eu/color_presets/instant_consumer_sample_2.html).
- RawTherapee Film Simulation Collection aynı kökten geliyor (https://rawpedia.rawtherapee.com/Film_Simulation).
- **Lisans:** G'MIC sayfalarında CLUT dosyalarının lisansı yazmıyor (CC-BY-SA 2.0 sadece örnek fotoğraflar için).
  ➜ LUT dosyaları **APK'ya konmayacak**, sadece laptopta analizde kullanılacak. APK'ya yalnızca bizim çıkardığımız
  parametreler girer.
- **Analizde kullanılan paket (2026-12-02):** RawTherapee Film Simulation Collection, `HaldCLUT.zip`, sürüm
  2015-09-20 (311 dosya, 421 MB, sRGB, 8 bit, Hald level 12 PNG). README'ye göre lisans **CC BY-SA 4.0**. Hazırlayanlar:
  Pat David, Pavlov Dmitry, Michael Ezra. Film adları yalnızca bilgi amaçlı (README'deki ticari marka notu).
  `rawtherapee.com/shared/HaldCLUT.zip` bot isteklerine 466 döndürüyor, zip elle indirildi. Arşiv repoya girmedi.
  Laptopta yalnızca README ve 11 PNG açıldı, arşivdeki hiçbir dosya çalıştırılmadı. Repoda yalnızca sayısal ölçümler
  var (`app/tools/lut_results/`), atıf `app/NOTICE.md`'de.
- Instax çekip taramak mümkün değil. Hedef görüntü şöyle üretilecek: Sony JPEG + LUT (laptopta).

## 4. Recipe Lab'den öğrenilenler (refs/recipe-lab-sony-pmca, GPL-3)

- 76 tarif. Katman 1 ile yapılmış ve "gizli bir renk ayarı" kullanıyor. Katman 2'yi "picture profile" olarak ekliyor
  (a6000'de çalışıyor).
- Katman 2'nin ayrıntıları: [docs/PICTURE-PROFILES.md](refs/recipe-lab-sony-pmca/docs/PICTURE-PROFILES.md),
  [jni/rlisp/bodies.h](refs/recipe-lab-sony-pmca/jni/rlisp/bodies.h)
  - a6000 3.21: gamma `0xF3215300` (96×u32), matris `0xF321550C` (9×u32, s16 Q10)
  - Açılışta kamera gamma'yı yeniden yazıyor, yeniden uygulamak gerekiyor
  - Uygulama `BOOT_COMPLETED` alamıyor, onun yerine `DAConnectionManagerService.BootCompleted` olayını kullanıyor
- Çıkış kuralı: Kamera pozlama telafisi ve WB ince ayarını ayar deposuna kendisi geri yazıyor. Bu yüzden çıkışta
  "başlangıçtaki değerler" değil "saklanan değerler" geri yüklenmeli (bizim SessionGuard'ı bu açıdan gözden geçir).
- **Lisans kararı:** GPL-3 kod kopyalanmayacak (kopyalanırsa APK'mız GPL-3 olur). Katman 2 gerekirse MIT lisanslı
  https://github.com/ivica00/bionz-x-research (`mods/arri_isp`) ve kendi RE'mizle yazılacak. Recipe Lab'in tarif
  değerleri de kopyalanmayacak.

## 5. Yapılacaklar (sırayla)

1. ✅ **(yapıldı)** **Recipe'yi genişlet** (kamera gerekmez): `exposureComp`, `colorDepth[6]`, efekt alt ayarları
   (toy tuning/effect, soft high-key, soft focus level vb.). `Caps`'e bunların sınırlarını ve desteklenen değerlerini ekle,
   `sanitize()`'ı genişlet, FakeBackend'e değer koy, birim testleri yaz.
2. ✅ **(yapıldı, katsayılar ⚠ kalibre edilmedi)** **LUT analiz script'i** (`tools/lut_fit.py`, laptop): HaldCLUT ya da .cube oku ve şunları çıkar:
   - Gri eksenden ton eğrisi
   - Gölge ve parlak bölgelerdeki renk kayması
   - 6 renk için doygunluk oranı

   Çıktı iki türlü:
   - (a) Katman 1 ayarları: Sony'nin ayar adımlarına yuvarlanmış değerler. Creative Style tabanı kontrast ile
     seçilir, `color-depth` renk bazlı doygunluktan, WB A-B/G-M renk kaymasından, pozlama telafisi orta griden gelir.
   - (b) Katman 2: 96 noktalı eğri + 3×3 matris (en küçük kareler).
3. ✅ **(yapıldı, değerler ⚠ cihazda ayarlanacak; ölçümler §6'da)** **Tarifler:** "Instax (yumuşak)" Creative Style tabanlı, RAW ile uyumlu. "Instax (vinyetli)" toy-camera ve ton
   ayarıyla, sadece JPEG. Bunlara Polaroid, Portra/Gold benzeri ve Tri-X benzeri tarifler eklenecek, hepsi kendi
   yorumumuz. Başlangıç değerleri FP-100C / PX-70 analizinden gelecek.
4. **Cihazda (Prompt A sonrası):**
   - PMCAINFO'dan `color-depth*`, `rgb-matrix*`, `pe-*-values` listelerini oku
   - Sony JPEG ile laptopta üretilen hedef görüntüyü (JPEG + LUT) ΔE ile karşılaştır, ince ayar yap
5. **Katman 2 (açık onayla):** a6500 1.06 için salt-okuma bir test: setter imza baytlarını ve av-cam'in yükleme
   adresini doğrula, sonra yazmayı dene.
6. **Katman 3 ("Instax modu"):** NDK ile şerit şerit JPEG işleme, 3D LUT, çerçeve, gren. Önce bellek ve süre ölçümü.

### Not: çıkış kuralı

Recipe Lab'de görülen davranış (kamera EV ve WB ince ayarını kendi deposuna yazıyor) bizim `SessionGuard`
tasarımıyla uyumlu: çıkışta yalnızca bizim yazdığımız anahtarlar eski değerine döner. "Kalıcı bırak" seçilirse
geri yükleme yapılmaz. Gövdede doğrulanacak: geri yüklenen EV/WB değerleri uygulama kapandıktan sonra da kalıyor mu.

## 6. LUT ölçümleri (FP-100C, PX-70 ve diğerleri)

Ölçüm `python3 -I app/tools/lut_fit.py <hald.png>` ile yapıldı. Ham JSON'lar [app/tools/lut_results/](app/tools/lut_results/)
altında. Kaynak: RawTherapee HaldCLUT 2015-09-20 (§3).
⚠ Katman 1 değerleri tahmini `SCALE_*` ve `STYLES` katsayılarına bağlı. Mutlak değerlere değil, yönlere ve
LUT'lar arası farklara güvenin.

Kısaltmalar:
- **Taban:** `suggest_style()`'ın önerdiği Creative Style.
- **C/S:** tabana göre kontrast/doygunluk.
- **A-B / G-M:** orta tondaki renk kaymasından (+A amber, +G yeşil; Sony'deki işaret yönü ⚠).
- **EV:** üçte bir adım.
- **Derinlik:** renk derinliği, sırasıyla K S Y C M Mc (kırmızı, sarı, yeşil, camgöbeği, mavi, macenta).
- **Siyah/Beyaz:** gri eksende 0 ve 1 girişlerinin çıktısı.

| LUT | Orta eğim | Taban | C | S | A-B | G-M | EV | Derinlik K S Y C M Mc | Siyah / Beyaz | Katman 1 dışı |
|---|---|---|---|---|---|---|---|---|---|---|
| Fuji FP-100c 1 -- | 1.04 | vivid | -1 | 0 | +4 | -2 | +2 | -1 +4 +3 -3 -4 +1 | 0.00 / 1.00 | — |
| **Fuji FP-100c 3** | 1.07 | landscape | 0 | 0 | +1 | 0 | +2 | -1 +4 +2 -3 -3 +1 | 0.05 / 0.99 | — |
| Fuji FP-100c 5 + | 1.15 | landscape | 0 | 0 | +2 | -1 | +2 | -2 +6 +2 -4 -3 +1 | 0.06 / 0.99 | split tone (parlak − gölge A-B −0.08), siyah kalkık |
| Fuji FP-100c Cool 3 | 1.05 | landscape | 0 | 0 | -3 | 0 | +2 | -1 +4 +2 -3 -3 +1 | 0.05 / 0.99 | — |
| **Polaroid PX-70 3** | 1.34 | standard | +3 | -2 | +7 | +6 | +2 | +5 -5 -1 -5 0 +6 | 0.12 / 0.94 | split tone (A-B +0.53), siyah kalkık, beyaz bastırılmış |
| Polaroid PX-70 Warm 3 | 1.39 | standard | +3 | -3 | +7 | +3 | +1 | +4 -4 -2 -4 0 +6 | 0.12 / 0.94 | split tone (A-B +0.34, G-M +0.14), siyah, beyaz |
| Polaroid PX-70 Cold 3 | 1.49 | standard | +3 | -3 | +7 | +6 | +1 | +5 -7 0 -2 -2 +6 | 0.13 / 0.94 | split tone (A-B +0.59), siyah, beyaz |
| Polaroid 669 3 | 1.21 | standard | +2 | 0 | -4 | -1 | +1 | -3 +5 +2 -1 -1 -1 | 0.11 / 0.98 | siyah kalkık |
| Kodak Portra 400 2 | 1.05 | vivid | 0 | 0 | -1 | 0 | +2 | +2 0 +1 -2 -2 +2 | 0.02 / 1.00 | — |
| Kodak TRI-X 400 2 | 1.29 | mono | +3 | — | — | — | +1 | (mono: renk filtresi tepkisi, eşlenmedi) | 0.04 / 0.99 | — |
| Fuji FP-3000b 3 | 1.25 | mono | +3 | — | — | — | +1 | (mono) | 0.08 / 0.98 | siyah kalkık |

Gözlemler:
- **FP-100C** (Instax'a en yakın referans): orta tonlar parlak (+2/3 EV), kontrast neredeyse nötr, sarı ve yeşil
  doygun, mavi ve camgöbeği bastırılmış, hafif amber. Katman 1 ile büyük ölçüde yapılabiliyor.
- **PX-70**: güçlü bir split tone var (gölgeler mavi/yeşil, parlak bölgeler amber). Siyahlar kalkık, beyazlar
  bastırılmış, orta kontrast yüksek. A-B/G-M kaydırıcıları sınıra dayanıyor. Katman 1 ile yalnızca genel sıcaklık ve
  doygunluk taklit edilebilir. Gerçek görünüm için katman 2 (ISP eğrisi) ya da katman 3 (JPEG LUT) gerekir.
- **Hepsinde EV +1/3 … +2/3:** Pat David'in LUT'ları orta tonları parlatıyor. Bunun bir kısmı tarama/baskı
  yorumundan geliyor olabilir. Cihazda histogramla kontrol edilecek.
- Mono LUT'larda renk başına ölçüm, renk filtresi tepkisini gösteriyor (sarı/kırmızı koyu, mavi açık). Katman 1'de
  karşılığı yok. `lut_fit` bunu eşlemiyor.

Tariflere aktarım (`core/Recipes.java` `starters()`, kendi yorumumuz, her tarifte kaynak ölçüm yorum olarak duruyor):

| Tarif | Kaynak | Taban | Not |
|---|---|---|---|
| Anlık (yumuşak) | FP-100c 3 / Cool 3 | landscape | RAW ile uyumlu. Keskinlik -1 ve DRO auto bizim |
| Anlık (vinyetli, JPEG) | FP-100c 3 | toy-camera (normal) | **Sadece JPEG**. Creative Style ve renk derinliği yok sayılır |
| Polaroid sıcak | PX-70 Warm 3 | standard | Ölçümün yarısı kadar (AB +4, GM +2), C +1. Solukluk ve split tone yok |
| Soluk soğuk | Polaroid 669 3 | standard | AB -3. Siyah kalkıklığı yok |
| Portre filmi | Portra 400 2 | portrait | Ölçüm vivid öneriyor. Ten için portrait + S +1 seçildi |
| Gece mono | TRI-X 400 2 | mono | C +3, EV +1/3 |

`Recipe.jpegOnly()` Picture Effect açık tarifleri işaretliyor. Profil listesinde bu tariflerin yanında "(JPEG)"
görünüyor. Test, adında "JPEG" geçen tariflerle `jpegOnly()` sonucunun birbirini tuttuğunu denetliyor.
