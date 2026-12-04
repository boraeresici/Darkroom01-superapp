#!/usr/bin/env python3
"""LUT → recipe parameters (02_tarifler_ve_renk.md §5.2). Laptop only; LUT files never go into the APK.

Reads a 3D LUT (.cube, or a HaldCLUT .png) and measures what it does:
  - tone curve along the grey axis (and a 96-point resampling for layer 2)
  - colour cast in shadows / midtones / highlights (amber-blue and green-magenta)
  - saturation ratio for six hues (red, yellow, green, cyan, blue, magenta)
then proposes:
  (a) layer 1: Camera.Parameters values on Sony's steps (contrast, saturation, colour depth per
      channel, WB A-B / G-M, exposure compensation), and
  (b) layer 2: 96-point tone curve + 3x3 matrix (least squares), for the later ISP work, and
  (c) layer 1 + hardware matrix: the same 3x3 matrix on the camera's "rgb-matrix" scale (1024 = 1.0,
      row-major, cells within ±2048) with only style, contrast and exposure from (a). The matrix
      carries saturation, hue mix and cast, so the colour sliders are left out to avoid doing it
      twice. ⚠ Where the body applies the matrix relative to the Creative Style is unverified (07 G1).

The layer-1 scale factors (SCALE_*) are first guesses. ⚠ Calibrate them on the body: shoot a chart
with each slider at ±1 and measure (02 §5 step 4). Output is JSON on stdout.

usage:
  lut_fit.py <lut.cube|hald.png> [--name NAME]
  lut_fit.py --selftest
"""
import json
import math
import sys

import numpy as np

# ---------------------------------------------------------------- layer-1 calibration (⚠ guesses)
SCALE_CONTRAST = 0.10    # mid-tone slope change per contrast step
SCALE_SATURATION = 0.10  # saturation ratio change per saturation step
SCALE_DEPTH = 0.06       # per-hue ratio change per colour-depth step
SCALE_WB_AB = 0.012      # (R-B) shift in 0..1 units per A-B step
SCALE_WB_GM = 0.012      # (G-(R+B)/2) shift per G-M step
RANGES = {"contrast": 3, "saturation": 3, "depth": 7, "wb": 7, "ev_thirds": 15}
MATRIX_ONE, MATRIX_LIMIT = 1024, 2048   # app core/RgbMatrix: ONE, LIMIT (⚠ the limit is a guess)

HUES = ["red", "yellow", "green", "cyan", "blue", "magenta"]   # Sony colour-depth channel names

# Creative Style bases: what each style does on its own, relative to "standard" (⚠ guesses, calibrate
# with the sliders, 02 §5 step 4). sat = saturation ratio, slope = mid-tone slope, ev = mid-grey shift.
# Styles with strong hue shifts (sunset, night, red-leaves) and "clear" are left out on purpose.
STYLES = {
    "standard":  {"sat": 1.00, "slope": 1.00, "ev": 0.0},
    "vivid":     {"sat": 1.30, "slope": 1.10, "ev": 0.0},
    "neutral":   {"sat": 0.85, "slope": 0.92, "ev": 0.0},
    "portrait":  {"sat": 0.95, "slope": 0.95, "ev": 0.0},
    "landscape": {"sat": 1.20, "slope": 1.10, "ev": 0.0},
    "light":     {"sat": 0.95, "slope": 0.90, "ev": 0.3},
    "deep":      {"sat": 1.10, "slope": 1.10, "ev": -0.3},
}
STYLE_PENALTY = 0.75     # slider steps a non-standard base must save before it is chosen
MONO_CHROMA = 0.02       # output chroma below this on saturated patches → monochrome LUT
SPLIT_TONE = 0.06        # shadow vs highlight cast difference that layer 1 cannot reproduce
FADE_BLACK, FADE_WHITE = 0.06, 0.96


# ---------------------------------------------------------------- LUT loading

def load_cube(path):
    size, rows = None, []
    with open(path, encoding="utf-8", errors="replace") as f:
        for line in f:
            t = line.strip()
            if not t or t.startswith("#"):
                continue
            u = t.upper()
            if u.startswith("LUT_3D_SIZE"):
                size = int(t.split()[1])
            elif u.startswith(("TITLE", "DOMAIN_", "LUT_1D")):
                if u.startswith("LUT_1D"):
                    raise ValueError("1D LUTs are not supported")
            else:
                vals = t.split()
                if len(vals) == 3:
                    rows.append([float(v) for v in vals])
    if size is None or len(rows) != size ** 3:
        raise ValueError(f"bad .cube: size={size} rows={len(rows)}")
    # .cube order: red changes fastest → index [b][g][r]
    return np.array(rows, dtype=np.float64).reshape(size, size, size, 3).transpose(2, 1, 0, 3)


