#!/usr/bin/env python3
"""Shared test card for Darkroom[01] and Darkroom[01] Remote (docs/specs/fixtures/card).

    python3 -I mkcard.py docs/specs/fixtures         write card/ and expected.json
    python3 -I mkcard.py --check docs/specs/fixtures  text files match + darkroom_contact agrees

The card holds what the camera app writes (DARKROOM/ROLLS.CSV, ROLL.TXT, FRAMES.CSV) next to a
small DCIM: two folders, a roll crossing into the next folder, JPEG+RAW, JPEG-only and RAW-only
shots, loose shots outside any roll, and RAWs with an embedded preview. expected.json is what a
reader of the specs must get out of it. The RAWs are synthetic: a little-endian TIFF like an ARW
with a JPEG preview in IFD0 and a smaller thumbnail in IFD1, no sensor data.

Needs Pillow. MIT, part of Darkroom[01].
"""
import io
import json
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


def check(root):
    """The committed text files equal a fresh build; darkroom_contact finds the same closed rolls."""
    with tempfile.TemporaryDirectory() as tmp:
        write_card(tmp)
        for rel in ("expected.json", "card/DARKROOM/ROLLS.CSV", "card/DARKROOM/ROLL.TXT", "card/DARKROOM/FRAMES.CSV"):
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
