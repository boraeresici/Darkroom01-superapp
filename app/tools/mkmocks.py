"""Mock screens for prd/08_film_rulo_modu.md (film shelf, roll mode). 640x480 = camera framebuffer.

Usage: python3 -I app/tools/mkmocks.py prd/img/08
These are design mock-ups, not device captures and not built from code yet. Colours, menu panel and
font sizes follow app/tools/mkscreens.py (MenuView / HudView geometry) so they sit next to the README screens."""
import sys, os, math
from xml.sax.saxutils import escape as e
OUT = sys.argv[1]
W, H = 640, 480
FONT = "font-family=\"'Open Sans','Droid Sans',Roboto,Arial,sans-serif\""
ACC, TXT, DIM = "#FF8C1A", "#FFFFFF", "#8A8A8A"
RED_ACC, RED_TXT, RED_DIM = "#7A0000", "#B00000", "#600000"

def scene():
    return (f'<rect width="{W}" height="{H}" fill="#3a4654"/><rect y="270" width="{W}" height="210" fill="#1b2117"/>'
            '<rect x="40" y="150" width="90" height="120" fill="#161b20"/><rect x="470" y="110" width="120" height="160" fill="#12171c"/>')

def dark():
    return f'<rect width="{W}" height="{H}" fill="#0b0605"/>'

def panel(x=90, y=13, w=461, h=436):
    return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="9" fill="#101010" fill-opacity="0.86"/>'

def text(x, y, s, size=22, fill=TXT, anchor="start", weight="400"):
    return f'<text x="{x}" y="{y}" font-size="{size}" font-weight="{weight}" fill="{fill}" text-anchor="{anchor}">{e(s)}</text>'

def menu(title, rows, red=False, hint="▲▼ seç  ◀▶ değiştir  ● onayla  MENU geri", y0=61, dim=None):
    acc, txt, d = (RED_ACC, RED_TXT, RED_DIM) if red else (ACC, TXT, DIM)
    dim = dim or d
    s = panel() + text(105, 46, title, 24, acc, weight="700")
    y = y0
    for r in rows:
        label, value = r[0], r[1]
        sel = len(r) > 2 and r[2] == "sel"
        dimmed = len(r) > 2 and r[2] == "dim"
        c = "#000000" if sel else (dim if dimmed else txt)
        if sel:
            s += f'<rect x="105" y="{y+2}" width="431" height="40" rx="7" fill="{acc}"/>'
        s += text(115, y + 30, label, 22, c)
        if value:
            s += text(526, y + 30, value, 22, c, "end")
        y += 44
    return s + text(105, 438, hint, 17, dim)

def svg(name, body, label):
    with open(os.path.join(OUT, name), "w", encoding="utf-8") as f:
        f.write(f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" {FONT} role="img" aria-label="{e(label)}">'
                f'<title>{e(label)}</title>{body}</svg>\n')

def canister(x, y, w, h, band, label, sel=False):
    """A film canister seen from the side: cap, body with a colour band, short label."""
    s = f'<rect x="{x + w*0.3:.0f}" y="{y - 8}" width="{w*0.4:.0f}" height="10" rx="2" fill="#3c3c3c"/>'
    s += f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="8" fill="#1d1d1d" stroke="{ACC if sel else "#444"}" stroke-width="{4 if sel else 2}"/>'
    s += f'<rect x="{x}" y="{y + h*0.28:.0f}" width="{w}" height="{h*0.34:.0f}" fill="{band}"/>'
    s += text(x + w / 2, y + h*0.28 + h*0.34/2 + 7, label, 18 if sel else 14, "#101010", "middle", "700")
    s += f'<rect x="{x + w:.0f}" y="{y + h*0.62:.0f}" width="14" height="{h*0.18:.0f}" fill="#c9a24a"/>'  # film leader
    return s

# ---------------------------------------------------------------- 1. film shelf
shelves = ["Son", "Negatif", "Slayt", "S-B", "Anlık", "Benim"]
films = [("MONO", "#d0d0d0"), ("PORTRE", "#e8a87c"), ("S. KROM", "#9ec3d6"), ("POLAROID", "#efe6cf")]
body = panel(20, 13, 600, 452)
body += text(36, 46, "Film rafı — Son kullanılanlar", 24, ACC, weight="700") + text(604, 46, "film 2 / 4", 20, DIM, "end")
tx = 36
for i, sname in enumerate(shelves):
    wdt = 18 + 11 * len(sname)
    sel = i == 0  # "Son" (recent) is first when there is history
    body += f'<rect x="{tx}" y="60" width="{wdt}" height="30" rx="15" fill="{ACC if sel else "#262626"}"/>'
    body += text(tx + wdt / 2, 81, sname, 16, "#000" if sel else TXT, "middle", "700" if sel else "400")
    tx += wdt + 8