def load_hald(path):
    from PIL import Image  # only needed for HaldCLUT PNGs
    img = np.asarray(Image.open(path).convert("RGB"), dtype=np.float64) / 255.0
    n = img.shape[0] * img.shape[1]
    size = round(n ** (1 / 3))
    if size ** 3 != n:
        raise ValueError("not a HaldCLUT image")
    # Hald order: red fastest, then green, then blue
    return img.reshape(size, size, size, 3).transpose(2, 1, 0, 3)


def load(path):
    return load_hald(path) if path.lower().endswith(".png") else load_cube(path)


def apply(lut, rgb):
    """Trilinear lookup; lut indexed [r][g][b], rgb in 0..1, shape (...,3)."""
    n = lut.shape[0] - 1
    p = np.clip(np.asarray(rgb, dtype=np.float64), 0, 1) * n
    i0 = np.floor(p).astype(int)
    i0 = np.minimum(i0, n - 1)
    f = p - i0
    out = np.zeros(p.shape)
    for dr in (0, 1):
        for dg in (0, 1):
            for db in (0, 1):
                w = (np.where(dr, f[..., 0], 1 - f[..., 0]) * np.where(dg, f[..., 1], 1 - f[..., 1])
                     * np.where(db, f[..., 2], 1 - f[..., 2]))
                out += w[..., None] * lut[i0[..., 0] + dr, i0[..., 1] + dg, i0[..., 2] + db]
    return out


# ---------------------------------------------------------------- measurements

def luma(rgb):
    rgb = np.asarray(rgb)
    return 0.2126 * rgb[..., 0] + 0.7152 * rgb[..., 1] + 0.0722 * rgb[..., 2]


def cast(rgb):
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    return r - b, g - (r + b) / 2  # + = amber, + = green


def hsv_sat(rgb):
    mx, mn = rgb.max(-1), rgb.min(-1)
    return np.where(mx > 1e-6, (mx - mn) / np.maximum(mx, 1e-6), 0)


