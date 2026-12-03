# Super App: UAT (Kullanıcı Kabul Testi) Senaryoları (2026-12-02)

Bu belge Super App'in (`app/`, sürüm 0.1.0) her özelliğinin **nerede** ve **nasıl** kontrol edileceğini listeler.
Her senaryoda ortam, adımlar, beklenen sonuç ve sonucun nereden okunacağı yazılı. ⚠ işaretli senaryolar
koddaki varsayımları cihazda doğrular; sonuçlarına göre kod düzeltilebilir (bkz. `app/README.md` "Cihazda
doğrulanacaklar" 1–10).

Kapsam: bugüne kadar yazılan özellikler; 03 §4.1–4.4 (Prompt D) §11'de. §4.5 ve §4.7 geliştirildikçe yeni bölümler eklenecek.

---

## 0. Ortamlar ve hazırlık

| Kod | Ortam | Ne için | Nereden bakılır |
|---|---|---|---|
| **L** | Laptop: Android emülatörü ya da USB'li bir Android telefon, FakeBackend | Menü ve tuş akışı, sekans mantığı, profil, kalıcılık mantığı | Ekran + `adb logcat -s SuperApp FakeCam` |
| **A0** | a6000 (fw 3.21), gerçek kamera | Gerçek API davranışı, JPEG çıktısı | Kamera ekranı, kamera menüsü, kart (DCIM), EXIF |
| **A5** | a6500 (fw 1.06), gerçek kamera | A0'dakiler + dahili interval, a6500'e özgü yollar | Aynı |
| **H** | A0/A5 + HDMI monitör ya da USB capture kartı (OBS) | Temiz HDMI çıkışı | Monitör/OBS görüntüsü |
| **J** | JVM birim testleri (`./build.sh test`) | Her derlemede otomatik | Terminal |

**Hazırlık:**

```sh
cd /Users/borae/Projects/firmwares/sony/app
./build.sh test                       # J: 22 + 15 test, lut_fit selftest, apicheck, verify → "OK" görülmeli
# L
adb install --bypass-low-target-sdk-block -r build/superapp.apk
adb shell am start -n pmca.superapp/.SuperActivity                       # a6000 gibi
adb shell am start -n pmca.superapp/.SuperActivity --ez fake6500 true    # a6500 gibi
adb logcat -s SuperApp FakeCam
# A0
pmca-console install -f build/superapp.apk
# A5: 00_on_kontrol.md §4 (updatershell → install, ya da tweak + normal install)
```

**L ortamında tuşlar (klavye → kamera):** 9/0 = eğim ±1° (yalnızca `fake6500`), oklar = yön, Enter = orta tuş (●), Esc/Backspace/M = MENU,
Delete = Sil, `[` `]` = kontrol tekerleği, `,` `.` = üst kadran, S = yarım bas, Space = deklanşör,
1/2/3 = C1/C2/C3, F = Fn, D = DISP, P = Oynat, I = ISO, Q = çıkış, H = HDMI tak/çıkar (simülasyon).

**Kamerada test öncesi (A0/A5):**
- Kart takılı ve boş yeri var, pil dolu.
- Mod kadranı **M**, ISO sabit (AUTO değil), JPEG ya da RAW+JPEG. Recipe çıktısı yalnızca JPEG'e yansır.
- Kamera menüsündeki başlangıç değerlerini **fotoğraflayın**: Creative Style, WB (+ A-B/G-M), Picture Effect,
  DRO, EV. Kalıcılık testleri bu fotoğrafla karşılaştırılır.
- EXIF kontrolü için:
  `exiftool -a -G1 -s DSC0xxxx.JPG | grep -iE "style|contrast|saturation|sharp|white|colortemp|effect|dynamic|exposurecomp"`

**Sonuç kaydı:** her senaryo için `Geçti / Kaldı / Kısmen` + not. Kalan ⚠ senaryoların sonucu
`00_on_kontrol.md` ve `app/README.md`'ye işlenir.

---

## 1. Kurulum, açılış, çıkış

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-1.1 | J | `./build.sh test` | Tüm testler 0 hata. APK ~67 KiB, `minSdk: 10`, v1 true / v2 false, `OK` | Terminal |
| U-1.2 | L | APK'yı kur, başlat | Sahte önizleme ("FAKE PREVIEW") + HUD + kök menü. Logcat'te `FakeBackend` | Ekran, logcat |
| U-1.3 | A0 | `pmca-console install`, ardından MENU → Uygulama → Super App | Uygulama listede, ikon görünüyor. Açılınca **gerçek canlı görüntü**, üstünde HUD ve menü | Kamera ekranı |
| U-1.4 | A5 | §4 ile kur, aç | U-1.3 ile aynı. Kurulum yöntemini (A/B) not edin | Kamera ekranı |
| U-1.5 | A0, A5 | Kök menü → "Cihaz bilgisi" | Çalışma ortamı "Sony Scalar", Android API A0'da 10 ve A5'te 16, ISO tuş kodu A0'da 603 ve A5'te 681 | Ekran |
| U-1.6 | L, A0, A5 | Kök menü → "Çıkış", ayrıca Q (L) | Uygulama kapanır, A0/A5'te kamera normal çekim ekranına döner. Donma ya da siyah ekran olmamalı | Ekran |
| U-1.7 | A0, A5 | Uygulama açıkken 5 dk bekleyin (sekans yok) | Otomatik kapanma normal çalışır (APO açık). Sekans sırasında kapanmamalı (U-5.x) | Kamera |
| U-1.8 ⚠ | A0, A5 | Menülere bakın | Türkçe karakterler (ş, ğ, ı, İ) ve ▲▼◀▶● simgeleri düzgün görünür; kutu (□) yok | Ekran (README ⚠6) |

## 2. Tuş haritası ve gezinme

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-2.1 | L, A0, A5 | Yukarı/aşağı ile menüde gezin, ● ile alt sayfaya girin, MENU ile geri çıkın | İmleç hareket eder, alt sayfa açılır, MENU bir üst sayfaya döner. Kökte MENU menüyü gizler, bir sonraki MENU geri getirir | Ekran |
| U-2.2 | L, A0, A5 | Sayı içeren bir öğede (ör. Kontrast) sol/sağ, ardından kontrol tekerleği | Değer ±1 değişir; tekerlek de değiştirir | Ekran |
| U-2.3 | L, A0, A5 | C1, C2, DISP | C1 ızgarayı açar/kapatır; C2 çerçeveyi döndürür (Yok → 2.39 → 16:9 → 4:5 → 1:1) ve bildirim gösterir; DISP HUD'u gizler/gösterir | Ekran |
| U-2.4 | A0, A5 | Menü açıkken deklanşöre yarım ve tam basın | Kameranın kendi deklanşörü çalışır (odak + çekim), uygulama donmaz. Kart'a kare yazılır | Ekran, kart |
| U-2.5 | A5 | Fn, ISO tuşlarına basın | Uygulama çökmez. ISO tuşu (681) eşlenmiş olmalı (U-1.5) | Ekran |
| U-2.6 ⚠ | A5 | Ekrana dokunun | Bilgi: dokunma olayı gelir mi? (Arayüz tuşla tasarlandı; sonuç ileride dokunma katmanı için) | Gözlem |

## 3. Recipe (renk) ve kalıcılık

**Ön koşul (A0/A5):** M modu, JPEG. Her adımda bir test karesi çekin ve EXIF'e bakın.

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-3.1 | L | Recipe → Creative Style'ı "Mono" yapın | Sahte önizleme siyah-beyaz olur | Ekran |
| U-3.2 | A0, A5 | Recipe → Creative Style: Vivid, Kontrast +2, Doygunluk −1, Keskinlik +1 → çekim | Canlı görüntü değişir. EXIF: Creative Style=Vivid, Contrast +2, Saturation −1, Sharpness +1 | Ekran, EXIF |
| U-3.3 | A0, A5 | WB = color-temp, Renk sıcaklığı 3200K → çekim | Görüntü maviye kayar; EXIF'te WB Color Temperature 3200K | EXIF |
| U-3.4 ⚠ | A0, A5 | WB kaydırma A-B +3, G-M −2 → çekin, ardından **kameranın** WB menüsünü açın | EXIF'te WB fine-tune/shift +3/−2. **Kontrol:** kamera menüsündeki A-B/G-M değeri de aynı mı? Değilse `white-balance-shift-*` anahtarlarına geçilecek (README ⚠5) | EXIF, kamera menüsü |
| U-3.5 | A0, A5 | Picture Effect = Toy Camera → çekim | Canlı görüntüde ve JPEG'de efekt var. Menüde "Creative Style yok sayılır" ipucu görünür | Ekran, JPEG |
| U-3.6 ⚠ | A0, A5 | Recipe → "Efekt ayarları" (Toy Camera açıkken): ton seçenekleri (normal/cool/warm/green/magenta) → çekim | Sadece gövdenin bildirdiği seçenekler listelenir; JPEG tonu değişir (README ⚠9) | Ekran, JPEG |
| U-3.7 | A0, A5 | Picture Effect'i Kapalı yapın, "Efekt ayarları"na bakın | Öğe devre dışı (efekt yokken ayar yok) | Ekran |
| U-3.8 | A0, A5 | DRO = Auto, sonra DRO seviyesi Lv3 → çekim | EXIF'te DRO Lv3 | EXIF |
| U-3.9 ⚠ | A0, A5 | Mod kadranı **P** veya **A**. Pozlama telafisi +1.0 EV → çekim | Gösterim "+1.0 EV" (3'er adım). Görüntü 1 stop daha parlak; EXIF ExposureCompensation +1. M modunda etkisiz olduğuna dair not görünür | Ekran, EXIF |
| U-3.10 ⚠ | A0, A5 | Renk derinliği → Kırmızı +4, Mavi −4 → kırmızı ve mavi nesne çekin | Yalnızca gövdenin bildirdiği kanallar listelenir. Kırmızı daha yoğun, mavi daha soluk (README ⚠9) | Ekran, JPEG |
| U-3.11 | L, A0, A5 | Recipe ayarlarını değiştirin, Çıkışta ayarlar = **Geri yükle** (varsayılan), çıkın | Kamera menüsünde Creative Style, WB, efekt, DRO, EV **başlangıçtaki** değerlerine dönmüş (hazırlıktaki fotoğrafla karşılaştırın) | Kamera menüsü |
| U-3.12 | A0, A5 | Uygulama açıkken **ISO'yu kameradan** değiştirin, Recipe'de bir şey değiştirin, çıkın | Recipe ayarları geri döner, **ISO sizin seçtiğiniz değerde kalır** (yalnızca bizim yazdığımız anahtarlar geri yüklenir) | Kamera menüsü |
| U-3.13 | A0, A5 | Çıkışta ayarlar = **Kalıcı bırak**, değiştirin, çıkın; kamerayı kapatıp açın | Ayarlar kamerada kalır, kapama-açmadan sonra da kalıcı | Kamera menüsü |
| U-3.14 | L | Recipe değiştirin, `adb shell am force-stop pmca.superapp` ile çökmeyi taklit edin, tekrar açın | Açılışta "Önceki oturum geri yüklendi (n ayar)" bildirimi; değerler başlangıç hâlinde | Ekran, logcat |
| U-3.15 | A0, A5 | Recipe değiştirin, uygulama açıkken **pili çıkarın**. Pili takın, kamerayı açın: önce kamera menüsüne bakın, sonra Super App'i açıp çıkın | Uygulama açılınca yedekten geri yükler, çıkışta ayarlar başlangıç hâline döner. (Pil çıkınca kamera ara değerleri saklamış olabilir; kurtarmanın bunu düzelttiğini doğrulayın) | Kamera menüsü |
| U-3.16 ⚠ | A0, A5 | Gövdenin desteklemediği bir değer gönderilirse (ör. A0'da Pro Color yok) | Uygulama çökmez; "Kamera reddetti: …" ya da "Değiştirilemedi" bildirimi gelir, diğer ayarlar yine yazılır (README ⚠7) | Ekran |

## 4. Profiller

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-4.1 | L, A0, A5 | Recipe'yi ayarlayın → "Profil olarak kaydet" | "Kaydedildi: …" bildirimi; Profiller listesinde görünür | Ekran |
| U-4.2 | L, A0, A5 | Recipe'yi değiştirin → Profiller → kaydedileni seçip ● | "Yüklendi: …"; Recipe değerleri kaydedilen hâle döner; canlı görüntü değişir | Ekran |
| U-4.3 | L, A0, A5 | Profilde sağ ok → "Şu anki ayarlarla güncelle", sonra "Sil" | "Güncellendi" / "Silindi: …"; liste güncellenir | Ekran |
| U-4.4 | L, A0, A5 | Profiller → başlangıç tariflerini ekle ("Yumuşak Negatif", "Soğuk Krom", "Sıcak Portre", "Sert Mono", "Sıfırla (Standart)"); her birini yükleyip çekim yapın | Hepsi yüklenir. Gövdenin desteklemediği değerler sessizce atılır, uygulama çökmez | Ekran, JPEG |
| U-4.5 | L, A0, A5 | Uygulamayı kapatıp açın | Profiller duruyor (`files/profiles.txt`) | Ekran |
| U-4.6 | A0 → A5 | (Bilgi) Aynı profilin iki gövdede verdiği sonucu karşılaştırın | Benzer renk; farklar not edilir | JPEG |

## 5. Sekans modları

**Genel kurallar (her sekansta kontrol edilir):** HUD'da büyük ilerleme yazısı ("kare n/N", kalan süre);
**MENU, ● veya Sil** sekansı durdurur ("Durduruldu"); sekans sırasında otomatik kapanma devreye girmez;
sekans bitince resim önizleme süresi eski hâline döner ve kameranın deklanşörü tekrar çalışır.

### 5.1 Interval / time-lapse

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-5.1.1 | L | Interval: Yazılım, aralık 2 sn, 10 kare, başlat | 10 kare, ~2 sn aralık; logcat'te FakeCam çekim satırları; zaman damgaları kaymıyor (mutlak takvim) | Logcat |
| U-5.1.2 | A0, A5 | Yazılım, aralık 5 sn, 20 kare | Karta 20 kare. Dosya zaman damgaları arasında 5 sn (±1) fark var, birikmeli kayma yok | Kart, EXIF DateTimeOriginal |
| U-5.1.3 | A0, A5 | Aralık 1 sn (pozlamadan ve yazmadan kısa) | Kareler atlanmaz ya da sıra bozulmaz; yetişemezse bir sonraki zamana geçer, çökmez | Kart, ekran |
| U-5.1.4 | A0, A5 | Sınırsız kare, 3. karede MENU | "Durduruldu"; kamera normal duruma döner | Ekran |
| U-5.1.5 | L (`fake6500`) | Interval: Dahili | Dahili yol kullanılır; aralık gövdenin desteklediği en yakın değere yuvarlanır | Logcat |
| U-5.1.6 ⚠ | A5 | Interval: Dahili, aralık 2 sn, 10 kare | `setIntervalRecTime` → `setIntervalRecMode(true)` → `startIntervalRec` sırası çalışır; callback ile ilerleme gelir; 10 kare (README ⚠2) | Ekran, kart |
| U-5.1.7 | A0 | Interval menüsünde "Dahili" seçeneği | A0'da görünmez ya da "gövde desteklemiyor" der | Ekran |
| U-5.1.8 | A0, A5 | 30 dk'lık interval, ekran kapalı/açık | Otomatik kapanma yok; pil ve ısı gözlemi not edilir | Gözlem |

### 5.2 Focus stack

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-5.2.1 | L | Focus stack: 10 kare, adım 3, yakından uzağa | Logcat'te her kare için odak kaydırma + çekim | Logcat |
| U-5.2.2 | A5 | Elektronik odaklı bir lensle (kit lens) 15 kare, "Başlarken MF'ye al" açık | Kareler arasında odak düzlemi kayıyor; kart'ta 15 kare | Kart (kareleri karşılaştırın) |
| U-5.2.3 | A5 | Çok sayıda kare ile lens sonuna dayanma | Lens sonuna gelince o kareden sonra durur ve normal biter, çökmez | Ekran |
| U-5.2.4 | A5 | Manuel (elektroniksiz) lens | Hata mesajı ya da kontrollü bitiş; donma yok | Ekran |
| U-5.2.5 | A0 | Kök menüde "Focus stack"e, Astro'da "Sonsuza odakla"ya bakın | Focus stack "gövde desteklemiyor" der, Sonsuza odakla görünmez. `shiftFocusPosition` a6000'i donduruyor (06 §1.1); a6000 bilinçli olarak kapalı. Cihaz bilgisi → "Focus shift" satırı gövdenin ham cevabını gösterir, not edin | Ekran |

### 5.3 Bracket

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-5.3.1 | L | Bracket: EV yöntemi, 5 kare, 1 EV adım | Sıra 0, −1, +1, −2, +2; bitince taban EV geri yüklenir | Logcat |
| U-5.3.2 | A0, A5 | P/A modunda EV yöntemi, 5 kare | 5 kare, parlaklık sırası 0, −1, +1, −2, +2; bitince EV başlangıç değerinde | EXIF ExposureCompensation |
| U-5.3.3 ⚠ | A0, A5 | M modunda enstantane yöntemi (taban 1/60), 5 kare, 1 EV | Enstantaneler 1/60, 1/125, 1/30, 1/250, 1/15 (ya da tam tersi işaret). **İşaret** doğru mu? (README ⚠3). Bitince 1/60'a döner | EXIF ExposureTime |
| U-5.3.4 | A0, A5 | Enstantane BULB iken enstantane yöntemi | "BULB'da enstantane bracket olmaz" uyarısı, başlamaz | Ekran |

### 5.4 Bulb zamanlayıcı

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-5.4.1 | L | Bulb: enstantane öğesini BULB'a getirin, 10 sn, 2 tekrar, 5 sn ara | 2 pozlama; logcat'te başla/bitir zamanları | Logcat |
| U-5.4.2 | A0, A5 | M modu değilken ya da enstantane BULB değilken başlat | "Önce enstantaneyi BULB yapın (M modu)"; başlamaz | Ekran |
| U-5.4.3 ⚠ | A0, A5 | M + BULB, pozlama 8 sn, 1 kare, karanlık sahne | Deklanşör 8 sn açık kalır (ses ile kontrol), JPEG'de ExposureTime ≈ 8 sn (README ⚠1) | EXIF ExposureTime, ses |
| U-5.4.4 ⚠ | A0, A5 | Pozlama 60 sn | Doğru kapanır; NR (uzun pozlama gürültü azaltma) süresi beklenir, sonra uygulama hazır | EXIF, ekran |
| U-5.4.5 | A0, A5 | Bulb sırasında MENU | Pozlama hemen kapanır ("Durduruldu"); kare yazılır ya da atılır, kamera kilitlenmez | Ekran, kart |
| U-5.4.6 ⚠ | A0, A5 | Herhangi bir sekans başlamadan hemen önce | `getInhibitionInfo()` boştayken 0; gereksiz bekleme yok (README ⚠4) | İlk karenin gecikmesi |

## 6. HUD (Ekran)

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-6.1 | L, A0, A5 | Ekran (HUD) → Izgara, Çerçeve, Histogram | Izgara üçte bir çizgileri; çerçeveler doğru oranda maskelenir; histogram canlı görüntüyle değişir | Ekran |
| U-6.2 | A0, A5 | Histogram açıkken kamerayı aydınlık/karanlık sahneye çevirin | Histogram sağa/sola kayar (gerçek `AnalizedData.hist`) | Ekran |
| U-6.3 | L, A0, A5 | "Kırmızı gece arayüzü" açık | Menü ve HUD kırmızı tonlarında | Ekran |
| U-6.4 | A0, A5 | Vizöre bakın (EVF) | HUD ve menü EVF'de de görünür, oranlar bozuk değil | EVF |
| U-6.5 | L, A0, A5 | Ayarları değiştirip uygulamayı kapatıp açın | Izgara/çerçeve/gece modu hatırlanır | Ekran |

## 7. Temiz HDMI çıkışı

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-7.1 | L | Temiz HDMI → Şimdi başlat (Yöntem: Tüm ekranlar) | HUD, menü ve bildirimler kaybolur; yalnızca sahte önizleme. Ok tuşları bir şey yapmaz; MENU/●/Sil çıkar ve her şey geri gelir | Ekran |
| U-7.2 | L | "HDMI takılınca otomatik" açık, H tuşu (tak), sonra tekrar H (çıkar) | Takınca temiz mod başlar, çıkarınca biter. Cihaz bilgisi / Temiz HDMI sayfasında HDMI "bağlı"/"bağlı değil" | Ekran |
| U-7.3 | H (A0, A5) | HDMI kablosunu takın, Temiz HDMI → Şimdi başlat (Tüm ekranlar) | Monitörde/OBS'te **yalnızca canlı görüntü**: uygulama grafiği yok. Kamera kendi OSD'sini de çizmiyor (gerekirse kameranın HDMI Bilgi Gösterimi = Kapalı yapılır, not edin) | Monitör/OBS |
| U-7.4 | H (A0, A5) | Otomatik açık, uygulama açıkken kabloyu takıp çıkarın | Takınca temiz mod; çıkarınca menü geri gelir; çökme yok | Ekran, monitör |
| U-7.5 ⚠ | H (A0, A5) | Yöntem: "Sadece HDMI (⚠)", başlat | **Monitörde** OSD yok, **gövde ekranında** menü/HUD kullanılabilir. Çalışmazsa uygulama "Tüm ekranlar"a düşer ve bildirir. Çıkışta monitörde OSD geri gelir (README ⚠8) | Monitör + gövde ekranı |
| U-7.6 | H (A0, A5) | Temiz modda 30 dk bekleyin | Otomatik kapanma yok (APO kapatıldı). Çıkınca APO tekrar açılır (U-1.7 ile kontrol) | Gözlem |
| U-7.7 | H (A0, A5) | Temiz modda deklanşöre yarım/tam basın, video kaydı (kamera izin veriyorsa) | Odak ve çekim çalışır; monitördeki görüntü bozulmaz | Monitör |
| U-7.8 | H (A0, A5) | Temiz moddayken bir sekans (ör. interval) çalışıyor olsun | Sekans devam eder; durdurma tuşları sekansı durdurur (temiz moddan önce sekansın durdurması gelir) | Ekran |

## 8. LUT analizi (laptop)

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-8.1 | J | `python3 app/tools/lut_fit.py --selftest` | "lut_fit selftest ok" + contrast>0, saturation<0, A-B>0, EV>0 | Terminal |
| U-8.2 | Laptop | Bilinen bir `.cube` (ör. sıcak bir film LUT'u) ile `lut_fit.py film.cube` | JSON: `layer1` değerleri Sony aralıklarında (kontrast/doygunluk ±3, renk derinliği/WB ±7, EV ±15 üçte bir). Sıcak LUT → A-B pozitif | Terminal |
| U-8.3 ⚠ | A0/A5 + laptop | Kalibrasyon: bir renk kartını her ayar ±1 iken çekin; `lut_fit` ölçümüyle karşılaştırın | `SCALE_*` katsayıları güncellenir (README ⚠10, 02 §5 adım 4) | JPEG + script |
| U-8.4 | Laptop | APK içeriğini listeleyin: `unzip -l app/build/superapp.apk` | İçinde `.cube`/`.png` LUT ya da G'MIC dosyası yok | Terminal |
| U-8.5 ⚠ | A0/A5 | WB işaret yönü: A-B'yi +3, sonra G-M'yi +3 yapıp gri karta çekin | A-B + → amber (lut_fit ile aynı). G-M + yönü not edilir. lut_fit'te + yeşil, FakePreviewView'da + macenta: hangisi yanlışsa düzeltilir | JPEG + script |
| U-8.6 ⚠ | A0/A5 + laptop | Film tarifleri (02 §6): aynı sahneyi "Anlık (yumuşak)", "Polaroid sıcak", "Portre filmi", "Gece mono" ile JPEG çekin. Laptopta aynı sahnenin Standart JPEG'ine ilgili HaldCLUT'u uygulayın, ΔE'yi karşılaştırın | Yön tutuyor (FP-100C: sarı/yeşil canlı, mavi bastırılmış, parlak). Sapmaya göre `SCALE_*`/`STYLES` ve tarif değerleri güncellenir | JPEG + script |
| U-8.7 | A0/A5 | "Anlık (vinyetli, JPEG)" yükleyin; önce JPEG, sonra RAW+JPEG çekin | Listede "(JPEG)" görünür. JPEG'de vinyet var, RAW+JPEG'de efekt düşer (bilinen kural) | Ekran, dosya |

## 9. Sağlamlık ve güvenlik

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-9.1 | A0, A5 | Uygulama açıkken Oynat tuşu, ardından geri dönüş | Kamera düzgün geri bağlanır ya da uygulama temiz kapanır; siyah ekran yok | Ekran |
| U-9.2 | A0, A5 | Kart yokken / kart doluyken sekans başlatın | Çökmez; "çekim hatası" ile durur ya da yeniden dener | Ekran |
| U-9.3 | A0, A5 | Sekans çalışırken mod kadranını çevirin | Sekans durur ya da hatayla biter; kamera kilitlenmez | Ekran |
| U-9.4 | A0, A5 | Uygulamayı 10 kez arka arkaya açıp kapatın | Her seferinde canlı görüntü gelir; ayarlar başlangıç hâline döner | Ekran, menü |
| U-9.5 | Laptop | `unzip -l build/superapp.apk \| grep -i sony` ve `tools/verify.sh` | APK'da `com/sony/scalar` sınıfı yok; imza sadece v1 | Terminal |
| U-9.6 | Kod | (Bilgi) Yasak çağrılar: `ScalarProperties.set*`, `resetAll`, `requestPowerOff`, `changeSignalFrequency`, Media format | `grep -rn` ile kodda hiçbiri yok | Terminal |

---

## 10. Sıralama önerisi

1. **J + L** (kamera gerekmez): U-1.1, 1.2, 2.x, 3.1, 3.14, 4.x, 5.x (L satırları), 6.x, 7.1–7.2, 8.1–8.2, 9.5–9.6.
2. **A0 ilk tur** (Prompt A'daki PMCAINFO analizinden sonra): kurulum → 1.x → 2.x → 3.x → 4.x.
3. **A0 sekanslar** ve ⚠'ler: 5.x (özellikle 5.3.3, 5.4.3), 6.x.
4. **H**: 7.3–7.8.
5. **A5** aynı sıra + 5.1.6 (dahili interval), 2.6 (dokunma), 11.4 (su terazisi).
5b. **§11** (A0 ve A5): 11.1 → 11.2 → 11.3; L satırları 1. adımla birlikte.
6. ⚠ sonuçlarını README "Cihazda doğrulanacaklar" listesine ve `00_on_kontrol.md`'ye işleyin; kod düzeltmesi
   gerekenler için yeni bir oturumda bu belgeyle birlikte ilerleyin.

---

## 11. Şikayetlerden eklenenler (03 §4.1–4.4)

### 11.1 ISO AUTO minimum enstantane

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-11.1.1 | L | Recipe → "ISO AUTO min. enstantane", sol/sağ | "1/60" → "1/250" gibi 1/3 adımlarla değişir; logcat'te `auto-shutter-low-limit` yazımı | Ekran, logcat |
| U-11.1.2 ⚠ | A0, A5 | Mod **A**, ISO AUTO, karanlık iç mekân. Min. enstantaneyi 1/250 yapıp çekin, sonra 1/30 yapıp çekin | 1/250'de enstantane 1/250'den yavaş değil (ISO yükselir); 1/30'da daha yavaş enstantane ve düşük ISO | EXIF ExposureTime, ISO |
| U-11.1.3 ⚠ | A0, A5 | Aynısını **P** modunda | P'de de etkili mi? Not edin | EXIF |
| U-11.1.4 ⚠ | A0, A5 | Kamera menüsündeki "ISO AUTO Min. SS" ile karşılaştırın | Uygulamada 1/250 seçilince kamera menüsünde de 1/250 (ya da en yakını) görünür (README ⚠11) | Kamera menüsü |
| U-11.1.5 | A0, A5 | Değeri değiştirip "Geri yükle" ile çıkın | Kamera menüsündeki değer başlangıçtakine döner | Kamera menüsü |
| U-11.1.6 | L, A0, A5 | Değeri profil olarak kaydedin, değiştirin, profili yükleyin | Değer profildeki hâline döner | Ekran |

### 11.2 Ekranı karart (pil tasarrufu)

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-11.2.1 | L | Interval: "Ekranı karart" açık, 5 sn aralık, 20 kare, başlat | 5 sn sonra ekran siyah; logcat'te çekimler sürüyor | Ekran, logcat |
| U-11.2.2 | L | Karanlıkken bir ok tuşu | Ekran açılır, "Ekran 5 sn açık · pil %NN" bildirimi; **sekans durmaz**. 5 sn sonra tekrar kararır | Ekran, logcat |
| U-11.2.3 | L | Ekran açıkken MENU | Sekans durur, ekran açık kalır | Ekran |
| U-11.2.4 ⚠ | A0, A5 | Aynı akış, LCD'de | Panel gerçekten kapanır (arka ışık dahil), tuşla geri gelir (README ⚠12) | Gözlem |
| U-11.2.5 ⚠ | A0, A5 | Vizöre bakarken başlatın | Vizör kararır; tuşla vizör geri gelir. Sekans bitince göz sensörü normal çalışır (göz çekince LCD'ye geçer) | Gözlem |
| U-11.2.6 | A0, A5 | Karanlıkken sekans biter (kısa interval) | Ekran kendiliğinden açılır, menü görünür | Gözlem |
| U-11.2.7 | A0, A5 | Karanlıkken Oynat tuşu / mod kadranı / pil kapağı (uygulama arka plana geçsin) | Kamera ekranı açık hâlde döner; siyah ekranda kalınmaz | Gözlem |
| U-11.2.8 | H | HDMI bağlıyken "Ekranı karart" ile başlatın | "Ekran karartılamadı (HDMI…)" bildirimi; HDMI görüntüsü kesilmez | Monitör |
| U-11.2.9 | A0, A5 | 30 dk interval, karartma açık ve kapalı (iki ayrı deneme, aynı pil seviyesinden) | Karartmalı denemede pil yüzdesi daha az düşer; farkı not edin | Pil göstergesi |
| U-11.2.10 | L | Karartma açıkken uygulamayı `adb shell am force-stop pmca.superapp` ile öldürün, tekrar açın | Açılışta ekran normal (FakeBackend'de siyah katman yok) | Ekran |

### 11.3 Astro

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-11.3.1 | L | Kök menü → Astro | Lens "16 mm (ham 16)", diyafram "lensten (f/3.5)", NPF ile ~13 s (`13"`); Kural = 500 → ~20.8 s | Ekran |
| U-11.3.2 ⚠ | A0, A5 | 16-50 kit lensle, geniş uçta Astro sayfası; sonra zoomu 50 mm'ye çevirin | "Lens" 16 mm, zoomdan sonra 50 mm. Ham değer mm değilse not edin (README ⚠13). Cihaz bilgisi → "Odak uzaklığı (ham)", "Diyafram (×100)" | Ekran |
| U-11.3.3 | A0, A5 | Manuel (elektroniksiz) lens takın | "odak yok"; "Odak uzaklığı" elle 14 mm seçilince süre hesaplanır | Ekran |
| U-11.3.4 ⚠ | A0, A5 | "Sonsuza odakla" | Odak MF'ye geçer, uzak uca gider; canlı görüntüyü büyütüp yıldız / uzak ışıkla kontrol edin (lens ∞'u geçebilir) (README ⚠15). Çıkışta odak modu geri yüklenir | Canlı görüntü, kamera menüsü |
| U-11.3.5 | L, A0, A5 | Süre ≥ 5 s iken "Bulb'a aktar" | Bulb sayfası açılır, pozlama süresi hesaplanan sürenin altındaki en yakın değer | Ekran |
| U-11.3.6 ⚠ | A0, A5 | M modunda, enstantane 1/60 iken "Interval'a aktar" | Enstantane hesaplanan değere (ör. 13") gelir, Interval aralığı ≥ enstantane + 2 s; Interval sayfası açılır. Yön ters giderse (1/4000'e) not edin (README ⚠3) | Ekran, kamera |
| U-11.3.7 | A0, A5 | Enstantane BULB iken "Interval'a aktar" | "Enstantaneyi M modunda BULB dışı bir değere alın" | Ekran |
| U-11.3.8 | A0, A5 | Gece gökyüzü, 14–16 mm, NPF süresiyle çekim | 100 % büyütmede yıldızlar nokta (iz yok ya da çok kısa) | JPEG/RAW |

### 11.4 Su terazisi (yalnızca a6500)

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-11.4.1 | L (`fake6500`) | Ekran (HUD) → "Su terazisi" açık; 9 ve 0 tuşları | Yatay çizgi eğilir; 0° (±1°) iken yeşil | Ekran |
| U-11.4.2 | L (a6000 gibi), A0 | Ekran (HUD) sayfası | "Su terazisi" seçeneği yok; Cihaz bilgisi "hayır" | Ekran |
| U-11.4.3 ⚠ | A5 | Kamerayı sağa ve sola yatırın | Çizgi doğru yönde ve doğru açıda eğilir. Cihaz bilgisi "ham" değeriyle açıyı karşılaştırın (README ⚠16). Kameranın kendi su terazisiyle aynı anda yeşil olmalı | Ekran |
| U-11.4.4 | A5 | Dikey tutuş | Davranışı not edin (roll ekseni) | Gözlem |

## 12. P0 korumaları (06 §1, 0.3.0)

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-12.1 | J | `./build.sh test` | `testBodyQuirks`, `testUnknownKeyLog`, `testRawOnlyGuard*` geçer | Terminal |
| U-12.2 | A0 | Cihaz bilgisi | "Focus shift: hayır" (gövde evet derse "(gövde: evet, a6000 kapısı)"), "Focus drive param" ve "Kalite (storage-fmt)" satırlarını not edin. Bunlar kapalı döngü odak (06 §2.3) için girdi | Ekran, fotoğraf |
| U-12.3 | A0 | Kamera menüsünde Kalite = **RAW**. Super App → Interval → Başlat | Çekim başlamadan "Kalite: yalnız RAW" sayfası açılır, imleç "RAW+JPEG'e geç ve başlat"ta | Ekran |
| U-12.4 | A0 | U-12.3'te "RAW+JPEG'e geç ve başlat" | Interval başlar, kartta RAW+JPEG çiftleri. Çıkıştan sonra kamera menüsünde Kalite yeniden **RAW** (SessionGuard) | Kart, kamera menüsü |
| U-12.5 | A0 | U-12.3'te "Vazgeç" | Hiç çekim yok, kalite RAW kalır | Kart, kamera menüsü |
| U-12.6 ⚠ | A0 | U-12.3'te "Yine de başlat", 5 kare (riski kabul ederek, kartta önemli dosya yokken) | **Bilgi toplamak için:** kamera yeniden başlıyor mu? Recipe Lab #100 `Camera.takePicture` yolunda görülmüş, bizim `burstableTakePicture` yolumuzda kanıtlanmadı. Sonuca göre "Yine de" seçeneği kalır ya da kaldırılır | Gözlem |
| U-12.7 | A5 | Kalite RAW, Interval → Başlat | Soru sayfası **çıkmaz** (koruma yalnızca a6000) | Ekran |
| U-12.8 | A0, A5 | Uygulama açıkken eşlenmemiş tuşlara basın (ör. AF/MF, Fn dışı tuşlar, ön tekerlek, gimbal bağlıysa gimbal deklanşör/kayıt/zoom tuşları). Sonra Cihaz bilgisi → "Tanınmayan tuşlar" | Her tuş `scan=… code=… ×n` olarak listelenir; `adb logcat -s SuperApp` varsa "unknown key" satırları. **Listeyi fotoğraflayın:** gimbal eşlemesi (06 §3) bu kodlarla yapılacak | Ekran, logcat |
| U-12.9 ⚠ | A5 (+A0) | Gimbal (Weebill 3S) USB ile bağlı, kamerada USB Connection = PC Remote. Super App'i açın; sonra gimbal deklanşörüne basın; bir Interval sırasında da basın | Gözlem: uygulama açılıyor mu, gimbal tuşu U-12.8 listesine düşüyor mu, kameranın kendi çekimini mi tetikliyor, sekansı bozuyor mu | Gözlem, ekran |

## 13. Holy Grail (Interval, pmca-timelapse rampası, 0.3.0)

Ön koşul: mod kadranı **M**, ISO **sabit** (AUTO'da yalnız enstantane kayar), Yöntem = Yazılım.

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-13.1 | J | `./build.sh test` | `ExposureRampTest` + `RampControllerTest` (32, referanstan alınan testler) ve `testHolyGrail*` geçer | Terminal |
| U-13.2 | L | Interval: aralık 10 sn, sınırsız, Holy Grail Açık → Başlat. 10 dk izleyin | Sahte sahne dakikada 0,5 EV kararır. İlerleme satırında "HG 1/60 ISO 100", sonra enstantane 1/3'er adımla uzar, 5"'ye gelince ISO artar. `adb logcat -s FakeCam` | Ekran, logcat |
| U-13.3 ⚠ | A0, A5 | M, ISO 100, 1/60. Holy Grail Açık, aralık 5 sn. Lensi elle kapatın / açın (ya da ışığı kısın) | **Doğrulanacak:** ölçüm geliyor mu ("HG: gövde ölçüm göndermiyor" çıkmamalı), işaret doğru mu (karanlıkta enstantane **uzamalı**). Ters giderse `onEVRange` işareti çevrilecek | Ekran |
| U-13.4 ⚠ | A0, A5 | Gerçek gün batımı, aralık 10 sn, 60–90 dk | Kareler arasında parlaklık sıçraması ≤ 1/3 EV; enstantane aralığın yarısını geçmez; ISO yalnız enstantane sınırdayken artar; maks. ISO'yu geçmez | Kart (kareleri sıralı izleyin) |
| U-13.5 | A0, A5 | U-13.4'ten sonra uygulamadan çıkın (Geri yükle) | ISO başlangıç değerine döner. Enstantane **dönmez** (gövdenin `adjustShutterSpeed` ile kaydırıldı); not edin | Kamera menüsü |
| U-13.6 | A0, A5 | ISO AUTO ile Holy Grail | Çökme yok; ilerlemede "ISO AUTO", yalnız enstantane kayar | Ekran |

## 14. Interval: başlangıç saati, uzun pozlama NR, LOG.CSV (0.3.0)

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-14.1 | J | `./build.sh test` | `LenrGuardTest`, `StartTimeTest`, `WallClockTest`, `ShotLogCsvTest` ve `testIntervalStarts*`, `testLenr*`, `testCsv*` geçer | Terminal |
| U-14.2 ⚠ | A0, A5 | Cihaz bilgisi yok; Interval → Başlangıç saati: ● | Değer kamera saatinden ≥5 dk sonraki 5'in katı (ör. saat 14:02 → 14:10). **Kamera saati doğru mu?** (`TimeUtil` okuması; yanlışsa logcat'te "camera clock unavailable") | Ekran, kamera saati |
| U-14.3 ⚠ | A0, A5 | Başlangıç saati = şimdi + 5 dk, 5 kare, Başlat | İlerlemede "başlangıç hh:mm"; ilk kare o dakikada (EXIF saati) | Kart, EXIF |
| U-14.4 ⚠ | A0, A5 | Kamera menüsünde Uzun pozlama NR **Açık**. M, 2", aralık 3 sn, 5 kare, "Uzun pozlama NR = Koşuda kapat" | "NR bu koşu için kapatıldı"; 5 kare kaçmadan; bitince kamera menüsünde NR yine **Açık** | Kart, kamera menüsü |
| U-14.5 ⚠ | A0, A5 | U-14.4, ama "Dokunma" | "aralık 5 sn yapıldı"; kareler 5 sn arayla, her biri NR ile | Kart, EXIF |
| U-14.6 ⚠ | A0, A5 | Çekim günlüğü Açık, aralık 2 sn, 30 kare | **Kritik:** 30 karenin hepsi kartta (açık dosya sorunu olmamalı). Kartta `DARKROOM/LOG.CSV`: sütun başlığı, `# run_id=` satırları, her kare için FIRE + SLOT_DONE | Kart (PC'de açın) |
| U-14.7 | A0, A5 | U-14.6'daki CSV'yi pmca-timelapse `tools/analyze_log.py` ile okuyun | Araç dosyayı hatasız okur | Laptop |

## 15. Tanılama dökümü (0.3.0) — cihaz oturumunun ilk adımı

| ID | Ortam | Adımlar | Beklenen | Nereden |
|---|---|---|---|---|
| U-15.1 | L | Cihaz bilgisi → Tanılama dökümü kaydet | "Kaydedildi: …/DARKROOM/CAPS-….TXT"; dosyada "Darkroom view" ve FakeBackend parametreleri | `adb pull`, ekran |
| U-15.2 ⚠ | A0, A5 | Aynısı, **ilk iş olarak** (önemli dosyası olmayan kartla) | Dosya "== end" ile biter. Kamera donarsa/yeniden başlarsa: son satırdaki çağrı adı suçludur; bildirin, o getter dışlanacak | Kart (PC) |
| U-15.3 | A0, A5 | Dosyayı repoya `docs/camera-sessions/<gövde>-<tarih>/` altına koyun | Açık ⚠ soruların çoğu buradan yanıtlanır: focus-drive, storage-fmt değerleri, ISO listesi, LENR, ISV tuş kodları, CameraSequence / DeviceBuffer varlığı (canlı kare, madde 4) | Repo |
