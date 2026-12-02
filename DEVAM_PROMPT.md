# Devam prompt'ları

Bu klasörde (`/Users/borae/Projects/firmwares/sony`) yeni bir Claude Code session'ı açıp ilgili bloğu yapıştırın.
- **Prompt A:** kameralar elinizdeyken (3. adım: cihazda doğrulama)
- **Prompt B:** kameralar gelmeden uygulama geliştirmeye başlamak için
- **Prompt C:** tarifleri ve renk ayarlarını ilerletmek için (kamera gerekmez; cihaz kısmı Prompt A'dan sonra)
- **Prompt C2:** ✅ (2026-12-02) Instax / Polaroid / film tarifleri, LUT analizi (02 §5.3, §6). Kalan: cihaz kalibrasyonu (UAT U-8.5–8.7)
- **Prompt C3:** HaldCLUT koleksiyonunun tamamını (≈300 LUT) ölçüp mevcut tariflerle karşılaştırmak, eksik görünümler için yeni tarif önermek (kamera gerekmez)
- **Prompt D:** kullanıcı şikayetlerinden çıkan eksik özellikleri eklemek için (03_kullanici_sikayetleri.md §4; kamera gerekmez)

---

## Prompt A: Cihazda doğrulama (3. adım)

```
Sony a6000 + a6500 için tek APK "Super App" projesi. Kameralar elimde, cihazda doğrulama
(3. adım) yapacağız. Başlamadan önce şunları oku:
- /Users/borae/Projects/firmwares/sony/00_on_kontrol.md  (özellikle §1 düzeltmeler, §4 a6500 kurulum, §5 test, §6b klasör referansları)
- /Users/borae/Projects/firmwares/sony/rea-datas/01_sony_ilce_fw_teardown.md  (§4 riskler, §6 wire key'ler, §7 Binder ve hata modeli)
Ayrıntıya inmek gerekirse RE çalışma alanı: /Users/borae/Projects/rea-works/targets/sony-ilce/ (00_on_kontrol.md §6b).

Kurallar:
- Önce sadece okuma yapan işlemler. Kameraya yazan her adımdan önce bana ne yapacağını söyle ve onay al.
- Kalıcı ya da yıkıcı çağrılar yasak: ScalarProperties.set*, ScalarSystemManager.resetAll/requestPowerOff/
  changeSignalFrequency, didep.Media format/recovery, `bk w`/`bk patch` (benim açık onayım olmadan).
- Firmware yazma (`pmca-console firmware`) yapılmayacak.

Adımlar:
1. pmca-console ortamı (macOS). Araç: /Users/borae/Projects/rea-works/tools/Sony-PMCA-RE
   - Ayrı bir venv kur (requirements.txt). pyusb için libusb gerekiyor (`brew install libusb`; önce bana sor).
   - Mass storage modu için README'deki Sony Camera Driver notunu kontrol et. Photos, Dropbox ve Google Drive kapalı olmalı.
2. a6000 (USB modu: MTP ya da Mass Storage):
   - `pmca-console info`, ardından `pmca-console install -f rea-datas/sdk/pmca-info.apk`
   - Uygulamayı kamerada çalıştırdıktan sonra kartın kökündeki PMCAINFO.TXT dosyasını al: a6000/ klasörüne kopyala.
3. a6500 (normal kurulum çalışmıyor):
   - `pmca-console updatershell`. Önce `info`, sonra `bk r 0x01640001` (usbAppInstaller) değerini oku ve kaydet.
   - Seçenek A: shell içinde `install rea-datas/sdk/pmca-info.apk`
     Seçenek B: `tweak` ile "Enable USB app installer", ardından normal install.
     Hangisini seçeceğimizi bana sor.
   - PMCAINFO.TXT dosyasını a6500/ klasörüne kopyala.
4. İki PMCAINFO.TXT dosyasını analiz et ve 00_on_kontrol.md'deki ⚠ satırlarını güncelle:
   - model.name ve version.platform değerleri, getSupported* listeleri (ColorMode, PictureEffect, ISO,
     DriveMode, IntervalRecTime…), flatten() çıktısında stub/pkeys'te olmayan gizli anahtarlar
     (rea-datas/maps/pkeys_*.tsv ile karşılaştır), ISV_KEY_ISO değeri (603 / 681 bekleniyor).
5. Elle yapılacak testler (adım adım söyle, ben kamerada yapayım):
   - Kalıcılık: inherit_setting=1 iken WB shift değiştir, uygulamadan çık, kamera menüsünde değer kaldı mı?
   - a6500: YUVPlaneExtractor canlı görüntüde çalışıyor mu, AudioRecord mikrofonu okuyabiliyor mu?
     (Gerekirse pmca-info'yu genişlet; kaynak rea-datas/infoapp, derleme hattı 00_on_kontrol.md §6.)
   - OpenMemories-Tweak kurulup Wi-Fi ADB çalışıyor mu? (Firmware'de adbd yok.)
   - Super App ⚠ maddeleri (app/README.md "Cihazda doğrulanacaklar" 1–16; senaryolar 04_uat_senaryolari.md):
     ISO AUTO min. enstantane ham değerleri, switchDisplayOutputTo(NONE) ile ekran karartma ve geri açma,
     odak uzaklığı ham birimi (16-50 kit lens), getAperture ×100, shiftFocusPosition(+) yönü,
     a6500 OrientationRollListener birimi ve işareti.
   - a6500: Dokunma olayı uygulamaya geliyor mu? Activity'de onTouchEvent/dispatchTouchEvent logla
     (ACTION_DOWN/MOVE/UP, x/y, ekran çözünürlüğüyle eşleşiyor mu), PMCAINFO'daki input.tp.supported
     değerini kaydet. Vizörden bakarken (EVF aktif) dokunma gelmeye devam ediyor mu? Gelmiyorsa
     arayüz tamamen tuşla kalır; geliyorsa KeyMap yanına isteğe bağlı dokunma katmanı eklenir.
6. Sonuçları a6000/ ve a6500/ klasörlerine ve 00_on_kontrol.md'ye yaz. Ardından Prompt B'deki MVP planını
   bu sonuçlara göre güncelle.
```

---

## Prompt B: Uygulama geliştirmeye başlama (kamerasız)

```
Sony a6000 + a6500 için tek APK "Super App" projesini başlatıyoruz. Önce şunları oku:
- /Users/borae/Projects/firmwares/sony/idea.md  (özellik fikirleri)
- /Users/borae/Projects/firmwares/sony/00_on_kontrol.md  (doğrulanmış fizibilite, mimari §3, derleme hattı §6,
  klasör referansları §6b, ilk adımlar §7)
Gerekirse Sony API'sinin gerçek kodu: /Users/borae/Projects/rea-works/targets/sony-ilce/work/java_<6000V321|6500V106>/

Kısıtlar: minSdk 10, v1 imza, saf Java ve android.view (AndroidX yok). Derleme için
rea-datas/sdk/scalar-common-stub.jar (compileOnly). a6500'e özgü özellikler rea-datas/sdk/compat/ScalarCompat
üzerinden. Tuş kodları ve rea-datas/sdk/divergent_constants.txt'deki sabitler çalışma anında okunur.
Build.MODEL kullanılmaz.

Yapılacaklar:
1. Proje iskeleti (bu klasörde, örneğin app/): camera/ (CameraBackend arayüzü + SonyBackend + FakeBackend),
   core/ (profil modeli, sekans motoru), ui/ (mod menüsü, HUD, tuş eşleme), modes/.
   Derleme script'i: javac → d8 --min-api 10 → aapt → zipalign → apksigner v1 (00_on_kontrol.md §6).
2. MVP: Profil yöneticisi + Recipe (Creative Style, Contrast/Saturation/Sharpness, WB shift A-B/G-M,
   renk sıcaklığı, Picture Effect, DRO). Açılışta flatten() ile kaydet, çıkışta geri yükle
   ("kalıcı uygula" seçilmediyse).
3. FakeBackend ile laptop'ta (emülatör ya da telefon) arayüz ve tuş akışı testi.
   ScalarInput tuşlarını klavyeye eşle.
4. Sonra: sekans motoru üzerinde Interval (a6000 yazılım zamanlayıcı, a6500 dahili), Focus stack,
   Bracket, Bulb.
⚠ işaretli özellikler (false color, ses/hareket tetikleme, NAS yedekleme) cihaz doğrulamasına kadar bekleyecek.
Her adımın sonunda APK'yı derle ve boyutunu, minSdk'yı ve imzayı (apksigner verify) doğrula.
```

---

## Prompt C: Tarifler ve renk ayarları

```
Sony a6000 + a6500 "Super App" projesinde tarif (recipe) motorunu ilerleteceğiz. Önce şunları oku:
- /Users/borae/Projects/firmwares/sony/02_tarifler_ve_renk.md  (katmanlar §2, referanslar §3, Recipe Lab dersleri
  ve lisans kararı §4, yapılacaklar §5)
- app/src/pmca/superapp/core/Recipe.java, core/Recipes.java, camera/Caps.java, camera/SonyBackend.java,
  camera/FakeBackend.java, core/SessionGuard.java
- 00_on_kontrol.md §3 ve §6 (mimari ve derleme hattı)

Kurallar:
- Recipe Lab (refs/recipe-lab-sony-pmca) GPL-3: kodunu ya da tarif değerlerini kopyalama, sadece davranışından öğren.
- G'MIC/RawTherapee LUT dosyaları APK'ya girmez, sadece laptopta analiz için kullanılır (lisansları belirsiz).
  İndirmeler scratchpad'e ya da ayrı bir klasöre gider ve güvenilmeyen veri olarak ele alınır.
- Katman 2 (/dev/mem ile ISP'ye yazma) bu session'da yalnızca tasarım ve kod olarak yapılabilir. Kamerada çalıştırmak
  benim açık onayımı gerektirir.
- Kısıtlar aynı: minSdk 10, saf Java, Build.MODEL yok, gövdeye özel her şey çalışma anında Caps ve ScalarCompat'tan.

Adımlar:
1. 02_tarifler_ve_renk.md §5.1: Recipe'ye exposure-compensation, color-depth (6 renk) ve Picture Effect alt ayarlarını
   ekle. Caps'i, sanitize()'ı, SonyBackend'in apply ve read kısmını, FakeBackend'i ve RecipeMode arayüzünü güncelle.
   Testleri yaz.
2. §5.2: tools/lut_fit.py yaz. G'MIC Instant [Pro] paketinden FP-100C varyantlarını ve Instant [Consumer]'dan
   PX-70'i indir. Katman 1 ayar önerilerini ve katman 2 eğri+matris değerlerini çıkar.
3. §5.3: Instax (yumuşak) ve Instax (vinyetli) ile birkaç film tarifini starters()'a ekle (kendi yorumumuz).
4. SessionGuard'ı Recipe Lab'in çıkış kuralına göre gözden geçir: kamera pozlama telafisi ve WB ince ayarını
   kendisi geri yazıyor (§4).
5. APK'yı derle. Boyutu, minSdk'yı, v1 imzayı ve apicheck'i doğrula. 02_tarifler_ve_renk.md §1 ve §5'i güncelle.
```

---

## Prompt C2: Instax / Polaroid / film tarifleri (LUT analizi, 02 §5.3)

```
Sony a6000 + a6500 "Super App" projesinde Instax, Polaroid ve film tariflerinin başlangıç değerlerini
LUT analiziyle çıkaracağız. 02 §5.1 (Recipe genişletmesi) ve §5.2 (tools/lut_fit.py) bitti; bu session §5.3.
Önce şunları oku:
- /Users/borae/Projects/firmwares/sony/02_tarifler_ve_renk.md  (§2 katmanlar, §3 referanslar, §4 lisans kararı, §5)
- app/tools/lut_fit.py  (ölçüm, katman 1/2 çıktısı, SCALE_* katsayıları ⚠ tahmin)
- app/src/pmca/superapp/core/{Recipe,RecipeExtras,Recipes}.java, camera/FakeBackend.java
- app/README.md (derleme ve test)

Kurallar:
- LUT dosyaları APK'ya ve repoya GİRMEZ (lisansları belirsiz). İndirmeler scratchpad'de kendi boş klasörüne gider,
  güvenilmeyen veri olarak ele alınır: arşivi aç, sadece .png/.cube oku, python'u -I ile çalıştır, arşivdeki hiçbir
  script çalıştırılmaz. Repoya yalnızca bizim ürettiğimiz sayısal özet (JSON) ve tarif değerleri girer.
- Recipe Lab (GPL-3) tarif değerleri kopyalanmaz. Tarifler kendi yorumumuz; LUT sadece yön verir.
- Kısıtlar aynı: minSdk 10, saf Java, Build.MODEL yok. Tarifler Recipes.sanitize() ile gövdeye uydurulur.

Adımlar:
1. Kaynak: RawTherapee Film Simulation HaldCLUT koleksiyonu (Pat David; "Instant Consumer" ve "Instant Pro"
   klasörleri: Fuji FP-100C varyantları, Polaroid PX-70, Polaroid 669, Fuji Instax yoksa en yakın varyant) ya da
   G'MIC cluts paketi. Önce indirme adresini ve boyutunu bana söyle, onay al, sonra indir. Lisans/README dosyasını
   oku ve 02 §3'e kısaca not et.
2. Seçilen 6–10 LUT için `python3 -I app/tools/lut_fit.py <lut>` çalıştır. Özet tabloyu (kontrast, doygunluk,
   A-B/G-M, EV, renk derinliği, gölge/parlak bölge kayması) 02_tarifler_ve_renk.md'ye yeni bir §6 olarak yaz.
   Ham JSON'ları app/tools/lut_results/ altına koy (yalnızca sayılar).
3. lut_fit'in katman 1 eşlemesini gözden geçir: Creative Style tabanı seçimi (standard/portrait/landscape/light/
   mono...) şu an yok; ölçülen eğri ve doygunluktan taban öneren bir fonksiyon ekle (selftest'i genişlet).
   Gölge/parlak bölgede farklı renk kayması (split tone) katman 1'de yapılamaz; bunu çıktıda "katman 1 dışı" diye işaretle.
4. Recipes.starters()'a ekle (adlar bizim, ör. "Anlık (yumuşak)", "Anlık (vinyetli, JPEG)", "Polaroid sıcak",
   "Portre filmi", "Gece mono"): Creative Style tabanlı olanlar RAW ile uyumlu; Picture Effect (toy camera vb.)
   kullananlar "sadece JPEG" olarak işaretlenir. Her tarifin hangi LUT ölçümünden geldiğini koda yorum olarak yaz.
5. FakeBackend/FakePreviewView'da yeni tariflerin kabaca görünmesini kontrol et; CoreTests'e sanitize ve
   round-trip testleri ekle. ./build.sh test çalıştır; boyut, minSdk, v1 imza, apicheck.
6. Cihaz kalibrasyonu (SCALE_* katsayıları, 02 §5 adım 4) için UAT'e (04_uat_senaryolari.md §8) adım ekle.
   02 §5.3'ü ✅ yap.
```

---

## Prompt C3: Tüm HaldCLUT koleksiyonu ↔ tariflerimiz (karşılaştırma ve yeni tarifler)

```
Sony a6000 + a6500 "Super App" projesinde tariflerimizi RawTherapee Film Simulation koleksiyonunun TAMAMIYLA
karşılaştıracağız. C2'de yalnızca 11 LUT ölçüldü (02 §6). Bu session'da: bütün renkli ve siyah-beyaz LUT'lar,
mevcut başlangıç tariflerinin hangi film görünümlerine yakın olduğu, hangi görünümlerin hiçbir tarifle
karşılanmadığı ve buna göre yeni tarif önerileri. Kamera gerekmez.
Önce şunları oku:
- /Users/borae/Projects/firmwares/sony/02_tarifler_ve_renk.md  (§2 katmanlar, §3 kaynak ve lisans, §6 ölçümler ve tariflere aktarım)
- app/tools/lut_fit.py  (measure, suggest_style/STYLES, to_layer1, outside_layer1; SCALE_* ⚠ tahmin)
- app/tools/lut_results/*.json  (C2'nin 11 ölçümü)
- app/src/pmca/superapp/core/{Recipe,RecipeExtras,Recipes}.java, test/src/pmca/superapp/test/CoreTests.java
- app/README.md (derleme ve test), app/NOTICE.md

Kaynak: ~/Downloads/HaldCLUT.zip (RawTherapee Film Simulation Collection 2015-09-20, 311 dosya, ~421 MB,
CC BY-SA 4.0). Dosya orada değilse indirmeye çalışma (sunucu bot isteklerine 466 döndürüyor), bana yolunu sor.

Kurallar:
- LUT dosyaları repoya ve APK'ya GİRMEZ. Zip yerinde kalır. Bu session'ın scratchpad'inde kendi boş klasörüne
  açılır ve güvenilmeyen veri olarak ele alınır: önce `unzip -l` ile listele, sadece .png ve README.txt aç,
  python'u -I ile çalıştır. Arşivdeki hiçbir dosya çalıştırılmaz. Repoya yalnızca bizim ürettiğimiz sayısal özet girer.
- Tarifler kendi yorumumuz, LUT yalnızca yön verir. Recipe Lab (GPL-3) değerleri kopyalanmaz.
- Tarif adlarında film/marka adı kullanılabilir, HaldCLUT dosya adlarındaki gibi (ör. "Portra 400", "Velvia 50",
  "HP5"); README'deki ticari marka notuyla aynı mantık: yalnızca hangi filme benzediğini anlatmak için. Değerler
  yine bizim yorumumuz. Her tarifin üstüne koda "kaynak ölçüm: <LUT adı>" yorumu yazılır.
- Kısıtlar aynı: minSdk 10, saf Java, Build.MODEL yok. Tarifler Recipes.sanitize() ile gövdeye uydurulur.

Adımlar:
1. Zip'i listele, README'yi oku (lisans C2'deki gibi mi kontrol et), bütün .png'leri aç. Hald_CLUT_Identity_12.tif'i
   lut_fit ile ölç, hepsi ~0 çıkmalı (ölçüm zincirinin kontrolü).
2. app/tools/lut_batch.py (laptop): bir klasördeki bütün HaldCLUT'ları lut_fit.analyse() ile ölçsün. Çıktı:
   app/tools/lut_results/all_summary.json (LUT başına: ad, aile (klasör + film), measure'ın özeti (midSlope,
   midGreyEv, casts, saturation, black, white, outChroma), layer1, outsideLayer1; curve96/matris YOK, dosya küçük
   kalsın) ve aynı tablonun CSV'si. C2'nin 11 tekil JSON'u kalır. Süreyi ve belleği not et.
3. lut_fit'e ters yön ekle: from_layer1(recipe_dict) → tahmini ölçüm (STYLES tabanı + kaydırıcılar × SCALE_*),
   ve iki ölçüm arasında ağırlıklı bir uzaklık (ton: midSlope/EV/siyah/beyaz, renk: orta ton A-B/G-M,
   doygunluk ve 6 renk oranı; mono ayrı sınıf). Selftest: to_layer1(from_layer1(r)) ≈ r (her alan ±1 içinde).
   Not: Picture Effect'li tarifler (toy-camera vb.) bu modelle tahmin edilemez; karşılaştırmada "efektli, kapsam dışı"
   olarak geçer.
4. Karşılaştırma (app/tools/lut_compare.py ya da lut_batch'e alt komut). Recipes.starters()'taki değerleri Java'dan
   elle kopyalama: starters()'ı flatten biçiminde basan küçük bir JVM aracı (test classpath'inde, APK'ya girmez) ya da
   test/run.sh'a eklenen bir dump adımı kullan, Python onu okusun. Çıktılar:
   a) her starter için en yakın 3 LUT ve uzaklıkları,
   b) her film ailesi (ör. Fuji Superia, Kodak Ektar/Gold, Agfa Vista, Lomography, Ilford HP5, CreativePack) için
      en yakın starter ve uzaklık, ailenin "katman 1 dışı" oranı (split tone/solukluk),
   c) hiçbir starter'ın yakın olmadığı, ama katman 1 ile yapılabilen (outsideLayer1 boş ya da zayıf) kümeler:
      yeni tarif adayları. Aileleri ölçüm uzayında kümelendir (basit k-means ya da hiyerarşik, numpy yeterli).
5. 02_tarifler_ve_renk.md'ye yeni §7 yaz: (a)–(c) tabloları, özet gözlemler. Eski starter'lar ("Yumuşak Negatif",
   "Soğuk Krom", "Sıcak Portre", "Sert Mono") hiçbir LUT'a yakın değilse ya da çok yakınsa bunu belirt, değer
   değişikliği öner.
6. En fazla 5 yeni tarifi starters()'a ekle (menü şişmesin; toplam ~16'yı geçme). Her birinin üstüne kaynak
   küme ve ölçüm değerleri yorum olarak yazılsın; değerler sanitize'dan uyarısız geçsin. CoreTests'teki starters
   testleri (sanitize temiz, round-trip, JPEG işareti) yenileri de kapsamalı; gerekirse "yeni tarif en yakın kümesine
   tablodaki diğer starter'lardan daha yakın" testi Python tarafında (lut_compare selftest) yapılsın.
7. ./build.sh test; boyut, minSdk 10, v1 imza, apicheck. APK'da LUT olmadığını `unzip -l` ile doğrula.
   NOTICE.md'deki ölçüm kaynağı notunu güncelle (tüm koleksiyon ölçüldü). UAT §8'e yeni tarifler için U-8.6
   benzeri bir satır ekle. DEVAM_PROMPT.md'de Prompt C3'ü ✅ yap.

Hatırlatma: SCALE_* ve STYLES hâlâ ⚠ kalibre edilmedi (U-8.5–8.7). Karşılaştırma bu katsayılara göre göreli;
mutlak ΔE iddiası yazma.
```

---

## Prompt D: Kullanıcı şikayetlerinden çıkan eksikler (03 §4) — §4.1–4.4 yapıldı (2026-12-02)

```
Sony a6000 + a6500 "Super App" projesinde kullanıcı şikayetlerinden çıkan eksik özellikleri ekleyeceğiz.
Önce şunları oku:
- /Users/borae/Projects/firmwares/sony/03_kullanici_sikayetleri.md  (özellikle §3 mevcut kapsam, §4 backlog ve API notları)
- /Users/borae/Projects/firmwares/sony/app/README.md  (derleme, test, çalışma kuralları)
- 00_on_kontrol.md §3 (mimari) ve §6 (derleme hattı)
- app/src/pmca/superapp/: core/Recipe.java, core/ProfileStore.java, core/SessionGuard.java, core/Sequencer.java,
  camera/{CameraBackend,SonyBackend,FakeBackend,Caps}.java, modes/{Modes,SequenceModes,RecipeMode}.java, ui/HudView.java

Kurallar:
- Kısıtlar aynı: minSdk 10, saf Java ve android.view, Build.MODEL yok. Gövdeye özel her şey çalışma anında
  Caps ve ScalarCompat'tan okunur. a6500'e özgü çağrılar reflection ile yapılır.
- Kod alınabilecek referanslar: refs/BetterManual (MIT) ve refs/ altındaki diğer MIT projeler. Alınan her parça
  için app/NOTICE.md'ye atıf ekle. Recipe Lab (GPL-3) kodu alınmaz.
- Bir API'nin varlığını rea-datas/maps/fw_<6000V321|6500V106>.norm ve scalar-common-stub.jar ile doğrula.
  Gerçek Sony kodu için 00_on_kontrol.md §6b'ye bak.
- Kameraya yazan her şey SessionGuard'ın geri yükleme kapsamında olmalı. Ekranı kapatan bir özellik uygulama
  çıkarken ya da çökerken ekranı karanlık bırakmamalı.

Adımlar (03 §4'teki sırayla; her adımın sonunda testleri yaz ve ./build.sh test çalıştır):
1. §4.1 Auto ISO minimum enstantane: ParametersModifier.setAutoShutterSpeedLowLimit (iki gövde, ortak stub).
   Değer tablosunu BetterManual'dan al ve bozuk görünen değeri düzelt (845956 → 8459560?). Alanı Recipe/Profil
   modeline, Caps'e (isSupportedAutoShutterSpeedLowLimit), SonyBackend'e, FakeBackend'e ve SessionGuard'a ekle.
   Menüde "1/250" biçiminde göster.
2. §4.2 Pil tasarrufu: Interval, Bulb ve Focus stack için "ekranı karart" seçeneği (DisplayManager.setSavingBatteryMode
   ya da switchDisplayOutputTo). Bir tuşa basınca ekran geri gelsin, sekans bitince ya da onPause'da eski hale
   dönsün. CameraBackend'e bir arayüz metodu ekle; FakeBackend bunu sahte önizlemeyi karartarak göstersin.
3. §4.3 Astro modu: FocalLengthChangeListener ile 500 ve NPF kuralı, manuel lens için elle odak uzaklığı girişi,
   "sonsuza odakla" (focus drive), hesaplanan süreyi Bulb ve Interval'a aktarma.
4. §4.4 Su terazisi (yalnızca a6500): DisplayManager.OrientationRollListener'ı ScalarCompat üzerinden bağla, HUD'a
   yatay çizgi ekle, a6000'de gizle. FakeBackend'de klavyeyle eğim simüle et.
5. Yeni ⚠ cihaz testlerini app/README.md'deki "Cihazda doğrulanacaklar" listesine ve DEVAM_PROMPT.md Prompt A'nın
   5. adımına ekle. 03_kullanici_sikayetleri.md §3 ve §4'ü güncelle (biten maddeleri §3'e taşı).
6. APK'yı derle. Boyutu, minSdk'yı, v1 imzayı ve apicheck'i doğrula.
§4.5–4.7 (Wi-Fi yedekleme, temiz HDMI, ses ve hareket tetikleme) bu session'da yapılmayacak; cihaz doğrulamasını bekliyor.
```
