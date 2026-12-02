# a6xxx Kullanıcı Şikayetleri ve Super App Karşılaştırması (2026-12-02)

Bu belge a6xxx serisi kullanıcılarının dile getirdiği eksikleri ve topluluğun bunlara bulduğu çözümleri toplar,
Super App'in ([app/](app/)) bunlardan hangilerini karşıladığını değerlendirir. Sonraki işin backlog'u §4'te.
Devam etmek için: [DEVAM_PROMPT.md](DEVAM_PROMPT.md), Prompt D.

Belgede iki tür bilgi var: **Kaynak** işaretli olanlar web araştırmasından gelir, **Firmware** işaretli olanlar
`rea-datas/maps/fw_*.norm` ile `pkeys_*.tsv` üzerinde grep ile doğrulandı.

---

## 1. Kapsam: hangi gövde APK alabiliyor

| Gövde | PMCA / APK | Not |
|---|---|---|
| a6000, a6300, a6500 | ✅ | OpenMemories-Tweak de çalışıyor. Super App'in hedefi a6000 ve a6500 |
| a6100, a6400, a6600, a6700 | ❌ | PMCA yok. Tweak kurulmuyor (MTP 0x2006 hatası). Sadece service mode ile ayar yaması yapılabiliyor (dil kilidi, 30 dakika sınırı) |

Sonuç: serinin yarısında hiçbir şikayet APK ile çözülemez.

---

## 2. Kullanıcı şikayetleri ve topluluğun çözümleri

| # | Şikayet | Gövde | Topluluğun çözümü | Kaynak |
|---|---|---|---|---|
| 1 | Pil ömrü kısa (CIPA 360 kare; 4K'da yaklaşık 1 saat) | Tümü | Yedek pil, dummy pil + AC-PW20, powerbank | 4kshooters, DPReview, docodethatmatters |
| 2 | Dahili intervalometre yok. Sony Time-lapse uygulaması ücretliydi ve kapandı (ücretli satış 30.09.2023'te, tüm indirmeler 31.08.2025'te bitti) | a6000, a6300, a6500 | Internet Archive'dan eski APK, OpenMemories TimeLapse (yalnızca a6300'de denenmiş), timelapse-sony (telefon, Wi-Fi), Alpha-Fairy (M5StickC kumanda), kablolu kumanda | Sony duyurusu, docodethatmatters, 4kshooters |
| 3 | Focus stacking / bracketing yok | Tümü | Alpha-Fairy, Camrote (iOS, ücretli). Çalışan bir PMCA uygulaması doğrulanamadı | SonyAlphaRumors, Camrote |
| 4 | Bulb zamanlayıcı yok | a6000, a6500 | BetterManual (bakımı bırakılmış, a5100 için yazılmış), kumanda | BetterManual README |
| 5 | Picture Profile ve film görünümü yok | a6000 | Recipe Lab (GPL-3) | SonyAlphaRumors |
| 6 | Aynı anda tek PMCA uygulaması çalışıyor: tarif açıkken time-lapse ya da bracket çekilemiyor | PMCA gövdeleri | Yok | idea.md |
| 7 | MR'de yalnızca 3 hafıza yuvası var | a6000 | Yok | idea.md |
| 8 | Auto ISO'nun enstantane eşiği sabit (1/odak uzaklığı ya da 1/60) ve değiştirilemiyor | a6000 | S modu ya da M + Auto ISO; BetterManual | DPReview |
| 9 | 30 dakika kayıt sınırı, bölge kilitli dil menüsü, NTSC uyarısı | a6000, a6300, a6500 (a6400 service mode ile) | OpenMemories-Tweak | Tweak README, docodethatmatters |
| 10 | Aşırı ısınma ve kayıt ortasında kapanma (4K) | a6300, a6500 | "Auto Pwr OFF Temp: High", ekranı gövdeden açmak, harici kayıt cihazı | 4kshooters, SAR |
| 11 | Rolling shutter (4K) | a6300, a6500 | Premiere Pro'da Rolling Shutter Repair | 4kshooters |
| 12 | Küçük 16:9 ekran güneşte görünmüyor; göz sensörü ekranı karartıyor | Tümü | Harici monitör | 4kshooters, DPReview |
| 13 | Su terazisi yok (NEX-6'da vardı, a6000'den kaldırıldı) | a6000 | Yok | DPReview |
| 14 | Mikrofon ve kulaklık girişi yok, 4K yok, IBIS yok, 8-bit 4:2:0 kayıt, S-Log yok | a6000 | Donanım sınırı | Gizmodo, RTINGS, DPReview |
| 15 | Seri çekimden sonra 10-20 saniye kilitlenme | a6000 | Donanım sınırı | DPReview |
| 16 | Çekim sırasında USB'den güç alınamıyor | a6000 | Dummy pil | docodethatmatters |
| 17 | Webcam modu yok, Imaging Edge Webcam desteklenmiyor | a6000 | HDMI capture kartı + "HDMI Info Display: Off", PMCA-HDMICam | docodethatmatters |
| 18 | Sessiz deklanşör yok | a6000 | Firmware denemesi var; bir build kamerayı açılmaz hale getirdi, donanım debug ile kurtarıldı | SonyAlphaRumors |
| 19 | Dosya aktarımı yavaş ve kablo gerektiriyor; Wi-Fi uygulaması "Searching Device"da takılıyor | Tümü | pmcaFilesystemServer (pasif HTTP) | DPReview, idea.md |
| 20 | Menüler kalabalık, AF noktası seçmek en az 2 tuşa basmayı gerektiriyor | Tümü | Fn menüsünü, C1 ve C2'yi özelleştirmek | DPReview |

