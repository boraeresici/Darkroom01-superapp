# Ön Kontrol: Tek APK "Super App" (a6000 + a6500)

Tarih: 2026-12-02 · Kaynak: `idea.md` + firmware teardown (a6000 v3.21, a6500 v1.06)
Ayrıntılı RE raporu: `rea-datas/01_sony_ilce_fw_teardown.md` · Ham çalışma dosyaları: `~/Projects/rea-works/targets/sony-ilce/`

Bu belge, `idea.md`'deki iddiaları ve özellik fikirlerini **firmware'den çıkarılan gerçek API ile** karşılaştırır ve yeni projenin başlangıç noktasını tanımlar. "✅ doğrulandı" firmware'de kontrol edildi demek. "⚠ cihazda doğrulanmalı" demek ki statik analiz yetmiyor.

---

## 1. idea.md düzeltmeleri

| idea.md'deki iddia | Firmware'deki gerçek durum |
|---|---|
| a6000–a6500 hepsi Android 2.3.7 / API 10 | ❌ a6000 **2.3.7 / API 10**, a6500 **4.1.2 / API 16**. Tek APK yine çalışır: `minSdk 10`, v1 imza. JB'nin daha katı kurallarına (ana thread'de ağ ya da disk işi yasak) uyulmalı |
| a6500'e de pmca-gui ile APK kurulur | ⚠ Kullanıcı gözlemi: kurulum sadece a6000'de çalışıyor. a6500 için firmware'e yazmadan iki yol var (§4) |
| Model ayrımı `Build.MODEL` ile yapılır | ❌ İki gövdede de `Build.MODEL = "ScalarA"`. Ayrım için `ScalarProperties` (`model.name`) ya da `Build.VERSION.SDK_INT` kullanılmalı |
| Peaking ve false-color HUD yapılabilir | ⚠ Kısmen. **Peaking API'si yok**, sadece tuş kodu var. a6000'de canlı görüntü analizi **yalnızca histogram** veriyor (`CameraEx.AnalizedData.hist`), piksel verisi yok. Bu yüzden false color ve zebra a6000'de yapılamaz. a6500'de `YUVPlaneExtractor` var, canlı görüntüde çalışıp çalışmadığı denenmeli. Çerçeveler (2.39:1, 4:5, grid) **yapılabilir**: kendi View'imizi önizlemenin üstüne çizeriz |
| Wi-Fi ADB, Tweak üzerinden açılır | ⚠ Firmware'de `adbd` ve `telnetd` **yok**. OpenMemories-Tweak kendi binary'sini getiriyor olmalı. Tweak kurulup denenmeli |
| OpenMemories-Framework ile emülatörde test edilir | ⚠ Bizim stub jar sadece derleme içindir; çağrıldığında `RuntimeException("Stub!")` fırlatır. Emülatör testi için uygulamada bir "kamera arayüzü + sahte (fake) backend" katmanı gerekiyor (§5) |
| Recipe Lab ayarları kalıcı kalıyor | ✅ Firmware ile uyumlu. `CameraEx.OpenOptions` varsayılan olarak `inherit_setting = 1` kullanıyor, yani uygulamanın değiştirdiği ayarlar kameraya geçiyor. Super App'te bu **bilinçli bir tercih** olmalı (§3) |
| Otomatik başlatma yok, kısayol gerekir | ✅ Firmware ile uyumlu, değişiklik önerilmiyor |

---

## 2. Özellik fizibilitesi: hangi API, hangi gövde