def hue_patch(h_deg, s=0.5, v=0.6):
    c = v * s
    x = c * (1 - abs((h_deg / 60) % 2 - 1))
    m = v - c
    seg = int(h_deg // 60) % 6
    r, g, b = [(c, x, 0), (x, c, 0), (0, c, x), (0, x, c), (x, 0, c), (c, 0, x)][seg]
    return np.array([r + m, g + m, b + m])


def measure(lut):
    grey = np.linspace(0, 1, 33)
    g_out = apply(lut, np.stack([grey] * 3, -1))
    curve = luma(g_out)
    # mid-tone slope (0.35..0.65) on the grey axis
    lo, hi = np.searchsorted(grey, 0.35), np.searchsorted(grey, 0.65)
    slope = float((curve[hi] - curve[lo]) / (grey[hi] - grey[lo]))
    casts = {}
    for name, v in (("shadows", 0.2), ("midtones", 0.5), ("highlights", 0.8)):
        ab, gm = cast(apply(lut, np.array([v, v, v])))
        casts[name] = {"ab": round(float(ab), 4), "gm": round(float(gm), 4)}
    # Chroma ratio per hue, measured against the output of a grey patch of the same luminance
    # (removes the colour cast) and divided by the mid-tone slope (removes contrast).
    sats = {}
    for i, h in enumerate(HUES):
        hues = [h_ * 1.0 for h_ in (i * 60 - 10, i * 60, i * 60 + 10)]
        patches = np.array([hue_patch(x % 360) for x in hues])
        greys = np.repeat(luma(patches)[:, None], 3, axis=1)
        num = np.linalg.norm(apply(lut, patches) - apply(lut, greys), axis=1)
        den = np.linalg.norm(patches - greys, axis=1) * max(slope, 1e-6)
        sats[h] = round(float(np.mean(num / den)), 4)
    probe = np.array([hue_patch(h, 0.8, 0.7) for h in range(0, 360, 30)])
    out_chroma = float(np.max(probe_chroma(apply(lut, probe))))
    mid_in, mid_out = 0.46, float(luma(apply(lut, np.array([0.46] * 3))))
    # sRGB-ish: exposure in stops ≈ log2 of the linear ratio
    lin = lambda v: v ** 2.2
    ev = math.log2(max(lin(mid_out), 1e-6) / lin(mid_in))
    return {
        "curve33": [round(float(c), 4) for c in curve],
        "midSlope": round(slope, 4),
        "casts": casts,
        "saturation": sats,
        "midGreyEv": round(ev, 3),
        "outChroma": round(out_chroma, 4),
        "black": round(float(curve[0]), 4),
        "white": round(float(curve[-1]), 4),
    }


def probe_chroma(rgb):
    return rgb.max(-1) - rgb.min(-1)


def is_mono(m):
    return m["outChroma"] < MONO_CHROMA


def suggest_style(m):
    """Creative Style base that leaves the fewest slider steps to do, plus the residual it leaves."""
    if is_mono(m):
        return "mono", {"sat": 1.0, "slope": 1.0, "ev": 0.0}
    mean_sat = float(np.mean(list(m["saturation"].values())))
    best = None
    for name, st in STYLES.items():
        steps = (abs((mean_sat / st["sat"] - 1) / SCALE_SATURATION)
                 + abs((m["midSlope"] / st["slope"] - 1) / SCALE_CONTRAST)
                 + abs((m["midGreyEv"] - st["ev"]) * 3))
        cost = steps + (0 if name == "standard" else STYLE_PENALTY)
        if best is None or cost < best[0]:
            best = (cost, name, st)
    return best[1], best[2]


def outside_layer1(m):
    """What a Creative Style + sliders cannot do; layer 2 (ISP curve) or layer 3 (JPEG LUT) needed."""
    notes = []
    sh, hi = m["casts"]["shadows"], m["casts"]["highlights"]
    d_ab, d_gm = hi["ab"] - sh["ab"], hi["gm"] - sh["gm"]
    if abs(d_ab) > SPLIT_TONE or abs(d_gm) > SPLIT_TONE:
        notes.append({"splitTone": {"highlightMinusShadow": {"ab": round(d_ab, 4), "gm": round(d_gm, 4)}}})
    if m["black"] > FADE_BLACK:
        notes.append({"blackLift": m["black"]})
    if m["white"] < FADE_WHITE:
        notes.append({"whiteRollOff": m["white"]})
    return notes


def to_layer1(m):
    q = lambda v, lim: int(max(-lim, min(lim, round(v))))
    style, st = suggest_style(m)
    out = {"color-mode": style}
    if style == "mono":
        # per-hue numbers of a mono LUT are a colour-filter response, not saturation: not mapped
        return {**out, "contrast": q((m["midSlope"] - 1) / SCALE_CONTRAST, RANGES["contrast"]),
                "exposure-compensation": q(m["midGreyEv"] * 3, RANGES["ev_thirds"])}
    mean_sat = float(np.mean(list(m["saturation"].values())))
    depth = {h: q((r / mean_sat - 1) / SCALE_DEPTH, RANGES["depth"]) for h, r in m["saturation"].items()}
    mid = m["casts"]["midtones"]
    return {
        **out,
        "contrast": q((m["midSlope"] / st["slope"] - 1) / SCALE_CONTRAST, RANGES["contrast"]),
        "saturation": q((mean_sat / st["sat"] - 1) / SCALE_SATURATION, RANGES["saturation"]),
        "light-balance-for-white-balance": q(mid["ab"] / SCALE_WB_AB, RANGES["wb"]),
        "color-compensation-for-white-balance": q(mid["gm"] / SCALE_WB_GM, RANGES["wb"]),
        "exposure-compensation": q((m["midGreyEv"] - st["ev"]) * 3, RANGES["ev_thirds"]),
        **{f"color-depth-{h}": v for h, v in depth.items()},
    }


def to_layer2(lut):
    x = np.linspace(0, 1, 96)
    curve = luma(apply(lut, np.stack([x] * 3, -1)))
    # 3x3 matrix on a grid of inputs, after removing the tone curve (least squares)
    g = np.linspace(0.1, 0.9, 7)
    pts = np.array([[r, gg, b] for r in g for gg in g for b in g])
    out = apply(lut, pts)
    inv = np.interp(luma(out), curve, x)  # undo the curve on luminance
    scale = np.where(luma(out) > 1e-6, inv / np.maximum(luma(out), 1e-6), 1)[:, None]
    m, *_ = np.linalg.lstsq(pts, out * scale, rcond=None)
    return {"curve96": [round(float(c), 4) for c in curve], "matrix3x3": np.round(m.T, 4).tolist()}


def matrix_1024(m3):
    """3x3 float matrix (rows = output R, G, B) → the "rgb-matrix" wire text, 9 ints, clamped."""
    cells = [int(max(-MATRIX_LIMIT, min(MATRIX_LIMIT, round(v * MATRIX_ONE)))) for row in m3 for v in row]
    return ",".join(str(c) for c in cells)


def to_layer1_matrix(l1, l2):
    """Layer 1 without the colour sliders, plus the hardware matrix."""
    keep = ("color-mode", "contrast", "exposure-compensation")
    out = {k: v for k, v in l1.items() if k in keep}
    if out.get("color-mode") == "mono":
        return out   # a mono style ignores colour; a matrix would not survive it
    out["rgb-matrix-mode"] = "true"
    out["rgb-matrix"] = matrix_1024(l2["matrix3x3"])
    return out


def analyse(lut, name):
    m = measure(lut)
    l1, l2 = to_layer1(m), to_layer2(lut)
    return {"name": name, "size": int(lut.shape[0]), "measure": m, "layer1": l1,
            "layer1Matrix": to_layer1_matrix(l1, l2), "outsideLayer1": outside_layer1(m), "layer2": l2}


# ---------------------------------------------------------------- self test

def identity(n=17):
    a = np.linspace(0, 1, n)
    return np.stack(np.meshgrid(a, a, a, indexing="ij"), -1)


def synthetic(n=17):
    """Known look: warmer, less saturated, more contrast, a bit brighter."""
    x = identity(n)
    y = luma(x)[..., None]
    x = y + (x - y) * 0.75                                   # saturation down
    x = 0.5 + (x - 0.5) * 1.25                               # contrast up
    x = x + np.array([0.04, 0.0, -0.04])                     # amber cast
    x = x * 1.08                                             # brighter
    return np.clip(x, 0, 1)


def selftest():
    import os
    import tempfile
    ident_all = analyse(identity(), "identity")
    ident = ident_all["layer1"]
    assert ident.pop("color-mode") == "standard", ident
    assert all(v == 0 for v in ident.values()), f"identity should be all zero: {ident}"
    assert ident_all["outsideLayer1"] == [], ident_all["outsideLayer1"]
    im = [int(v) for v in ident_all["layer1Matrix"]["rgb-matrix"].split(",")]
    assert len(im) == 9 and all(abs(v - (MATRIX_ONE if i in (0, 4, 8) else 0)) <= 8 for i, v in enumerate(im)), im
    assert matrix_1024([[3, 0, 0], [0, 1, 0], [0, 0, -3]]) == "2048,0,0,0,1024,0,0,0,-2048", "clamped"
    # monochrome: luminance only → "mono" base, no colour-depth / WB keys
    x = identity()
    mono = np.repeat(luma(x)[..., None], 3, axis=-1)
    lm = analyse(mono, "mono")["layer1"]
    assert lm["color-mode"] == "mono" and "saturation" not in lm and "color-depth-red" not in lm, lm
    assert "rgb-matrix" not in analyse(mono, "mono")["layer1Matrix"], "no matrix on mono"
    # strongly saturated, punchy look → vivid base, small residual sliders
    y = luma(x)[..., None]
    viv = np.clip(0.5 + ((y + (x - y) * 1.3) - 0.5) * 1.1, 0, 1)
    lv = analyse(viv, "vivid")["layer1"]
    assert lv["color-mode"] == "vivid" and abs(lv["saturation"]) <= 1 and abs(lv["contrast"]) <= 1, lv
    # faded, split-toned look → flagged as outside layer 1
    fade = 0.1 + 0.8 * x + np.where(y < 0.5, -1, 1) * np.array([0.05, 0.0, -0.05])
    flags = {list(n)[0] for n in analyse(np.clip(fade, 0, 1), "fade")["outsideLayer1"]}
    assert flags == {"splitTone", "blackLift", "whiteRollOff"}, flags
    look = synthetic()
    # write and read back as .cube to test the parser too ([r][g][b] → red fastest)
    path = os.path.join(tempfile.mkdtemp(), "t.cube")
    n = look.shape[0]
    with open(path, "w") as f:
        f.write(f"TITLE \"selftest\"\nLUT_3D_SIZE {n}\n")
        for b in range(n):
            for g in range(n):
                for r in range(n):
                    f.write("%.6f %.6f %.6f\n" % tuple(look[r, g, b]))
    back = load(path)
    assert np.allclose(back, look, atol=1e-5), "cube round trip"
    l1 = analyse(back, "synthetic")["layer1"]
    assert l1["contrast"] > 0, l1
    assert l1["saturation"] < 0, l1
    assert l1["light-balance-for-white-balance"] > 0, l1
    assert l1["exposure-compensation"] > 0, l1
    assert abs(l1["color-compensation-for-white-balance"]) <= 1, l1
    l2 = analyse(back, "synthetic")["layer2"]
    assert len(l2["curve96"]) == 96 and len(l2["matrix3x3"]) == 3
    sm = [int(v) for v in analyse(back, "synthetic")["layer1Matrix"]["rgb-matrix"].split(",")]
    assert sum(sm[0:3]) > sum(sm[6:9]), f"amber look: grey gets more red than blue {sm}"
    print("lut_fit selftest ok:", json.dumps(l1))


def main(argv):
    if len(argv) > 1 and argv[1] == "--selftest":
        selftest()
        return
    if len(argv) < 2:
        print(__doc__)
        sys.exit(2)
    path = argv[1]
    name = argv[argv.index("--name") + 1] if "--name" in argv else path.rsplit("/", 1)[-1]
    print(json.dumps(analyse(load(path), name), indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main(sys.argv)