---

## 3. Super App'in karşıladıkları

Kodda var. **Hiçbiri kamerada henüz denenmedi** (bkz. [app/README.md](app/README.md) "Cihazda doğrulanacaklar").

| Şikayet | Super App'teki karşılığı | Durum |
|---|---|---|
| #2 Intervalometre | Interval modu: a6000'de yazılım zamanlayıcı, a6500'de dahili interval (`SequenceModes`) | Kod ✅, cihaz ⚠ |
| #3 Focus stacking | Focus stack modu (`shiftFocusPosition`) | Kod ✅, cihaz ⚠ |
| #4 Bulb zamanlayıcı | Bulb modu (`burstableTakePicture` / `cancelTakePicture`) | Kod ✅, cihaz ⚠: tutma ve bırakma doğrulanmadı |
| Pozlama bracket'i | Bracket modu | Kod ✅, cihaz ⚠ |
| #5 Film görünümü | Recipe: Creative Style, kaydırıcılar, WB, A-B/G-M, Picture Effect ve alt ayarları, DRO | Kod ✅, cihaz ⚠ |
| #6 Tek uygulama kısıtı | Tarif, interval, bracket, stack ve bulb aynı APK'da. **Rakiplerin hiçbirinde yok** | Kod ✅ |
| #7 3 MR yuvası | Profiller: sınırsız ön ayar (`flatten`/`unflatten`) | Kod ✅, cihaz ⚠ |
| Kompozisyon ve gece | HUD: ızgara (C1), çerçeve (C2: 2.39:1, 4:5…), histogram, kırmızı gece arayüzü | Kod ✅ |
| #8 Auto ISO minimum enstantane | Recipe: "ISO AUTO min. enstantane" (`setAutoShutterSpeedLowLimit`, BetterManual tablosu, düzeltilmiş). Profillere girer, çıkışta geri yüklenir | Kod ✅, cihaz ⚠ (README ⚠11) |
| #1 Uzun sekansta pil | Interval / Focus stack / Bulb: "Ekranı karart" (`switchDisplayOutputTo(NONE)`), tuşla 5 sn uyanma + pil yüzdesi, çökmede ekranı açma | Kod ✅, cihaz ⚠ (README ⚠12) |
| Astro modu | Astro sayfası: 500/NPF kuralı, elle odak ve diyafram, sonsuza odakla, Bulb/Interval'a aktarma | Kod ✅, cihaz ⚠ (README ⚠13–15) |
| #13 Su terazisi (a6500) | HUD'da yatay çizgi (`OrientationRollListener`, ScalarCompat); a6000'de gizli | Kod ✅, cihaz ⚠ (README ⚠16) |
| #17 Temiz HDMI | Temiz HDMI sayfası: tüm ekranlar (PMCA-HDMICam yöntemi) / sadece HDMI ⚠, takılınca otomatik | Kod ✅, cihaz ⚠ (README ⚠8) |

