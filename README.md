# Super App: Sony a6000 + a6500 için tek APK

Sony a6000 ve a6500 (PlayMemories Camera Apps / OpenMemories) için tek bir uygulama: film tarifleri ve profiller,
interval, focus stack, bracket, bulb zamanlayıcı, astro yardımcısı, temiz HDMI, HUD (ızgara, çerçeve, histogram,
su terazisi). Kullanıcıların a6xxx'te eksik bulduğu özellikler: `03_kullanici_sikayetleri.md`.

> **Durum:** 0.2.0. Kod ve JVM testleri hazır; **kamerada henüz denenmedi**. Kamera gelince cihaz doğrulaması
> (DEVAM_PROMPT.md Prompt A) ve UAT (`04_uat_senaryolari.md`) yapılacak. ⚠ işaretli her şey cihazda doğrulanmayı bekliyor.

## Sürümler

| | Sürüm |
|---|---|
| Super App | **0.2.0** (`VERSION`, versionCode 2). Geçmiş: `CHANGELOG.md` |
| Paket | `pmca.superapp` |
| a6000 | firmware 3.21, Android 2.3.7 / API 10, kurulum `pmca-console install` |
| a6500 | firmware 1.06, Android 4.1.2 / API 16, kurulum `pmca-console updatershell` (00_on_kontrol.md §4) |
| APK | minSdk 10, targetSdk 10, yalnızca v1 imza, ~77 KiB |
| Derleme araçları | OpenJDK 17, Android build-tools 36.1.0, platform android-36 (yalnızca `api-versions.xml` / `android.jar` için) |
| Sony API | `rea-datas/sdk/scalar-common-stub.jar` (compileOnly), a6500'e özgü çağrılar `ScalarCompat` ile |

## Hızlı başlangıç

```sh
cd app
./build.sh test      # JVM testleri + derleme + doğrulama → build/superapp.apk ve build/superapp-<sürüm>.apk
```

İmza anahtarı `app/keys/superapp.keystore` ilk derlemede üretilir ve **repoya girmez**. Ayrıca yedekleyin: başka
anahtarla imzalanan güncelleme kurulu sürümün üstüne yazılmaz. Ayrıntılar, laptopta test (FakeBackend + klavye),
kameraya kurulum ve cihazda doğrulanacaklar: [app/README.md](app/README.md).

## Belgeler

| Dosya | İçerik |
|---|---|
| [idea.md](idea.md) | Özellik fikirleri |
| [00_on_kontrol.md](00_on_kontrol.md) | Fizibilite, mimari (§3), a6500 kurulumu (§4), derleme hattı (§6), durum (§8) |
| [02_tarifler_ve_renk.md](02_tarifler_ve_renk.md) | Tarifler, renk katmanları, LUT analizi |
| [03_kullanici_sikayetleri.md](03_kullanici_sikayetleri.md) | Kullanıcı şikayetleri ve karşılıkları, backlog |
| [04_uat_senaryolari.md](04_uat_senaryolari.md) | Kabul testi senaryoları (laptop, a6000, a6500, HDMI) |
| [05_referans_repolar.md](05_referans_repolar.md) | GitHub referans repo analizi: varsayım düzeltmeleri, öncelikli iş listesi (P0–P3), lisanslar |
| [06_kod_alim_plani.md](06_kod_alim_plani.md) | Referans kodlardan modül modül alım planı, yeni P0 (a6000 focus drive), Weebill 3S gimbal |
| [DEVAM_PROMPT.md](DEVAM_PROMPT.md) | Sonraki oturumlar için hazır komutlar (A: cihaz, C/C2: tarifler, D: şikayetler) |
| [rea-datas/](rea-datas/) | Firmware analizinden çıkan API haritaları, stub, ScalarCompat, pmca-info |
| [app/NOTICE.md](app/NOTICE.md) | Üçüncü taraf atıfları (MIT) |

## Klasörler

```
app/          uygulama: src/, test/, tools/ (apicheck, verify, lut_fit), build.sh
rea-datas/    firmware'den çıkarılan API verisi ve araçları, compat kaynakları
refs/         referans repolar (repoya girmez; app/NOTICE.md'deki adreslerden klonlanır)
```

## Lisans ve güvenlik

- Kod bu projenindir; MIT lisanslı projelerden alınan parçalar `app/NOTICE.md`'de. Recipe Lab (GPL-3) kodu kullanılmaz.
- LUT dosyaları repoya ve APK'ya girmez; yalnızca laptopta analiz edilir, repoda sadece sayısal özet (`app/tools/lut_results/`).
- Uygulama firmware'e yazmaz; `ScalarProperties.set*`, `resetAll`, `requestPowerOff`, format gibi çağrılar kodda yoktur.
  Kameraya yazılan her ayar çıkışta geri yüklenir (SessionGuard).
