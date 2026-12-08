"""Draws the README sample screens (640x480, the camera framebuffer) from MenuView/HudView geometry.

Usage: python3 -I app/tools/mkscreens.py docs/img
Values on the screens are samples, not device captures."""
import sys, os
from xml.sax.saxutils import escape as e
OUT = sys.argv[1]
W, H = 640, 480
FONT = "font-family=\"'Open Sans','Droid Sans',Roboto,Arial,sans-serif\""

def scene(night=False):
    if night:
        s = f'<rect width="{W}" height="{H}" fill="#05070c"/><rect y="360" width="{W}" height="120" fill="#020302"/>'
        for x, y in [(30,40),(580,70),(600,300),(50,260),(300,30),(420,120),(150,90)]:
            s += f'<rect x="{x}" y="{y}" width="2" height="2" fill="#9aa3b0"/>'
        return s
    return (f'<rect width="{W}" height="{H}" fill="#3a4654"/><rect y="270" width="{W}" height="210" fill="#1b2117"/>'
            '<rect x="40" y="150" width="90" height="120" fill="#161b20"/><rect x="470" y="110" width="120" height="160" fill="#12171c"/>')

def menu(title, rows, red=False, hint="▲▼ seç  ◀▶ değiştir  ● onayla  MENU geri"):
    acc, txt, dim = ("#7A0000", "#B00000", "#600000") if red else ("#FF8C1A", "#FFFFFF", "#8A8A8A")
    s = f'<rect x="90" y="13" width="461" height="436" rx="9" fill="#101010" fill-opacity="0.82"/>'
    s += f'<text x="105" y="46" font-size="24" font-weight="700" fill="{acc}">{e(title)}</text>'
    y = 61
    for r in rows:
        label, value = r[0], r[1]
        sel = len(r) > 2 and r[2] == "sel"
        dimmed = len(r) > 2 and r[2] == "dim"
        c = "#000000" if sel else (dim if dimmed else txt)
        if sel:
            s += f'<rect x="105" y="{y+2}" width="431" height="40" rx="7" fill="{acc}"/>'
        s += f'<text x="115" y="{y+30}" font-size="22" fill="{c}">{e(label)}</text>'
        if value:
            s += f'<text x="526" y="{y+30}" font-size="22" fill="{c}" text-anchor="end">{e(value)}</text>'
        y += 44
    s += f'<text x="105" y="438" font-size="17" fill="{dim}">{e(hint)}</text>'
    return s

def svg(name, body, label):
    with open(os.path.join(OUT, name), "w", encoding="utf-8") as f:
        f.write(f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" {FONT} role="img" aria-label="{e(label)}">'
                f'<title>{e(label)}</title>{body}</svg>\n')

# 1. live view + HUD
grid = "".join(f'<rect x="{x}" y="0" width="1" height="{H}" fill="#fff" fill-opacity="0.69"/>' for x in (213, 427))
grid += "".join(f'<rect x="0" y="{y}" width="{W}" height="1" fill="#fff" fill-opacity="0.69"/>' for y in (160, 320))
mask = f'<rect width="{W}" height="106" fill="#000" fill-opacity="0.63"/><rect y="374" width="{W}" height="106" fill="#000" fill-opacity="0.63"/>'
status = ('<rect x="8" y="8" width="250" height="62" fill="#000" fill-opacity="0.56"/>'
          '<text x="18" y="33" font-size="20" fill="#fff">ILCE-6000 · 2.39:1</text>'
          '<text x="18" y="60" font-size="20" fill="#fff">Recipe: Klasik Krom</text>')
bars = [6,14,30,52,78,95,84,60,44,50,66,58,40,26,16,9,4,2]
hist = '<rect x="453" y="386" width="179" height="86" fill="#000" fill-opacity="0.56"/>'
bw = 171 / len(bars)
for i, b in enumerate(bars):
    h = 78 * b / 100
    hist += f'<rect x="{457 + i*bw:.1f}" y="{468 - h:.1f}" width="{bw-1:.1f}" height="{h:.1f}" fill="#fff" fill-opacity="0.69"/>'
toast = ('<rect x="16" y="414" width="428" height="48" rx="7" fill="#303030" fill-opacity="0.94"/>'
         '<text x="28" y="444" font-size="16" fill="#fff">MENU: menü  C1: ızgara  C2: çerçeve  DISP: HUD</text>')
svg("live.svg", scene() + mask + grid + status + hist + toast, "Canlı görüntü: ızgara, 2.39:1 çerçeve, histogram, durum")

# 2. main menu
svg("menu.svg", scene() + menu("Darkroom[01] — Modlar  (1/12)", [
    ("Recipe (renk)", "›", "sel"), ("Profiller", "›"), ("Interval / time-lapse", "›"), ("Focus stack", "›"),
    ("Pozlama bracket", "›"), ("Bulb zamanlayıcı", "›"), ("Astro", "›"), ("Temiz HDMI çıkışı", "›")]), "Ana menü")

# 3. interval with Holy Grail
svg("interval.svg", scene() + menu("Interval / time-lapse", [
    ("Aralık", "‹ 10s ›", "sel"), ("Kare sayısı", "sınırsız"), ("Başlangıç gecikmesi", "0s"),
    ("Holy Grail", "Açık"), ("Holy Grail maks. ISO", "3200"), ("Toplam süre", "sınırsız", "dim"),
    ("Ekranı karart", "Kapalı"), ("Başlat", "›")]), "Interval menüsü, Holy Grail açık")

# 4. running
run = ('<rect x="8" y="8" width="235" height="34" fill="#000" fill-opacity="0.56"/>'
       '<text x="18" y="32" font-size="20" fill="#fff">ILCE-6000 · Interval</text>'
       f'<rect y="168" width="{W}" height="144" fill="#000" fill-opacity="0.56"/>'
       f'<text x="{W/2}" y="262" font-size="69" font-weight="700" fill="#FF8C1A" text-anchor="middle">124 / ∞</text>'
       f'<text x="{W/2}" y="296" font-size="18" fill="#fff" text-anchor="middle">Interval + HG · kare 124 · 1/4 ISO 400  (MENU / ● : durdur)</text>')
svg("running.svg", scene() + run, "Sekans çalışırken")

# 5. astro red night UI
svg("astro.svg", scene(True) + menu("Astro", [
    ("Lens: 16 mm (lensten)", "", "dim"), ("Odak uzaklığı", "‹ lensten ›", "sel"), ("Diyafram", "f/3.5"),
    ("Kural", "NPF"), ("En uzun pozlama", "13.2 s", "dim"), ("Bulb'a aktar", "›"), ("Interval'a aktar", "›")], red=True),
    "Astro, kırmızı gece arayüzü")

# 6. RAW-only question (a6000)
svg("rawguard.svg", scene() + menu("Kalite: yalnız RAW", [
    ("a6000 + yalnız RAW", "⚠", "dim"), ("RAW+JPEG'e geç ve başlat", "›", "sel"),
    ("Yine de başlat", "›"), ("Vazgeç", "›")]), "a6000 RAW-only sorusu")
print("ok")
