#!/usr/bin/env python3
"""Darkroom rolls on a laptop: ROLLS.CSV + DCIM -> one folder per roll and a contact sheet (prd/08 FR-5).

    python3 -I darkroom_contact.py /Volumes/CARD            every roll in DARKROOM/ROLLS.CSV
    python3 -I darkroom_contact.py /Volumes/CARD --roll R0012 --out ~/Rolls
    python3 -I darkroom_contact.py /Volumes/CARD --date-stamp --with-raw
    python3 -I darkroom_contact.py --selftest

For each roll: <out>/<roll_id>/ gets copies of the roll's JPEGs (and RAWs with --with-raw) and
contact.jpg: a sheet with one cell per frame of the roll; frames not shot stay empty. The DCIM
originals are only read, never changed. --out defaults to <card>/DARKROOM.

A roll's files are the DCF names from first_file to last_file ("100MSDCF/DSC01234", no extension,
written by the camera app from the card index), compared by folder number then file number, so a
roll that crosses into the next DCIM folder works. Rolls without first_file are skipped with a note.

Needs Pillow (pip install Pillow). MIT, part of Darkroom Super App.
"""
import csv
import os
import re
import shutil
import sys
import tempfile

CELL_W, CELL_H, PAD, COLS = 240, 160, 16, 6
JPEG_EXT = (".jpg", ".jpeg")
RAW_EXT = (".arw", ".srf", ".sr2")


def dcf_key(name):
    """'100MSDCF/DSC01234' -> (100, 1234); None if it does not look like a DCF name."""
    m = re.match(r"^(\d{3})[^/]*/[^/]*?(\d{4})$", name or "")
    return (int(m.group(1)), int(m.group(2))) if m else None


def scan_dcim(card):
    """{dcf name: {'jpg': path, 'raw': path}} for every picture under DCIM."""
    out = {}
    dcim = os.path.join(card, "DCIM")
    if not os.path.isdir(dcim):
        return out
    for folder in sorted(os.listdir(dcim)):
        fdir = os.path.join(dcim, folder)
        if not os.path.isdir(fdir) or not re.match(r"^\d{3}", folder):
            continue
        for fn in sorted(os.listdir(fdir)):
            stem, ext = os.path.splitext(fn)
            ext = ext.lower()
            kind = "jpg" if ext in JPEG_EXT else "raw" if ext in RAW_EXT else None
            if kind:
                out.setdefault(folder + "/" + stem, {})[kind] = os.path.join(fdir, fn)
    return out


def read_rolls(card):
    path = os.path.join(card, "DARKROOM", "ROLLS.CSV")
    if not os.path.isfile(path):
        return []
    with open(path, newline="", encoding="utf-8") as f:
        return list(csv.DictReader(f))


def roll_files(roll, pictures):
    """Sorted dcf names of the roll, oldest first."""
    a, b = dcf_key(roll.get("first_file")), dcf_key(roll.get("last_file"))
    if not a or not b:
        return None
    names = [n for n in pictures if dcf_key(n) and a <= dcf_key(n) <= b]
    return sorted(names, key=dcf_key)


def shot_date(path):
    """EXIF DateTimeOriginal 'YYYY:MM:DD ...' as 'YYYY-MM-DD', else the file's mtime date."""
    from PIL import Image
    try:
        with Image.open(path) as im:
            exif = im.getexif()
            v = exif.get_ifd(0x8769).get(0x9003) or exif.get(0x0132)
            if v:
                return str(v)[:10].replace(":", "-")
    except Exception:
        pass
    import datetime
    return datetime.date.fromtimestamp(os.path.getmtime(path)).isoformat()


