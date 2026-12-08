#!/usr/bin/env python3
"""Shared test card for Darkroom[01] and Darkroom[01] Remote (docs/specs/fixtures/card).

    python3 -I mkcard.py docs/specs/fixtures         write card/ and expected.json
    python3 -I mkcard.py --check docs/specs/fixtures  text files match + darkroom_contact agrees

The card holds what the camera app writes (DARKROOM/ROLLS.CSV, ROLL.TXT, FRAMES.CSV) next to a
small DCIM: two folders, a roll crossing into the next folder, JPEG+RAW, JPEG-only and RAW-only
shots, loose shots outside any roll, and RAWs with an embedded preview. expected.json is what a
reader of the specs must get out of it. The RAWs are synthetic: a little-endian TIFF like an ARW
with a JPEG preview in IFD0 and a smaller thumbnail in IFD1, no sensor data.

It also writes fixtures/develop/: two small LUTs of our own and the vectors of docs/specs/develop.md,
computed by the reference functions cube_parse / lut_apply / grain below.

Needs Pillow. MIT, part of Darkroom[01].
"""
import io
import json
import math
import os
import shutil
import struct
import sys
import tempfile

ROLLS_CSV = (
    "roll_id,film,push,iso,frames,shot,start,end,first_file,last_file,ended,viewed,edited\n"
    'R0001,"Portrait, warm",1,800,12,6,2026-12-08T14:02,2026-12-08T15:00,'
    "100MSDCF/DSC09997,101MSDCF/DSC00003,early,2,1\n"
    "R0002,Mono,0,,0,0,2026-12-08T16:00,2026-12-08T16:05,,,dropped,0,0\n"
)
# The open roll. The film name holds ";" and "=", escaped as in Roll.esc.
ROLL_TXT = ("id=R0003;film=Mono 400%3B pushed%3D1;frames=24;shot=1;push=0;blind=1;lock=0;viewed=0;edited=0;"
            "start=2026-12-09T09:30;rec0=9;first=101MSDCF/DSC00004;last=101MSDCF/DSC00004\n")
FRAMES_CSV = (
    "roll_id,frame,file,flag,time\n"
    "R0001,1,100MSDCF/DSC09997,keep,2026-12-08T14:05\n"
    "R0001,2,100MSDCF/DSC09998,ok,2026-12-08T14:06\n"
    "R0001,3,100MSDCF/DSC09999,ng,2026-12-08T14:07\n"
    "R0001,2,100MSDCF/DSC09998,,2026-12-08T14:10\n"   # cleared
    "R0001,1,100MSDCF/DSC09997,ok,2026-12-08T14:11\n"  # last row wins
    "R0003,1,101MSDCF/DSC00004,keep,2026-12-09T09:31\n"
)

# (folder, number, jpeg, raw, DateTimeOriginal)
SHOTS = [
    ("100MSDCF", 9995, True, True, "2026:12:07 10:00:00"),
    ("100MSDCF", 9996, True, False, "2026:12:07 10:01:00"),
    ("100MSDCF", 9997, True, True, "2026:12:08 14:03:00"),
    ("100MSDCF", 9998, True, False, "2026:12:08 14:04:00"),
    ("100MSDCF", 9999, True, True, "2026:12:08 14:05:00"),
    ("101MSDCF", 1, True, True, "2026:12:08 14:20:00"),
    ("101MSDCF", 2, True, False, "2026:12:08 14:21:00"),
    ("101MSDCF", 3, False, True, "2026:12:08 14:22:00"),
    ("101MSDCF", 4, True, False, "2026:12:09 09:31:00"),
]
PREVIEW = (160, 106)
THUMB = (40, 27)

EXPECTED = {
    "spec": 1,
    "rolls": [
        {"roll_id": "R0001", "open": False, "film": "Portrait, warm", "push": 1, "iso": 800, "frames": 12,
         "shot": 6, "start": "2026-12-08T14:02", "end": "2026-12-08T15:00", "ended": "early", "viewed": 2,
         "edited": True,
         "files": ["100MSDCF/DSC09997", "100MSDCF/DSC09998", "100MSDCF/DSC09999",
                   "101MSDCF/DSC00001", "101MSDCF/DSC00002", "101MSDCF/DSC00003"],
         "pairs": {"both": 3, "jpeg_only": 2, "raw_only": 1},
         "flags": {"1": "ok", "3": "ng"}},
        {"roll_id": "R0002", "open": False, "film": "Mono", "push": 0, "iso": None, "frames": 0, "shot": 0,
         "start": "2026-12-08T16:00", "end": "2026-12-08T16:05", "ended": "dropped", "viewed": 0,
         "edited": False, "files": None, "pairs": None, "flags": {}},
        {"roll_id": "R0003", "open": True, "film": "Mono 400; pushed=1", "push": 0, "iso": None, "frames": 24,
         "shot": 1, "start": "2026-12-09T09:30", "end": None, "ended": None, "viewed": 0, "edited": False,
         "files": ["101MSDCF/DSC00004"], "pairs": {"both": 0, "jpeg_only": 1, "raw_only": 0},
         "flags": {"1": "keep"}},
    ],
    "loose": [{"date": "2026-12-07", "files": ["100MSDCF/DSC09995", "100MSDCF/DSC09996"]}],
    "previews": {"preview": list(PREVIEW), "thumbnail": list(THUMB),
                 "raws": ["100MSDCF/DSC09995", "100MSDCF/DSC09997", "100MSDCF/DSC09999",
                          "101MSDCF/DSC00001", "101MSDCF/DSC00003"]},
}