| Özellik (idea.md) | Kullanılacak API | a6000 | a6500 | Not |
|---|---|---|---|---|
| **Recipe / film simülasyonu** | `ParametersModifier.setColorMode` (Creative Style), `setContrast/Saturation/Sharpness`, A-B / G-M için `setLightBalanceForWhiteBalance` / `setColorCompensationForWhiteBalance` (Recipe Lab da bu anahtarları kullanıyor; `setWhiteBalanceShiftLB/CC` ayrı bir "shift mode" anahtar seti, ⚠ hangisinin menüdeki değere karşılık geldiği doğrulanmalı), `setColorTemperatureForWhiteBalance`, `setPictureEffect`, `setDROMode`, `CameraEx.setExtendedGammaTable` | ✅ | ✅ | Parametre anahtarları iki gövdede aynı. a6500'de ek olarak `setProColorMode` var |
| **Time-lapse / interval** | a6000: yazılımda zamanlayıcı + `takePicture`/`burstableTakePicture`. a6500: dahili `setIntervalRecTime` + `startIntervalRec` | ✅ (yazılım) | ✅ (dahili + yazılım) | `ScalarCompat.supportsBuiltinInterval()` ile seçilir |
| **Focus bracketing** | `CameraEx.shiftFocusPosition`, `startOneShotFocusDrive`, `FocusDriveListener`, `getMaxFocusDriveSpeed` | ✅ | ✅ | İki gövdede de var (native komut 0x1000000b / 0x1000002d) |
| **Bulb zamanlayıcı** | ~~`startDirectShutter`~~ (düzeltme: bu, kameranın kendi deklanşörünü açık tutan mod; BetterManual onu `onResume`'da çağırıyor ve BetterManual'da bulb zamanlayıcı yok). Uygulanan: BULB'da `burstableTakePicture()` ile tut, `cancelTakePicture()` ile bırak | ⚠ | ⚠ | a6500'de `ui.bulb.supported` okunabiliyor. Tut/bırak davranışı cihazda doğrulanmalı |
| **Exposure bracketing / HDR** | `setExposureBracketMode/Period`, `setHDRMode`, `setNumOfBracketPicture` | ✅ | ✅ | |
| **Profil yöneticisi (sınırsız preset)** | `Camera.Parameters.flatten()` ile kaydet, `unflatten` + `setParameters` ile geri yükle, dosyada sakla | ✅ | ✅ | En düşük riskli ve en değerli özellik |
| **Kompozisyon çerçeveleri / grid** | Kendi Canvas View'imiz | ✅ | ✅ | |
| **Histogram HUD** | `setPreviewAnalizeListener` (`AnalizedData.hist`) | ✅ | ✅ | |
| **False color / zebra** | Piksel verisi gerekir | ❌ | ⚠ `YUVPlaneExtractor` | a6000'de API ile mümkün değil |
| **Astro modu** (kırmızı arayüz, 500 kuralı, sonsuza odak) | Arayüz: View. Odak uzaklığı: `FocalLengthChangeListener` / `getLensInfo`. Odak: focus drive | ✅ | ✅ | Ekranı kırmızı monokrom yapmak sadece bizim UI katmanımızda geçerli, önizleme değişmez |
| **Hareketle tetikleme** | Canlı piksel farkı | ❌ (sadece histogram, kaba bir yaklaşım olabilir) | ⚠ `YUVPlaneExtractor` | |
| **Sesle tetikleme** | a6500: `com.sony.scalar.media.AudioRecord`. a6000: standart `android.media.AudioRecord` | ⚠ | ⚠ (API var) | Mikrofonun uygulamaya yönlendirilip yönlendirilmediği cihazda denenmeli |
| **Otomatik NAS/SMB yedekleme** | Wi-Fi (`ScalarWifiInfo`, WifiSettings) + Java socket/HTTP | ⚠ | ⚠ | Kamera açıkken Wi-Fi'nin uygulama tarafından kullanılabilirliği ve pil etkisi denenmeli |
| **Sessiz deklanşör, ISO-auto aralığı, tracking AF** | `ScalarCompat.setSilentShutter / setIsoAutoRange`, `startTrackingFocus` | ❌ | ✅ | Sadece a6500'de menüde görünür |
| **Fiziksel tuş ve tekerlek navigasyonu** | `ScalarInput.ISV_KEY_*`, `ISV_DIAL*`, C1/C2 = `ISV_KEY_CUSTOM1/2` | ✅ | ✅ | **ISO tuş kodu farklı** (603 / 681). Tuş kodları `ScalarCompat.key()` ile okunur. a6500'de dokunmatik ekran da var (`input.tp.supported`), ama arayüz tuşla çalışacak şekilde tasarlanmalı |

---

## 3. Tek APK mimarisi (karar önerisi)

