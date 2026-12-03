# Darkroom Super App

> [!CAUTION]
> **Uygulama şu an kullanım için risklidir.** Mevcut geliştirmeler tamamlandı ve proje **kamera testleri
> aşamasında**; hiçbir özellik henüz gerçek bir a6000 ya da a6500'de doğrulanmadı. Kamerayı dondurabilir, yeniden
> başlatabilir, ayarlarını değiştirebilir ya da kareleri kaydetmeyebilir. Önemli çekimlerde, değerli verisi olan
> kartla ve tek kameranızla **kullanmayın**. Denemek isterseniz yalnızca boş/yedekli bir kartla, yedek pil hazırken ve
> önce `04_uat_senaryolari.md` §15 (tanılama dökümü) ile başlayın. Sorumluluk kullanıcıdadır.
>
> *Not tested on a camera yet: use at your own risk, never with a card or a shoot you cannot afford to lose.*

**Sony a6000 ve a6500 için tek APK:** film tarifleri, Holy Grail time-lapse, focus stack, bracket, bulb, astro
yardımcısı, temiz HDMI ve HUD. PlayMemories Camera Apps / OpenMemories üzerinde çalışır, kameranın kendi menüsünde
olmayan ya da eksik kalan işleri tek uygulamada toplar.

> **Durum:** 0.3.0 geliştiriliyor (`dev/0.3`). Kod ve JVM testleri hazır, **kamerada henüz denenmedi**. ⚠ işaretli her
> şey cihazda doğrulanmayı bekliyor: cihaz oturumu `DEVAM_PROMPT.md` Prompt A, kabul testleri `04_uat_senaryolari.md`.

<table>
<tr>
<td><img src="docs/img/live.svg" width="320" alt="Canlı görüntü ve HUD"></td>
<td><img src="docs/img/menu.svg" width="320" alt="Ana menü"></td>
<td><img src="docs/img/interval.svg" width="320" alt="Interval ve Holy Grail"></td>
</tr>
<tr>
<td align="center">Canlı görüntü + HUD</td>
<td align="center">Ana menü (MENU)</td>
<td align="center">Interval + Holy Grail</td>
</tr>
<tr>
<td><img src="docs/img/running.svg" width="320" alt="Sekans çalışırken"></td>
<td><img src="docs/img/astro.svg" width="320" alt="Astro, kırmızı gece arayüzü"></td>
<td><img src="docs/img/rawguard.svg" width="320" alt="a6000 RAW-only sorusu"></td>
</tr>
<tr>
<td align="center">Sekans çalışırken</td>
<td align="center">Astro (kırmızı gece arayüzü)</td>
<td align="center">a6000 RAW-only sorusu</td>
</tr>
</table>

<sub>Örnek ekranlar cihaz görüntüsü değildir: `MenuView` / `HudView` ölçüleriyle 640×480 çerçeve tamponu için
çizildi (`app/tools/mkscreens.py`). Değerler örnek. Kamera bu tamponu 16:9 LCD'de yatay gerilmiş gösterir.</sub>

## Menü akışı

```mermaid
flowchart LR
    L["Canlı görüntü<br/>ızgara · çerçeve · histogram"] -- MENU --> M["Ana menü<br/>Darkroom — Modlar"]
    M -- "MENU (kökte)" --> L
    M --> R["Recipe (renk)"]
    M --> P["Profiller"]
    M --> I["Interval / time-lapse"]
    M --> F["Focus stack"]
    M --> B["Pozlama bracket"]
    M --> U["Bulb zamanlayıcı"]
    M --> A["Astro"]
    M --> H["Temiz HDMI"]
    M --> D["Ekran (HUD) · Cihaz bilgisi"]
    M --> X["Çıkış<br/>ayarlar geri yüklenir"]
    R -- "Profil olarak kaydet" --> P
    A -- "Bulb'a aktar" --> U
    A -- "Interval'a aktar" --> I
    I -- Başlat --> G{"a6000 +<br/>yalnız RAW?"}
    F -- Başlat --> G
    B -- Başlat --> G
    U -- Başlat --> G
    G -- hayır --> S["Sekans çalışıyor<br/>12 / 300"]
    G -- "evet: sor" --> Q["RAW+JPEG'e geç / yine de / vazgeç"]
    Q --> S
    S -- "MENU / ● : durdur" --> M
```

**Tuşlar:** ▲▼ seç · ◀▶ (ya da tekerlek / üst kadran) değiştir · ● onayla · MENU geri. Canlı görüntüde C1 ızgara,
C2 çerçeve (Yok → 2.39 → 16:9 → 4:5 → 1:1), DISP HUD'u gizler. Deklanşör menü açıkken de kameranındır.

## Özellikler