Super App'in **yapmaması gerekenler**: #9 Tweak'in işi, tekrar yazılmaz; kurulum rehberinde Tweak önerilir.
#10–#16 donanım sınırı. #18 a6000'de API yok, firmware yaması riskli (a6500'de sessiz deklanşör zaten var).

---

## 4. Backlog: yapılabilir ama eksik (öncelik sırasıyla)

Her madde için firmware'deki API karşılığı kontrol edildi. "Ortak stub'da" demek, metodun
`rea-datas/sdk/scalar-common-stub.jar` içinde olduğu, yani iki gövdede de doğrudan çağrılabildiği anlamına gelir.

§4.1 (Auto ISO min. enstantane), §4.2 (pil tasarrufu), §4.3 (Astro) ve §4.4 (su terazisi) yapıldı; §3'e taşındı.
API notları kodda ve `app/README.md` "Cihazda doğrulanacaklar" 11–16'da.

### 4.5 Wi-Fi ile otomatik yedekleme — şikayet #19 · Değer: orta · Zorluk: yüksek
- 00_on_kontrol.md §2'de ⚠ olarak duruyor. Wi-Fi'nin uygulamadan kullanılabilmesi ve pil etkisi cihazda denenmeli.
  Referans: PMCADemo "Internet" ekranı (`refs/PMCADemo`).

### 4.6 Temiz HDMI — yapıldı (§3)

### 4.7 Ses ve hareket tetikleme · Değer: düşük · Zorluk: yüksek
- a6000'de pratik değil (yalnızca histogram var). a6500'de `YUVPlaneExtractor` ve `AudioRecord` cihaz
  doğrulamasından sonra değerlendirilir.

---

## 5. Kaynaklar

- 4kshooters, a6500'ün altı yaygın sorunu: https://4kshooters.net/2018/02/22/six-common-issues-with-the-sony-a6500-and-how-to-fix-them-right-off-the-bat
- DPReview a6000 incelemesi: https://www.dpreview.com/reviews/sony-alpha-a6000/8
- docodethatmatters, a6000/a6400 araştırması (sayfa kendisinin yapay zekâyla derlendiğini söylüyor; iddialar ipucu olarak alınmalı): https://docodethatmatters.com/sony-a6000-a6400-research/
- SonyAlphaRumors, topluluk hack'leri: https://www.sonyalpharumors.com/and-the-hacking-festival-is-continuing-a7iii-29min-limit-gone-a6000-gets-silent-shutter-and-sony-a1-file-transfer-app/
- OpenMemories-Tweak: https://github.com/ma1co/OpenMemories-Tweak
- Sony, PlayMemories Camera Apps kapanış duyurusu: https://www.sony.ca/en/electronics/support/e-mount-body-ilce-6000-series/articles/00289030
- Gizmodo a6000 incelemesi: https://gizmodo.com/sony-a6000-review-a-solid-mirrorless-camera-thats-a-sm-1563979267
- RTINGS a6000: https://www.rtings.com/camera/reviews/sony/a6000
- a6100 / a6400 / a6600 farkları: https://mirrorlesscomparison.com/?p=16488
- Alpha-Fairy: https://eleccelerator.com/alpha-fairy
- Camrote: https://apps.apple.com/ca/app/camrote/id1408732788
- Yerel: `refs/BetterManual` (MIT), `refs/TimeLapse`, `refs/PMCA-HDMICam`, `refs/PMCADemo`