body += '<rect x="36" y="248" width="568" height="6" fill="#4a3a2a"/>'  # shelf board
xs = [52, 168, 300, 450]
for i, (lab, band) in enumerate(films):
    sel = i == 1
    w, h = (104, 140) if sel else (84, 116)
    body += canister(xs[i] if not sel else xs[i] - 6, 248 - h, w, h, band, lab, sel)
body += text(320, 286, "Portre filmi", 30, TXT, "middle", "700")
body += text(320, 316, "Kutu ISO 400  ·  Negatif rafında da  ·  son: dün", 19, DIM, "middle")
chips = ["sıcak", "yumuşak kontrast", "ten tonu", "matris"]
cx = 320 - (sum(22 + 10 * len(c) for c in chips) + 8 * (len(chips) - 1)) / 2
for c in chips:
    cw = 22 + 10 * len(c)
    body += f'<rect x="{cx:.0f}" y="332" width="{cw}" height="28" rx="14" fill="none" stroke="{ACC}" stroke-width="1.5"/>'
    body += text(cx + cw / 2, 352, c, 15, ACC, "middle")
    cx += cw + 8
body += text(320, 392, "Taban Portrait · Kontrast −1 · WB 5300K A2 · matris “sıcak”", 17, TXT, "middle")
body += text(320, 418, "Bu gövdede: tüm alanlar destekleniyor", 16, "#7fbf7f", "middle")
body += text(36, 452, "◀▶ film   ▲▼ raf   ● seç   DISP ayrıntı   MENU geri", 17, DIM)
svg("01_raf.svg", scene() + body, "Film rafı: Son kullanılanlar rafı başta, sonra kategori rafları")

# ---------------------------------------------------------------- 2. load roll
svg("02_rulo_yukle.svg", scene() + menu("Rulo yükle — Portre filmi", [
    ("Rulo uzunluğu", "‹ Sınırsız ›", "sel"), ("Push / pull", "+1"), ("ISO (kutu 400, push +1)", "800", "dim"),
    ("Kör çekim (önizleme yok)", "Açık"), ("Tarif kilidi", "Kapalı"), ("Rulo no", "R0012", "dim"),
    ("Ruloyu yükle", "›")], hint="◀▶ Sınırsız / 12 / 24 / 36   ● onayla   MENU raf"), "Rulo yükleme: uzunluk (sınırsız ya da 12/24/36), push/pull, kör çekim")

# ---------------------------------------------------------------- 3. live view during a roll
live = scene()
live += '<rect x="8" y="8" width="300" height="62" fill="#000" fill-opacity="0.56"/>'
live += text(18, 33, "PORTRE 400 · push +1", 20, TXT) + text(18, 60, "R0012 · kör çekim", 18, DIM)
# frame counter window (bottom right), like a film camera's counter
live += '<rect x="500" y="372" width="128" height="96" rx="10" fill="#000" fill-opacity="0.78" stroke="#555"/>'
live += text(564, 434, "12", 52, ACC, "middle", "700") + text(564, 458, "/ 36 kare", 15, DIM, "middle")
# meter needle (bottom centre): -2 .. +2 EV
cx0, cy0, r = 250, 468, 92
live += f'<path d="M {cx0 - r} {cy0} A {r} {r} 0 0 1 {cx0 + r} {cy0}" fill="#000" fill-opacity="0.6" stroke="#666"/>'
for k, lab in zip(range(-6, 7), ["−2", "", "", "−1", "", "", "0", "", "", "+1", "", "", "+2"]):
    a = math.pi * (0.5 - k / 14.0)
    x1, y1 = cx0 + (r - 6) * math.cos(a), cy0 - (r - 6) * math.sin(a)
    x2, y2 = cx0 + (r - (18 if lab else 12)) * math.cos(a), cy0 - (r - (18 if lab else 12)) * math.sin(a)
    live += f'<line x1="{x1:.1f}" y1="{y1:.1f}" x2="{x2:.1f}" y2="{y2:.1f}" stroke="#ddd" stroke-width="{2 if lab else 1}"/>'
    if lab:
        lx, ly = cx0 + (r - 32) * math.cos(a), cy0 - (r - 32) * math.sin(a) + 5
        live += text(lx, ly, lab, 13, TXT, "middle")