- **Tek APK**, `minSdk 10`, v1 imza, saf Java ve `android.view`. AndroidX yok.
- **Derleme:** `rea-datas/sdk/scalar-common-stub.jar` (compileOnly, iki gövdenin ortak API'si). a6500'e özgü özellikler `ScalarCompat` içinde reflection ve özellik tespitiyle çağrılır.
- **Katmanlar:**
  1. `camera/`: `CameraBackend` arayüzü. `SonyBackend` (CameraEx) ve `FakeBackend` (emülatör ya da telefonda test için).
  2. `core/`: profil (recipe/preset) modeli, zamanlayıcı ve sekans motoru (interval, bracket, focus stack, bulb aynı motoru kullanır).
  3. `ui/`: mod menüsü, HUD (grid, çerçeve, histogram), tuş eşleme.
  4. `modes/`: Recipe, Interval, FocusStack, Bracket, Bulb, Astro, Presets. Her biri `getSupported*()` sonucuna göre kendini açar ya da gizler.
- **Kalıcılık politikası:** Açılışta kameranın mevcut ayarlarını `flatten()` ile kaydet. Kullanıcı "recipe'yi kalıcı uygula" demediyse çıkışta (`onPause`) geri yükle. Recipe modu bilinçli olarak kalıcı yazar.
- **Hata modeli:** Servis hata kodlarını Java'ya vermiyor, her çağrı sadece `RuntimeException("…() failed")` fırlatıyor. Sekans motoru her adımda try/catch ve yeniden deneme yapmalı; eylem öncesinde `getInhibitionInfo()` ile kontrol etmeli.
- **Asla çağrılmayacaklar:** `ScalarProperties.setInt/setByteArray`, `ScalarSystemManager.resetAll / requestPowerOff / changeSignalFrequency`, `didep.Media.*Format*` (kart formatlar). Ham `sendCommand` numaraları da kullanılmamalı, çünkü gövdeler arasında değişiyorlar.

---

## 4. a6500'e kurulum (firmware yazmadan)

Kaynak: Sony-PMCA-RE kaynak kodu (`pmca/platform/*`). Kod okunarak çıkarıldı, cihazda **henüz denenmedi**.
1. `pmca-console updatershell`: kamera güncelleme modunda ikincil bölümden açılır, ana firmware değişmez. CXD90014 imzasız, yani uygun.
2. Bu shell'de önce `info` ve `backup` ile yedek alınır.
3. Seçenek A: `install pmca-info.apk`. APK'yı `/android/data/app/` altına yazar ve `packages.xml`'e imza sertifikasını ekler.
4. Seçenek B: `tweak` → "Enable USB app installer" (yedek ayar `0x01640001`, 1 bayt, geri alınabilir). Ardından a6000'deki gibi normal kurulum yapılır.
5. Bunlar başarısız olursa firmware değişikliği o zaman ayrıca değerlendirilir.

---

## 5. Test stratejisi

| Katman | Nerede | Nasıl |
|---|---|---|
| Arayüz, menü, tuş akışı, sekans zamanlaması | Laptop: Android emülatör ya da telefon | `FakeBackend`, klavye ok tuşları ile `ScalarInput` eşlemesi |
| Kamera API davranışı | a6000 / a6500 | Önce `rea-datas/sdk/pmca-info.apk` (salt okunur keşif, `PMCAINFO.TXT` üretir), sonra uygulama |
| Hızlı yükleme | Kamera | Wi-Fi ADB (Tweak'in kendi adbd'si, ⚠ doğrulanmadı) ya da `pmca-console install` |

**İlk cihaz oturumu kontrol listesi** (kameralar bağlandığında, iki gövdede de):
1. `pmca-info.apk` kur ve çalıştır, `PMCAINFO.TXT`'yi al. Bu dosya `model.name` değerini, desteklenen tüm değer listelerini ve `flatten()` çıktısındaki gizli anahtarları verir.
2. Kalıcılık testi: uygulamada WB shift'i değiştir, uygulamadan çık, kamera menüsünde değerin kalıp kalmadığına bak.
3. a6500: `YUVPlaneExtractor` canlı görüntüde çalışıyor mu? Mikrofon `AudioRecord` ile okunabiliyor mu?
4. Tweak ile Wi-Fi ADB çalışıyor mu?

---

## 6. rea-datas içeriği

| Dosya | Ne işe yarar |
|---|---|
| `01_sony_ilce_fw_teardown.md` | Tam RE raporu (bölümler, API farkı, JNI, Binder, komut ID'leri, riskler) |
| `sdk/scalar-common-stub.jar` | Derleme stub'ı (compileOnly) |
| `sdk/compat/src/pmca/compat/ScalarCompat.java` | Gövde uyumluluk katmanı (ilk sürüm) |
| `sdk/divergent_constants.txt` | Gövdeye göre değeri değişen 25 sabit (çalışma anında okunmalı) |
| `sdk/pmca-info.apk`, `infoapp/` | Salt okunur cihaz keşif uygulaması ve kaynağı |
| `maps/pkeys_*.tsv` | `Camera.Parameters` anahtar tablosu (a6000: 255, a6500: 291) |
| `maps/fw_*.norm` | İki gövdenin tam public Scalar API'si (imza ve sabit değerler) |
| `maps/cmd_*.tsv`, `maps/binder_*.tsv` | Native komut ID'leri ve Binder transaction tabloları |
| `tools/` | Bu verileri yeniden üreten script'ler (deodex, API dökümü, stub üretici, JNI ve Ghidra) |

**Derleme hattı** (pmca-info.apk ile denendi):
```
javac -source 8 -target 8 -cp scalar-common-stub.jar:$ANDROID_SDK/platforms/android-36/android.jar
d8 --min-api 10 --lib android.jar --classpath scalar-common-stub.jar
aapt package -M AndroidManifest.xml -I android.jar  →  aapt add classes.dex  →  zipalign 4
apksigner sign --v1-signing-enabled true --v2-signing-enabled false --min-sdk-version 10
```
JDK: `/opt/homebrew/opt/openjdk@17/bin` (sistemde varsayılan Java yok). Build-tools: `~/Library/Android/sdk/build-tools/36.1.0`.

---

## 6b. İnceleme klasörü referansları (RE çalışma alanı)

`rea-datas/` sadece özet ve kopyalardır. Bir ekranı, sınıfı ya da davranışı kontrol etmek gerektiğinde asıl kaynak aşağıdaki inceleme klasörüdür.

**Kök:** `/Users/borae/Projects/rea-works/targets/sony-ilce/` (bundan sonra `$RE`)
`<tag>` = `6000V321` (a6000) ya da `6500V106` (a6500)

| Sorulacak soru | Bakılacak yer |
|---|---|
| Bir Sony sınıfının ya da metodun **gerçek Java kodu** (ör. `CameraEx`, `ParametersModifier`, `ScalarInput`) | `$RE/work/java_<tag>/scalar_sdk/sources/com/sony/scalar/…` (deodex edilmiş, jadx çıktısı) |
| Sony'nin **kendi uygulamalarının** kodu (Launcher, AppManager, Installer, UsbDlApp, Market, WifiSettings, Hotspot) | `$RE/work/java_<tag>/scalar_sdk/sources/com/sony/scalar/dlsys/…` ve `…/scalar/app/…` |
| Sony'nin **Smart Remote** uygulaması (uzaktan kontrol / WebAPI referansı) | Smali: `$RE/work/deodex_<tag>/smali/SmartRemote/`. Dex: `$RE/work/deodex_<tag>/dex/SmartRemote.dex` (gerekirse `jadx` ile açılır) |
| Herhangi bir framework jar ya da uygulamanın **smali** kodu | `$RE/work/deodex_<tag>/smali/<isim>/` |
| Temiz **dex** (jadx ya da dex2jar girişi) | `$RE/work/deodex_<tag>/dex/<isim>.dex` |
| Bir metot ya da sabit **hangi gövdede var, değeri ne** | `$RE/work/api/fw_<tag>.norm` (public API). Private dahil tam döküm: `$RE/work/api/sony_all_<tag>.txt`. Fark: `$RE/work/api/fw_diff.txt` |
| `Camera.Parameters` **metin anahtarı** | `$RE/work/api/pkeys_<tag>.tsv` |
| **Android sistem dosyaları** (`build.prop`, `/system/app`, `framework`, `lib`, `etc`) | `$RE/work/unpack_<tag>/firmware.tar_unpacked/0700_part_image/dev/nflasha16_unpacked_unpacked/` |
| **init.rc**, BOOTCLASSPATH, açılış betikleri (Diadem / Linux tarafı) | `$RE/work/unpack_<tag>/firmware.tar_unpacked/0700_part_image/dev/nflasha15_unpacked_unpacked/` (`bin/ramdisk.img_unpacked_unpacked/init.rc`) |
| Linux rootfs, kernel/initrd | `…/dev/nflasha7_unpacked_unpacked/`, `…/dev/nflasha3_unpacked_unpacked/` |
| Bölüm haritası, mount tabloları | `$RE/work/unpack_<tag>/firmware.tar_unpacked/0300_partconf/partinf.conf`, `…/0100_config/mount.conf` |
| Lens düzeltme dosyaları, ayar dosyaları | `$RE/work/unpack_<tag>/firmware.tar_unpacked/0800_appli/{lens,setting}/` |
| **Native kütüphaneler** (`.so`, ELF) | `$RE/work/unpack_<tag>/firmware.tar_unpacked/0700_part_image/dev/nflasha16_unpacked_unpacked/lib/` |
| JNI metodu → native fonksiyon adresi | `$RE/work/native/jni_<tag>.tsv` (+ `.meta`: NEEDED ve export'lar) |
| **Ghidra decompile çıktısı** (`libcameraex_jni`, `_client`, `service`, `libcameraseq`, `libcamera`) | `$RE/work/ghidra_out/<tag>/<lib>.c`. String ve external'lar: `<lib>.meta.txt` |
| Binder transaction kodları / `sendCommand` komut ID'leri | `$RE/work/binder_<a6000|a6500>_ICameraEx.tsv`, `$RE/work/cmd_<6000|6500>.tsv` (ham: `cmdmap_*.tsv`) |
| Orijinal güncelleme paketleri | `$RE/Update_ILCE6000V321.dmg`, `$RE/Update_ILCE6500V106.dmg`. Çözülmüş blob: `$RE/work/dat/` |
| Stub kaynak kodu (stub jar'ı yeniden üretmek için) | `$RE/sdk/stub-src/` |
| Keşif uygulaması kaynağı ve derleme ara dosyaları | `$RE/sdk/infoapp/` |
| Script'ler (yeniden üretim) | `$RE/tools/`. Ghidra: `$RE/tools/ghidra/rea_ghidra.sh <tag> <lib>…` (REA container'ı `rea` çalışıyor olmalı) |
| **a6700** (ILCE-6700 v2.00) firmware: neden kapsam dışı | `$RE/02_ilce6700_fw_container_analysis.md`. Özet: imzalı, gövde anahtarı bilinmiyor ve PMCA/APK katmanı yok. Bu yüzden tek APK projesinin hedefi değil. Çıktılar: `$RE/work6700/` |
| Araçlar | fwtool: `/Users/borae/Projects/rea-works/tools/fwtool.py/` (venv: `…/tools/.venv-sony`). Sony-PMCA-RE (pmca-console): `…/tools/Sony-PMCA-RE/`. baksmali/smali: `…/tools/smali/` |

**Hızlı arama örnekleri:**
```sh
RE=/Users/borae/Projects/rea-works/targets/sony-ilce
grep -n "setColorMode" $RE/work/java_6500V106/scalar_sdk/sources/com/sony/scalar/hardware/CameraEx.java
grep "ISV_KEY_" $RE/work/api/fw_6000V321.norm               # a6000 tuş kodları
diff <(cut -f2 $RE/work/api/pkeys_6000V321.tsv) <(cut -f2 $RE/work/api/pkeys_6500V106.tsv)
grep -n "jni_native_startIntervalRec" $RE/work/ghidra_out/6500V106/libcameraex_jni.so.c
```

---

## 7. Yeni session için önerilen ilk adımlar
> Hazır prompt'lar: `DEVAM_PROMPT.md`. **A:** kameralarla cihaz doğrulaması (3. adım). **B:** kamerasız uygulama geliştirme.

1. Proje iskeletini kur: §3'teki katmanlar, `FakeBackend`, derleme script'i (§6'daki hat).
2. MVP: **Profil yöneticisi + Recipe** (iki gövdede ✅, en düşük risk). Ardından **Interval**: a6000'de yazılım zamanlayıcı, a6500'de dahili.
3. Focus stack, bracket ve bulb aynı sekans motorunu kullanır.
4. ⚠ işaretli özellikler (false color, sesle ve hareketle tetikleme, NAS) ilk cihaz oturumunun sonuçlarına göre planlanır.

---

## 8. Durum (2026-12-02)

- `app/` iskeleti ve MVP hazır; 4. adımın sekans modları da yazıldı. Ayrıntı: `app/README.md`.
- APK 76 KiB, minSdk 10, yalnızca v1 imza (`apksigner verify`). API 10 sınırını `app/tools/apicheck.py` denetliyor.
- 47 JVM testi + lut_fit self-test geçiyor (çekirdek mantık, tuş akışı, sekanslar). Emülatör testi yapılamadı: makinede sistem imajı yok.
- Referans repolar: `refs/`. MIT lisanslı olanlardan kalıp alındı (`app/NOTICE.md`). Recipe Lab GPL-3 olduğu için kodu kullanılmadı.
- ScalarCompat'a a6500 dahili interval için `setIntervalRecMode`, `setIntervalRecListener` (Proxy ile), `supportedIntervalRecTimes` ve `bulbSupported` eklendi.
- Tarif ve renk planı (Instax/film görünümleri, renge müdahale katmanları, LUT referansları): `02_tarifler_ve_renk.md`. Devam: DEVAM_PROMPT.md Prompt C.
- Temiz HDMI çıkışı (tüm ekranlar / ⚠ sadece HDMI, kablo takılınca otomatik) ve tarif genişletmeleri (EV, renk derinliği, efekt alt ayarları) eklendi; `app/tools/lut_fit.py` yazıldı. UAT senaryoları: `04_uat_senaryolari.md`.
- 03 §4.1–4.4 eklendi: ISO AUTO min. enstantane, sekansta ekranı karartma, Astro (500/NPF, sonsuza odak, Bulb/Interval'a aktarma), a6500 su terazisi. ⚠ maddeler: `app/README.md` 11–16.