| Özellik | Ne yapar | a6000 | a6500 |
|---|---|:-:|:-:|
| **Recipe (renk)** | Creative Style, kontrast/doygunluk/keskinlik, WB + renk sıcaklığı + A-B/G-M kaydırma, Picture Effect ve alt ayarları, DRO, pozlama telafisi, 6 kanal renk derinliği, ISO AUTO min. enstantane | ✅ | ✅ |
| **Profiller** | Sınırsız tarif kaydı; film tonlarından türetilmiş başlangıç tarifleri; yükle / güncelle / sil | ✅ | ✅ |
| **Interval / time-lapse** | Mutlak zamanlı yazılım zamanlayıcı (kayma yok), başlangıç gecikmesi, sınırsız kare; a6500'de gövdenin dahili interval'ı | ✅ | ✅ + dahili |
| **Holy Grail** | Gün batımı / doğumu boyunca ölçüme göre her karede en fazla 1/3 EV: önce enstantane (aralığın yarısına kadar), sonra ISO (maks. ISO ayarlı) | ✅ ⚠ | ✅ ⚠ |
| **Focus stack** | Odağı adım adım kaydırarak seri çekim; lens sonunda durur | ❌ (gövdeyi donduruyor) | ✅ |
| **Pozlama bracket** | 3–9 kare; telafi ya da enstantane ile, başlangıç değerine döner | ✅ | ✅ |
| **Bulb zamanlayıcı** | BULB'da süreli pozlama, tekrar ve aralık | ✅ ⚠ | ✅ ⚠ |
| **Astro** | 500 / NPF kuralı (lens odağı ve piksel aralığından), sonsuza odak, sonucu Bulb'a ya da Interval'a aktarma | ✅ (odak hariç) | ✅ |
| **Temiz HDMI** | Arayüzsüz görüntü (webcam / kayıt cihazı), kablo takılınca otomatik | ✅ ⚠ | ✅ ⚠ |
| **HUD** | 3×3 ızgara, en-boy çerçeveleri, histogram, su terazisi (a6500), kırmızı gece arayüzü | ✅ | ✅ + terazi |
| **Ekranı karart** | Uzun sekanslarda LCD'yi kapatır, tuşla 5 sn uyanır, pil yüzdesi gösterir | ✅ | ✅ |
| **Güvenlik** | Yazılan her ayar çıkışta geri yüklenir, çökmeden sonra açılışta kurtarılır; a6000 RAW-only sorusu; a6000'de odak motoru kapısı | ✅ | ✅ |
| **Cihaz bilgisi** | Gövde yetenekleri, tuş kodları, tanınmayan tuşlar (gimbal eşlemesi için), parametreler | ✅ | ✅ |

⚠ = mantık testli, gövde davranışı cihazda doğrulanacak. Gimbal (Zhiyun Weebill 3S) kameranın kendi arayüzüyle
çalışır; uygulama açıkken davranış cihazda görülecek (`06_kod_alim_plani.md` §3).

## Sürümler

| | Sürüm |
|---|---|
| Darkroom Super App | **0.3.0** geliştiriliyor; son sürüm 0.2.0 (`VERSION`). Geçmiş: `CHANGELOG.md` |
| Paket | `pmca.superapp` (kurulu sürümün üstüne yazılabilmesi için değişmedi) |
| a6000 | firmware 3.21, Android 2.3.7 / API 10, kurulum `pmca-console install` |
| a6500 | firmware 1.06, Android 4.1.2 / API 16, kurulum `pmca-console updatershell` (00_on_kontrol.md §4) |
| APK | minSdk 10, targetSdk 10, yalnızca v1 imza, ~87 KiB |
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
| [06_kod_alim_plani.md](06_kod_alim_plani.md) | Referans kodlardan modül modül alım planı, uygulama sırası (§4), Weebill 3S gimbal |
| [DEVAM_PROMPT.md](DEVAM_PROMPT.md) | Sonraki oturumlar için hazır komutlar (A: cihaz, C/C2: tarifler, D: şikayetler) |
| [rea-datas/](rea-datas/) | Firmware analizinden çıkan API haritaları, stub, ScalarCompat, pmca-info |
| [app/NOTICE.md](app/NOTICE.md) | Üçüncü taraf atıfları (MIT), lisans metinleri `app/licenses/` |

## Klasörler

```
app/          uygulama: src/, test/, tools/ (apicheck, verify, lut_fit, mkscreens), licenses/, build.sh
docs/img/     README örnek ekranları (SVG, app/tools/mkscreens.py üretir)
rea-datas/    firmware'den çıkarılan API verisi ve araçları, compat kaynakları
refs/         referans repolar (repoya girmez; app/NOTICE.md'deki adreslerden klonlanır)
```

## Lisans ve güvenlik

- Kod bu projenindir; MIT lisanslı projelerden alınan parçalar `app/NOTICE.md`'de, kopyalanan kodun lisans metni
  `app/licenses/`'ta. Recipe Lab (GPL-3) kodu kullanılmaz.
- LUT dosyaları repoya ve APK'ya girmez; yalnızca laptopta analiz edilir, repoda sadece sayısal özet (`app/tools/lut_results/`).
- Uygulama firmware'e yazmaz; `ScalarProperties.set*`, `resetAll`, `requestPowerOff`, format gibi çağrılar kodda yoktur.
  Kameraya yazılan her ayar çıkışta geri yüklenir (SessionGuard).
- "Darkroom" adında başka uygulamalar da var (ör. iOS foto düzenleyici); ad yalnızca bu açık kaynak kamera aracı için
  kullanılır, onlarla ilişkisi yoktur.