def jpeg(size, color, date=None):
    from PIL import Image
    im = Image.new("RGB", size, color)
    out = io.BytesIO()
    if date:
        exif = Image.Exif()
        exif[0x0110] = "ILCE-6000"
        exif.get_ifd(0x8769)[0x9003] = date
        im.save(out, "JPEG", quality=80, exif=exif.tobytes())
    else:
        im.save(out, "JPEG", quality=80)
    return out.getvalue()


def fake_arw(preview, thumb):
    """Little-endian TIFF: IFD0 (Make, Model, JPEG preview), IFD1 (JPEG thumbnail)."""
    make, model = b"SONY\0", b"ILCE-6000\0"
    # layout: header(8) | IFD0 | IFD1 | make | model | preview | thumb
    n0, n1 = 5, 3
    ifd0 = 8
    ifd1 = ifd0 + 2 + n0 * 12 + 4
    data = ifd1 + 2 + n1 * 12 + 4
    off_make = data
    off_model = off_make + len(make)
    off_prev = off_model + len(model)
    off_thumb = off_prev + len(preview)

    def entry(tag, typ, count, value):
        if typ == 3 and count == 1:
            return struct.pack("<HHIHH", tag, typ, count, value, 0)
        return struct.pack("<HHII", tag, typ, count, value)

    out = b"II*\0" + struct.pack("<I", ifd0)
    out += struct.pack("<H", n0)
    out += entry(0x00FE, 4, 1, 1)               # NewSubfileType: reduced-resolution
    out += entry(0x010F, 2, len(make), off_make)
    out += entry(0x0110, 2, len(model), off_model)
    out += entry(0x0201, 4, 1, off_prev)        # JPEGInterchangeFormat
    out += entry(0x0202, 4, 1, len(preview))    # JPEGInterchangeFormatLength
    out += struct.pack("<I", ifd1)
    out += struct.pack("<H", n1)
    out += entry(0x0103, 3, 1, 6)               # Compression: old JPEG
    out += entry(0x0201, 4, 1, off_thumb)
    out += entry(0x0202, 4, 1, len(thumb))
    out += struct.pack("<I", 0)
    assert len(out) == data
    return out + make + model + preview + thumb


# ------------------------------------------------------------------ develop (docs/specs/develop.md)

def cube_text(n, fn, title, domain_max=None):
    lines = ['TITLE "%s"' % title, "# made by mkcard.py, MIT", "LUT_3D_SIZE %d" % n]
    if domain_max:
        lines.append("DOMAIN_MIN 0 0 0")
        lines.append("DOMAIN_MAX %s %s %s" % domain_max)
    for b in range(n):
        for g in range(n):
            for r in range(n):
                out = fn(r / (n - 1), g / (n - 1), b / (n - 1))
                lines.append(" ".join("%.6f" % min(1.0, max(0.0, c)) for c in out))
    return "\n".join(lines) + "\n"


def warm(r, g, b):
    return (0.04 + 0.94 * r ** 0.92 + 0.02 * g, 0.03 + 0.93 * g ** 0.97, 0.06 + 0.86 * b ** 1.05 + 0.02 * r)


def invert(r, g, b):
    return (1 - r, 1 - g, 1 - b)