a = math.pi * (0.5 - (-1) / 14.0)  # needle at -1/3 EV
live += f'<line x1="{cx0}" y1="{cy0}" x2="{cx0 + (r - 10) * math.cos(a):.1f}" y2="{cy0 - (r - 10) * math.sin(a):.1f}" stroke="{ACC}" stroke-width="3"/>'
live += f'<circle cx="{cx0}" cy="{cy0}" r="6" fill="{ACC}"/>'
svg("03_canli_rulo.svg", live, "Rulo sırasında canlı görüntü: film etiketi, kare sayacı, ölçüm iğnesi")

# ---------------------------------------------------------------- 4. roll finished (darkroom red)
end = dark() + menu("Rulo bitti — 36 / 36", [
    ("R0012 · Portre filmi · push +1", "", "dim"), ("36 kare · 14:02 – 16:47", "", "dim"),
    ("Yeni rulo yükle", "›", "sel"), ("Aynı filmle yeni rulo", "›"), ("Ayarları sıfırla", "›"),
    ("Rulo kaydı: DARKROOM/ROLLS.CSV", "", "dim")], red=True, hint="● seç   (kartta kareler DCIM'de, JPEG)", dim="#9a3a32")
svg("04_rulo_bitti.svg", end, "Rulo bitti: karanlık oda kırmızısı, özet ve sonraki adım")

# ---------------------------------------------------------------- 4b. unlimited roll counter (no end)
live2 = scene()
live2 += '<rect x="8" y="8" width="300" height="62" fill="#000" fill-opacity="0.56"/>'
live2 += text(18, 33, "SERT MONO 400", 20, TXT) + text(18, 60, "R0013 · sınırsız rulo", 18, DIM)
live2 += '<rect x="500" y="372" width="128" height="96" rx="10" fill="#000" fill-opacity="0.78" stroke="#555"/>'
live2 += text(564, 434, "47", 52, ACC, "middle", "700") + text(564, 458, "kare", 15, DIM, "middle")
svg("03b_sinirsiz_rulo.svg", live2, "Sınırsız rulo: sayaç yalnızca çekilen kareyi sayar")

# ---------------------------------------------------------------- 5. early unload confirmation
svg("05_erken_bitir.svg", scene() + menu("Ruloyu erken bitir?", [
    ("12 / 36 kare çekildi", "", "dim"), ("Vazgeç, çekime dön", "›", "sel"),
    ("Ruloyu burada bitir", "›"), ("Ruloyu bırak (kayıt tutulmaz)", "›")]), "Ruloyu erken bitirme onayı")

# ---------------------------------------------------------------- 6. contact sheet (laptop tool output)
cs = '<rect width="640" height="480" fill="#f1ede4"/>'
cs += '<rect x="20" y="20" width="600" height="400" fill="#141414"/>'
for row in range(6):
    y = 34 + row * 64
    cs += text(30, y + 36, f"{row*6+1:02d}", 10, "#d6a64a")
    for col in range(6):
        n = row * 6 + col + 1
        x = 50 + col * 94
        shade = 70 + (n * 37) % 120
        cs += f'<rect x="{x}" y="{y}" width="86" height="56" fill="rgb({shade+40},{shade+20},{shade})"/>'
        if n > 30:
            cs += f'<rect x="{x}" y="{y}" width="86" height="56" fill="#141414"/>'
        cs += text(x + 80, y + 52, str(n), 9, "#d6a64a", "end")
cs += text(30, 446, "R0012  ·  PORTRE 400 push +1  ·  2026-12-08  ·  30 / 36 kare", 16, "#222")
cs += text(30, 468, "darkroom_contact.py → DARKROOM/R0012/contact.jpg (laptopta üretilir)", 13, "#666")
svg("06_kontak_baski.svg", cs, "Kontak baskı: laptop aracının çıktısı")
# ---------------------------------------------------------------- 7. roll settings (Ayarlar)
svg("07_rulo_ayarlari.svg", scene() + menu("Rulo ayarları", [
    ("Kör çekimde PLAY", "‹ Engelle ›", "sel"), ("Varsayılan rulo uzunluğu", "Sınırsız"),
    ("Varsayılan kör çekim", "Açık"), ("Son kullanılanlar rafı", "5 film"),
    ("Rulo bitince", "Son film kalsın"), ("Ayarları sıfırla", "›")],
    hint="PLAY: Engelle / İzin ver (kayda \u201cizlendi\u201d)"), "Rulo ayarları: PLAY, varsayılanlar, sıfırla")
print("ok")
