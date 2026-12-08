# Develop spec, version 1

Develop applies a film look to a finished JPEG. The look is a 3D LUT (`.cube`) with a strength, followed by grain.
The camera app (G4) and Darkroom[01] Remote (R2) must produce the same picture from the same settings, so the
arithmetic is fixed below.

The reference implementation is `app/tools/mkcard.py`, in the functions `cube_parse`, `lut_apply` and `grain`. The
test vectors are in `fixtures/develop/`.

A reader matches the vectors when every channel is within 1 of the expected value. The camera app, Remote and the
reference all match them exactly.

The original picture is never changed. Develop always writes a copy.

## 1. `.cube` files (the subset that is read)

- Lines are trimmed. Empty lines and lines starting with `#` are skipped.
- `LUT_3D_SIZE N`, where 2 ≤ N ≤ 65, is required.
- `DOMAIN_MIN r g b` and `DOMAIN_MAX r g b` are optional. They default to `0 0 0` and `1 1 1`, and each max must be
  greater than its min.
- `TITLE "…"` is read for display.
- Any other keyword line, such as `LUT_IN_VIDEO_RANGE`, is skipped. A file with `LUT_1D_SIZE` is refused.
- After that come exactly N³ data lines of three numbers each. Red changes fastest, then green, then blue: entry
  `(r, g, b)` is line `r + g·N + b·N²`.
- A file with too few or too many data lines, or with a number that does not parse, is refused.

The camera app never ships third-party LUTs. A user may put their own `.cube` file on the card.

## 2. One pixel through the LUT

All the arithmetic below uses 64-bit floating point (`double`), in the order written. No FMA.

For each channel `c` of an 8-bit input `v`:

```
x  = (v / 255 − min_c) / (max_c − min_c), clamped to [0, 1]
s  = x · (N − 1)
i  = min(floor(s), N − 2)
f  = s − i
```

This gives `(ir, ig, ib)` and `(fr, fg, fb)`. Let `C(dr, dg, db)` be the LUT entry at `(ir+dr, ig+dg, ib+db)`.
Tetrahedral interpolation picks one of six tetrahedra. The comparisons are strict `>`, evaluated top to bottom:

| Condition | Output |
|---|---|
| fr > fg and fg > fb | (1−fr)·C000 + (fr−fg)·C100 + (fg−fb)·C110 + fb·C111 |
| fr > fg and fr > fb | (1−fr)·C000 + (fr−fb)·C100 + (fb−fg)·C101 + fg·C111 |
| fr > fg | (1−fb)·C000 + (fb−fr)·C001 + (fr−fg)·C101 + fg·C111 |
| fb > fg | (1−fb)·C000 + (fb−fg)·C001 + (fg−fr)·C011 + fr·C111 |
| fb > fr | (1−fg)·C000 + (fg−fb)·C010 + (fb−fr)·C011 + fr·C111 |
| otherwise | (1−fg)·C000 + (fg−fr)·C010 + (fr−fb)·C110 + fb·C111 |

Each output is summed left to right, one channel at a time.

**Strength** `k` is an integer 0…100. With `in = v / 255` and `lut` the interpolated value:

```
out = in + (lut − in) · (k / 100)
```

**To 8 bits:** `floor(clamp(out, 0, 1) · 255 + 0.5)`.

## 3. Grain

Grain is added after the LUT, on 8-bit values, using integer arithmetic only. It depends on the pixel's position in
the whole picture, never on how the work is split into tiles. That way the camera can work tile by tile and Remote
can work on many threads, and both get the same picture.

Inputs:
- `amount` A, an integer 0…100;
- `seed`, an unsigned 32-bit integer;
- `x` and `y`, the pixel's position in the full picture.

```
luma  = (54·r + 183·g + 19·b) >> 8                      0…255
w     = 255 − |2·luma − 255|                            0 at black and white, 255 at mid-grey
h     = fmix32((x·0x9E3779B1) xor (y·0x85EBCA77) xor (seed·0xC2B2AE3D))   all uint32, wrapping
n     = (h and 0xFFFF) − 32768                          −32768…32767
delta = (n · A · w · 16) / 835584000                    64-bit, truncated toward zero; |delta| ≤ 16
r, g, b each = clamp(channel + delta, 0, 255)           the same delta for all three channels (mono grain)
```

`fmix32` is the MurmurHash3 finaliser, with all products wrapping in 32 bits:

```
h ^= h >>> 16;  h *= 0x85EBCA6B;  h ^= h >>> 13;  h *= 0xC2B2AE35;  h ^= h >>> 16
```

`835584000` is `32768 · 100 · 255`.

## 4. Settings

The settings are given as `key=value` pairs, in the same style as a recipe:

| Key | Values | Default |
|---|---|---|
| `develop.lut` | File name under `DARKROOM/LUTS/` on the card, or a path in Remote | none, which means no LUT |
| `develop.strength` | 0…100 | 100 |
| `develop.grain` | 0…100 | 0 |
| `develop.seed` | uint32 | 1 |

Tying these keys to a profile, as `film.*` does, is planned for the roll screens.