def cube_parse(text):
    """docs/specs/develop.md §1 -> (n, dmin, dmax, table of (r, g, b) floats, index r + g*n + b*n*n)."""
    n, dmin, dmax, data = None, [0.0] * 3, [1.0] * 3, []
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        head = line.split()[0]
        if head == "LUT_3D_SIZE":
            n = int(line.split()[1])
            if not 2 <= n <= 65:
                raise ValueError("LUT_3D_SIZE out of range")
        elif head == "LUT_1D_SIZE":
            raise ValueError("1D LUT")
        elif head == "DOMAIN_MIN":
            dmin = [float(v) for v in line.split()[1:4]]
        elif head == "DOMAIN_MAX":
            dmax = [float(v) for v in line.split()[1:4]]
        elif head[0].isalpha():
            continue
        else:
            parts = line.split()
            if len(parts) != 3:
                raise ValueError("bad data line: " + line)
            data.append(tuple(float(v) for v in parts))
    if n is None or len(data) != n ** 3 or any(dmax[i] <= dmin[i] for i in range(3)):
        raise ValueError("bad cube")
    return n, dmin, dmax, data


def lut_apply(cube, rgb, strength=100):
    n, dmin, dmax, data = cube
    idx, frac = [], []
    for c in range(3):
        x = (rgb[c] / 255.0 - dmin[c]) / (dmax[c] - dmin[c])
        x = min(1.0, max(0.0, x))
        s = x * (n - 1)
        i = min(int(math.floor(s)), n - 2)
        idx.append(i)
        frac.append(s - i)
    ir, ig, ib = idx
    fr, fg, fb = frac

    def C(dr, dg, db):
        return data[(ir + dr) + (ig + dg) * n + (ib + db) * n * n]

    if fr > fg and fg > fb:
        w = ((1 - fr, C(0, 0, 0)), (fr - fg, C(1, 0, 0)), (fg - fb, C(1, 1, 0)), (fb, C(1, 1, 1)))
    elif fr > fg and fr > fb:
        w = ((1 - fr, C(0, 0, 0)), (fr - fb, C(1, 0, 0)), (fb - fg, C(1, 0, 1)), (fg, C(1, 1, 1)))
    elif fr > fg:
        w = ((1 - fb, C(0, 0, 0)), (fb - fr, C(0, 0, 1)), (fr - fg, C(1, 0, 1)), (fg, C(1, 1, 1)))
    elif fb > fg:
        w = ((1 - fb, C(0, 0, 0)), (fb - fg, C(0, 0, 1)), (fg - fr, C(0, 1, 1)), (fr, C(1, 1, 1)))
    elif fb > fr:
        w = ((1 - fg, C(0, 0, 0)), (fg - fb, C(0, 1, 0)), (fb - fr, C(0, 1, 1)), (fr, C(1, 1, 1)))
    else:
        w = ((1 - fg, C(0, 0, 0)), (fg - fr, C(0, 1, 0)), (fr - fb, C(1, 1, 0)), (fb, C(1, 1, 1)))
    out = []
    for c in range(3):
        lut = w[0][0] * w[0][1][c] + w[1][0] * w[1][1][c] + w[2][0] * w[2][1][c] + w[3][0] * w[3][1][c]
        inn = rgb[c] / 255.0
        v = inn + (lut - inn) * (strength / 100.0)
        out.append(int(math.floor(min(1.0, max(0.0, v)) * 255.0 + 0.5)))
    return out


M32 = 0xFFFFFFFF


def fmix32(h):
    h ^= h >> 16
    h = (h * 0x85EBCA6B) & M32
    h ^= h >> 13
    h = (h * 0xC2B2AE35) & M32
    h ^= h >> 16
    return h


def grain(rgb, x, y, amount, seed):
    r, g, b = rgb
    luma = (54 * r + 183 * g + 19 * b) >> 8
    w = 255 - abs(2 * luma - 255)
    h = fmix32(((x * 0x9E3779B1) & M32) ^ ((y * 0x85EBCA77) & M32) ^ ((seed * 0xC2B2AE3D) & M32))
    n = (h & 0xFFFF) - 32768
    num = n * amount * w * 16
    delta = abs(num) // 835584000 * (1 if num >= 0 else -1)  # truncate toward zero
    return [min(255, max(0, c + delta)) for c in rgb]


GRAIN_W, GRAIN_H = 32, 8


def grain_input(x, y):
    return [(x * 8) % 256, (y * 32) % 256, 128]


def develop_vectors():
    warm_cube = cube_parse(cube_text(5, warm, "warm test"))
    half_cube = cube_parse(cube_text(3, invert, "invert half domain", ("0.5", "0.5", "0.5")))
    ident = cube_parse(cube_text(2, lambda r, g, b: (r, g, b), "identity"))
    levels = [0, 1, 37, 128, 200, 254, 255]
    pixels = [[r, g, b] for r in levels for g in levels for b in levels]
    cases = []
    for name, cube, strength in (("warm.cube", warm_cube, 100), ("warm.cube", warm_cube, 60),
                                 ("half.cube", half_cube, 100), ("identity.cube", ident, 100)):
        cases.append({"lut": name, "strength": strength, "pixels": pixels,
                      "out": [lut_apply(cube, p, strength) for p in pixels]})
    grains = []
    for amount, seed in ((50, 7), (100, 0xDEADBEEF), (0, 1)):
        grains.append({"amount": amount, "seed": seed, "width": GRAIN_W, "height": GRAIN_H,
                       "input": "r = (x*8) mod 256, g = (y*32) mod 256, b = 128",
                       "out": [grain(grain_input(x, y), x, y, amount, seed)
                               for y in range(GRAIN_H) for x in range(GRAIN_W)]})
    return {"spec": 1, "luts": cases, "grain": grains}