def stamp(src, dst, text):
    """Copy src to dst with text in the lower right corner, in the orange of a date back."""
    from PIL import Image, ImageDraw, ImageFont
    with Image.open(src) as im:
        im = im.convert("RGB")
        d = ImageDraw.Draw(im)
        size = max(12, im.height // 30)
        try:
            font = ImageFont.load_default(size=size)
        except TypeError:
            font = ImageFont.load_default()
        w = d.textlength(text, font=font)
        d.text((im.width - w - size, im.height - 2 * size), text, fill=(255, 140, 40), font=font)
        im.save(dst, quality=92)


def contact_sheet(roll, names, pictures, dst):
    from PIL import Image, ImageDraw, ImageFont
    frames = int(roll.get("frames") or 0)
    shot = len(names)
    cells = max(frames, shot) if frames > 0 else shot
    cells = max(cells, 1)
    rows = (cells + COLS - 1) // COLS
    head = 56
    W = PAD + COLS * (CELL_W + PAD)
    H = head + PAD + rows * (CELL_H + 22 + PAD)
    sheet = Image.new("RGB", (W, H), (18, 18, 18))
    d = ImageDraw.Draw(sheet)
    font = ImageFont.load_default()
    push = roll.get("push") or "0"
    title = "%s   %s   push %s   ISO %s   %s" % (roll.get("roll_id", ""), roll.get("film", ""), push,
                                               roll.get("iso") or "-", (roll.get("start") or "")[:10])
    count = "%d / %d frames" % (shot, frames) if frames > 0 else "%d frames" % shot
    d.text((PAD, 14), title, fill=(235, 235, 235), font=font)
    d.text((PAD, 32), count + ("   (%s)" % roll["ended"] if roll.get("ended") else ""), fill=(200, 150, 60), font=font)
    for i in range(cells):
        x = PAD + (i % COLS) * (CELL_W + PAD)
        y = head + PAD + (i // COLS) * (CELL_H + 22 + PAD)
        d.rectangle([x - 1, y - 1, x + CELL_W, y + CELL_H], outline=(70, 70, 70))
        label = str(i + 1)
        if i < shot:
            pic = pictures.get(names[i], {})
            if "jpg" in pic:
                with Image.open(pic["jpg"]) as im:
                    im = im.convert("RGB")
                    im.thumbnail((CELL_W, CELL_H))
                    sheet.paste(im, (x + (CELL_W - im.width) // 2, y + (CELL_H - im.height) // 2))
            else:
                d.text((x + CELL_W // 2 - 12, y + CELL_H // 2 - 6), "RAW", fill=(150, 150, 150), font=font)
            label += "  " + names[i].split("/")[-1]
        d.text((x, y + CELL_H + 6), label, fill=(160, 160, 160), font=font)
    sheet.save(dst, quality=90)


def develop(card, out, only=None, date_stamp=False, with_raw=False, log=print):
    pictures = scan_dcim(card)
    done = []
    for roll in read_rolls(card):
        rid = roll.get("roll_id", "")
        if only and rid != only:
            continue
        names = roll_files(roll, pictures)
        if names is None:
            log("%s: no first_file/last_file, skipped" % rid)
            continue
        rdir = os.path.join(out, rid)
        os.makedirs(rdir, exist_ok=True)
        for n in names:
            pic = pictures[n]
            if "jpg" in pic:
                dst = os.path.join(rdir, os.path.basename(pic["jpg"]))
                if date_stamp:
                    stamp(pic["jpg"], dst, shot_date(pic["jpg"]))
                else:
                    shutil.copy2(pic["jpg"], dst)
            if with_raw and "raw" in pic:
                shutil.copy2(pic["raw"], os.path.join(rdir, os.path.basename(pic["raw"])))
        contact_sheet(roll, names, pictures, os.path.join(rdir, "contact.jpg"))
        log("%s: %d files -> %s" % (rid, len(names), rdir))
        done.append((rid, names))
    return done


def selftest():
    try:
        from PIL import Image
    except ImportError:
        print("darkroom_contact selftest skipped: Pillow is not installed")
        return
    with tempfile.TemporaryDirectory() as tmp:
        card = os.path.join(tmp, "card")
        for folder, files in (("100MSDCF", range(9995, 10000)), ("101MSDCF", range(1, 4))):
            os.makedirs(os.path.join(card, "DCIM", folder))
            for n in files:
                stem = os.path.join(card, "DCIM", folder, "DSC%05d" % n)
                Image.new("RGB", (300, 200), (n % 255, 90, 140)).save(stem + ".JPG")
                if n % 2:
                    open(stem + ".ARW", "wb").write(b"raw")
        os.remove(os.path.join(card, "DCIM", "101MSDCF", "DSC00003.JPG"))  # a RAW-only frame
        os.makedirs(os.path.join(card, "DARKROOM"))
        with open(os.path.join(card, "DARKROOM", "ROLLS.CSV"), "w", encoding="utf-8") as f:
            f.write("roll_id,film,push,iso,frames,shot,start,end,first_file,last_file,ended,viewed,edited\n")
            f.write('R0001,"Portrait, warm",1,800,12,6,2026-12-08T14:02,2026-12-08T15:00,'
                    "100MSDCF/DSC09997,101MSDCF/DSC00003,early,0,0\n")
            f.write("R0002,Mono,0,,0,0,2026-12-08T16:00,2026-12-08T16:05,,,dropped,0,0\n")
        before = sorted(os.listdir(os.path.join(card, "DCIM", "100MSDCF")))
        notes = []
        done = develop(card, os.path.join(card, "DARKROOM"), date_stamp=True, with_raw=True, log=notes.append)
        assert len(done) == 1 and done[0][0] == "R0001", done
        names = done[0][1]
        assert names == ["100MSDCF/DSC09997", "100MSDCF/DSC09998", "100MSDCF/DSC09999",
                         "101MSDCF/DSC00001", "101MSDCF/DSC00002", "101MSDCF/DSC00003"], names
        rdir = os.path.join(card, "DARKROOM", "R0001")
        files = sorted(os.listdir(rdir))
        assert "contact.jpg" in files and "DSC00003.ARW" in files and "DSC00003.JPG" not in files, files
        assert sum(f.endswith(".JPG") for f in files) == 5, files
        with Image.open(os.path.join(rdir, "contact.jpg")) as im:
            assert im.width == PAD + COLS * (CELL_W + PAD), im.size  # 12 cells = 2 rows
            assert im.height == 56 + PAD + 2 * (CELL_H + 22 + PAD), im.size
        assert sorted(os.listdir(os.path.join(card, "DCIM", "100MSDCF"))) == before, "DCIM changed"
        assert any("R0002" in n and "skipped" in n for n in notes), notes
        assert dcf_key("100MSDCF/DSC01234") == (100, 1234) and dcf_key("junk") is None
    print("darkroom_contact selftest ok")


def main(argv):
    if "--selftest" in argv:
        selftest()
        return
    args = [a for a in argv[1:] if not a.startswith("--")]
    if not args:
        print(__doc__)
        sys.exit(2)
    card = args[0]
    out = argv[argv.index("--out") + 1] if "--out" in argv else os.path.join(card, "DARKROOM")
    only = argv[argv.index("--roll") + 1] if "--roll" in argv else None
    if not read_rolls(card):
        print("no DARKROOM/ROLLS.CSV on", card)
        sys.exit(1)
    develop(card, out, only, "--date-stamp" in argv, "--with-raw" in argv)


if __name__ == "__main__":
    main(sys.argv)