def write_develop(root):
    d = os.path.join(root, "develop")
    os.makedirs(d, exist_ok=True)
    files = {"warm.cube": cube_text(5, warm, "warm test"),
             "half.cube": cube_text(3, invert, "invert half domain", ("0.5", "0.5", "0.5")),
             "identity.cube": cube_text(2, lambda r, g, b: (r, g, b), "identity")}
    for name, text in files.items():
        with open(os.path.join(d, name), "w", encoding="utf-8", newline="") as f:
            f.write(text)
    v = develop_vectors()
    assert all(o == p for o, p in zip(v["luts"][3]["out"], v["luts"][3]["pixels"])), "identity LUT changes pixels"
    assert all(o == grain_input(i % GRAIN_W, i // GRAIN_W) for i, o in enumerate(v["grain"][2]["out"])), "grain 0"
    with open(os.path.join(d, "vectors.json"), "w", encoding="utf-8") as f:
        json.dump(v, f, separators=(",", ":"))
        f.write("\n")


def write_card(root):
    card = os.path.join(root, "card")
    if os.path.isdir(card):
        shutil.rmtree(card)
    os.makedirs(os.path.join(card, "DARKROOM"))
    for name, text in (("ROLLS.CSV", ROLLS_CSV), ("ROLL.TXT", ROLL_TXT), ("FRAMES.CSV", FRAMES_CSV)):
        with open(os.path.join(card, "DARKROOM", name), "w", encoding="utf-8", newline="") as f:
            f.write(text)
    for folder, n, has_jpeg, has_raw, date in SHOTS:
        d = os.path.join(card, "DCIM", folder)
        os.makedirs(d, exist_ok=True)
        stem = os.path.join(d, "DSC%05d" % n)
        color = ((n * 37) % 256, 90, 140)
        if has_jpeg:
            with open(stem + ".JPG", "wb") as f:
                f.write(jpeg((240, 160), color, date))
        if has_raw:
            with open(stem + ".ARW", "wb") as f:
                f.write(fake_arw(jpeg(PREVIEW, color, date), jpeg(THUMB, color)))
    with open(os.path.join(root, "expected.json"), "w", encoding="utf-8") as f:
        json.dump(EXPECTED, f, indent=2, ensure_ascii=False)
        f.write("\n")
    write_develop(root)


def check(root):
    """The committed text files equal a fresh build; darkroom_contact finds the same closed rolls."""
    with tempfile.TemporaryDirectory() as tmp:
        write_card(tmp)
        for rel in ("expected.json", "card/DARKROOM/ROLLS.CSV", "card/DARKROOM/ROLL.TXT", "card/DARKROOM/FRAMES.CSV",
                    "develop/warm.cube", "develop/half.cube", "develop/identity.cube", "develop/vectors.json"):
            a = open(os.path.join(root, rel), encoding="utf-8").read()
            b = open(os.path.join(tmp, rel), encoding="utf-8").read()
            assert a == b, "%s differs from mkcard.py: run it again" % rel
    for folder, n, has_jpeg, has_raw, _ in SHOTS:
        stem = os.path.join(root, "card", "DCIM", folder, "DSC%05d" % n)
        assert os.path.isfile(stem + ".JPG") == has_jpeg and os.path.isfile(stem + ".ARW") == has_raw, stem
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import darkroom_contact as dc
    card = os.path.join(root, "card")
    pictures = dc.scan_dcim(card)
    for roll in dc.read_rolls(card):
        want = next(r for r in EXPECTED["rolls"] if r["roll_id"] == roll["roll_id"])
        assert dc.roll_files(roll, pictures) == want["files"], roll["roll_id"]
    print("mkcard check ok")


def main(argv):
    args = [a for a in argv[1:] if not a.startswith("--")]
    if not args:
        print(__doc__)
        sys.exit(2)
    if "--check" in argv:
        check(args[0])
    else:
        write_card(args[0])
        print("card written to", os.path.join(args[0], "card"))


if __name__ == "__main__":
    main(sys.argv)
