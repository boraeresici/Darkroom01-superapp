# Sony ILCE-6700 (a6700) v2.00 firmware: container analysis

> Target: `targets/sony-ilce/6700v20-BODYDATA.DAT`, 1,024,017,848 bytes,
> sha256 `d3c7db5b9b40c89b11ecf03addf0f6ff1d9b917acf9f55e46360462e86db847c`
> **Note:** after the analysis, the original `.DAT` was moved to the Trash (2026-12-02) because it is of no use to the a6000/a6500 / APK project. To redo the analysis, download the same file again from Sony and check it against the sha256 above.
> Date: 2026-12-02. Method: key-less structural analysis plus the shared ECB header layer that fwtool already knows publicly.
> **Not done / deliberately not attempted:** decrypting the body, searching for or deriving a key, bypassing the signature.
> Related: [01_sony_ilce_fw_teardown.md](01_sony_ilce_fw_teardown.md) (a6000/a6500, CXD90014).

---

## 1. Findings summary

| # | Finding | Confidence |
|---|---|---|
| 1 | The file is a **standard Sony UFU container**: `DATV/PROV/UDID/FDAT/DEND`. DEND = CRC32 over all bytes before DEND, and it **verifies**. | Certain (verified) |
| 2 | The **first 512 bytes of FDAT open with fwtool's public shared header key (`key_aes`, AES-ECB)**. The FDAT header is clean: `UDTRFIRM`, version `0100`, mode `U`/`N`, **header CRC verifies** (0x5D0B3237). | Certain |
| 3 | Header contents: **model `0x20030001`, region 0, firmware version 2.00**. Updater fs = 0x132000 bytes (1.2 MiB) at 0x200; firmware image = **0x3CB91800 bytes (971.6 MiB)** at 0x132200. | Certain |
| 4 | The body (from FDAT+512) is in a **chained cipher mode** (CBC-like): not a single repeated 16-byte block across ~1 GB, and entropy ≥ 7.9997 bits/byte in every MiB. On the a6000 (ECB), the same measurement shows 12% repeated blocks. | Very high |
| 5 | The FDAT payload ends in a **0x110-byte trailer**: payload − 0x110 = exactly 1,000,017 × 1024-byte blocks, which matches the block count the header's plaintext size requires. This is the same layout fwtool expects for gen-4 (**CXD90045**): `[IV 16 B][0x100 trailer]`. The 0x100 trailer is **probably an RSA-2048 signature** (inferred from size and position; not verified). | Layout certain; content is an inference |
| 6 | fwtool's CXD90045 body key **does not work** (`No decrypter found`). So the a6700 body is in a key domain other than gen-4, which fits the CXD90057 (BIONZ XR) generation. | High |
| 7 | Sony-PMCA-RE README: *"Devices based on the CXD90045 and CXD90057 architectures are not compatible, since their firmware is cryptographically signed."* **fwtool unpack, PMCA updatershell, the APK/`install` route and the tweak/`bk` commands do not apply** to the a6700. | Primary source (README) |
| 8 | Consequence for the app project: the a6700 **is not a target for the "single APK" project.** The project's target set remains a6000 + a6500 (CXD90014). | Certain |

---

## 2. UFU container map

| Chunk | Header @ | Data @ | Size | Content |
|---|---|---|---|---|
| magic | 0x0 | – | 8 | `89 55 46 55 0D 0A 1A 0A` (`\x89UFU\r\n\x1a\n`) |
| DATV | 0x08 | 0x10 | 4 | dataVersion 0x0100, isLens 0 (body firmware) |
| PROV | 0x14 | 0x1C | 4 | protocolVersion 0x0100 |
| UDID | 0x20 | 0x28 | 108 | 13 USB descriptors (table below) |
| FDAT | 0x94 | **0x9C** | 0x3D094510 (1,024,017,680) | encrypted firmware (section 3) |
| DEND | 0x3D0945AC | 0x3D0945B4 | 4 | CRC32 = `0xEABB5F09` = crc32(file[0 : 0x3D0945AC]) ✔ |

The DEND CRC is an **integrity** check, not an authenticity one. The authenticity layer is the trailer inside FDAT (section 3.3).

### 2.1 USB descriptors (UDID), compared with older bodies

| Mode | a6000 v3.21 | a6500 v1.06 | **a6700 v2.00** |
|---|---|---|---|
| shared | 0x0448, 0x047D | 0x0448, 0x047D | **0x0448, 0x047D** |
| model-specific normal | 0x07BF–0x07C6 (8) | 0x0AB9/0ABA, 0x0800/01, 0x0806/07, 0x077C/7D, 0x0AC3/C4 (10) | **0x0D15/16, 0x0D19/1A, 0x0DA4/A5, 0x0E0A/0E, 0x0E72/76 (10)** |
| updater | 0x03E2 | 0x03E2 | **0x03E2** |

VID is 0x054C (Sony) throughout. The updater-mode PID is the same (0x03E2, one of PMCA-RE's `SONY_ID_PRODUCT_UPDATER = [0x033a, 0x03e2]`). **This does not mean the protocol is compatible.** The update image is signed, and PMCA-RE explicitly lists these bodies as incompatible. Do not run `pmca-console updatershell/firmware` against the a6700.

The USB modes that map to each PID (MTP / mass storage / PC Remote / UVC streaming and so on) **are not stated in the file**. If needed, read them read-only from the device by watching the enumeration (macOS: `ioreg -p IOUSB -l` / `system_profiler SPUSBDataType`).

---

## 3. FDAT: layers

```
FDAT payload (0x9C .. 0x3D0945AC)
├─ [0x000 .. 0x200)   AES-ECB(key_aes) header layer  ← opens with fwtool's public key
│    ├─ u16 block checksum (0x5E63)  u16 size|last (1020, last=0)
│    └─ FdatHeader[0:508]  (the last 4 bytes fall into the next layer; on all known images they are 0, and the CRC verifies)
├─ [0x200 .. 0x3D094400) body layer: one chained (CBC-like) stream with a different key
│    = 1,000,017 × 1024-byte framed blocks (each: u16 sum, u16 size|last, 1020 data bytes)
│    plaintext: updater fs (0x132000) + firmware (0x3CB91800)
└─ [0x3D094400 .. end)  0x110 trailer
     ├─ 0x10  IV (gen-4 convention: fwtool AesCbcCrypter reads the IV at file −0x110)
     └─ 0x100 trailer, probably a signature (RSA-2048 size)
```

### 3.1 FdatHeader (clean, CRC ✔)

| Field | a6000 v3.21 | a6500 v1.06 | **a6700 v2.00** |
|---|---|---|---|
| magic / version | UDTRFIRM / 0100 | UDTRFIRM / 0100 | **UDTRFIRM / 0100** |
| modeType / luwFlag | U / N | U / N | **U / N** |
| model | 0x41030035 | 0x61030035 | **0x20030001** |
| region | 0 | 0 | **0** |
| firmware version | 3.21 | 1.06 | **2.00** |
| fs[0] 'U' (updater) | 0x200, 0x23000 (140 KiB) | 0x200, 0x26000 (152 KiB) | **0x200, 0x132000 (1.2 MiB)** |
| fs[1] 'P' | 0x200, 0 | 0x200, 0 | **0x200, 0** |
| firmware | 0x23200, 202.2 MiB | 0x26200, 270.1 MiB | **0x132200, 971.6 MiB** |
| body layer | DoubleAES-ECB (CXD90014) | DoubleAES-ECB (CXD90014) | **chained, unknown key** |
| FDAT trailer | none (payload = N×1024) | none | **0x110 (IV + 0x100)** |

Notes:
- The header format **has not changed** from gen-2/3 through the a6700. Sony kept the same `UDTRFIRM 0100` structure and the same ECB header layer, and changed only the body layer and the signature.
- The updater fs is **8× larger** (140 KiB → 1.2 MiB), so the in-camera update program is substantially different or larger. Its content is inside the body layer and cannot be seen.
- The firmware image is ~3.6× the a6500's. No content inference is made (it is encrypted, and we can't tell whether it is compressed).
- The model ID uses a different "family" pattern from older bodies (`0x2003_0001` vs `0x?103_0035`). How the bytes break down is not known; no interpretation is made.

### 3.2 Body layer: cipher-mode evidence

| Measurement (`tools/datscan.py`) | a6000 v3.21 | a6500 v1.06 | **a6700 v2.00** |
|---|---|---|---|
| 16-byte blocks | 13,311,744 | 17,777,664 | **64,001,105** |
| unique blocks | 11,721,930 (88%) | 15,597,884 (88%) | **64,001,080 (≈100%)** |
| repeated runs (≥4 blocks) | 19,042 | 22,679 | **1** |
| bytes in runs | 8.4 MiB | 9.3 MiB | **416 B** |
| MiB with entropy < 7.9 | 17 | 17 | **0** (min 7.9997) |

- On the a6700, all 25 repeated blocks are in **one run**: the 0x1A0 bytes at FDAT 0x60..0x200 = `71c6a0e6 1174f1eb 8b785547 0393bb56` ×26. That is AES-ECB(key_aes, 16×00), the zero padding of the header layer. Outside that run **there is not a single repeat**.
- A 1 GB raw firmware would contain many zero/FF regions, so there is no ECB in the body. The body is either chained (CBC/CTR/XTS-like) or compressed and then encrypted. The gen-4 analogy (fwtool `AesCbcCrypter`) suggests **CBC**.

### 3.3 Trailer and signature

- fwtool's gen-4 decrypt reads the IV at `seek(-0x110, end)` and treats everything before it as the body. The a6700 satisfies that arithmetic **exactly**. On the a6000/a6500, by contrast, the body is a multiple of 1024 with no trailer, so the 0x110 version does not fit.
- The remaining 0x100 bytes are **not used** by fwtool (it does not decrypt gen-4 encrypt). The PMCA-RE README says these architectures are "cryptographically signed". The 256-byte size matches an RSA-2048 signature. **Interpretation:** the camera most likely verifies a signature before writing the update, so **even if the body were decrypted, a modified firmware would not be accepted.** This explains why the custom-firmware path is closed on these bodies.

---

## 4. What can and can't be done

| Topic | a6000 / a6500 (CXD90014) | a6700 (CXD90057 generation) |
|---|---|---|
| Read the container/header | ✔ | ✔ (this document) |
| Open the body / partitions (fwtool unpack) | ✔ | ✘ unknown key, outside fwtool |
| Android / Scalar API surface, JNI, Ghidra | ✔ (report 01) | ✘ no content |
| Modified firmware write | technically possible (not done) | ✘ signed |
| PMCA updatershell (`info/install/tweak/bk`) | ✔ | ✘ README: not compatible |
| PlayMemories Camera Apps / APK | ✔ | ✘ the a6700 has no PMCA app platform (no app store or APK layer on the body) |
| Single-APK project | **target** | **out of scope** |

Supported routes for the a6700 (as features **from outside the body**, not firmware RE):
1. **Sony Camera Remote SDK / PC Remote (official)**: tethered control over USB/network, for exposure, shutter, focus, interval/bracketing and so on, done by the host. Check that the a6700 is on the supported-models list in the SDK's own documentation (**not verified here**).
2. **Wi-Fi/BT remote protocols** (Creators' App ecosystem): an official API isn't published. They can be studied by observing traffic from your own device, but that is separate work, not part of this file.
3. **Official release notes:** what changed in v2.00 is in Sony's release notes; the file can't show it.

Not done here and not recommended: searching for a body key in the firmware or a device dump, side-channel or fault attacks, bypassing signature verification. Besides legal and warranty risk, a bad write can **permanently brick** a body (with no recovery mode).

---

## 5. Tool steps (reproducible)

```bash
RE=~/Projects/rea-works/targets/sony-ilce
PY=~/Projects/rea-works/tools/.venv-sony/bin/python
FW=~/Projects/rea-works/tools/fwtool.py

# 1) fwtool: try every known crypter → "No decrypter found" (expected)
#    log: work6700/fwtool.log

# 2) Container + statistics (key-less), ~100 s for 1 GB
python3 -I $RE/tools/datscan.py $RE/6700v20-BODYDATA.DAT $RE/work6700/scan
#    → chunks.txt, summary.json (chunks, DEND CRC, top repeated blocks, head/tail hex),
#      blocks.tsv (entropy/unique per MiB), runs.tsv (repeated-cipher runs)
#    references: work6700/scan_6000ref, work6700/scan_6500ref

# 3) Clean header layer (fwtool's public key_aes only, 512 bytes)
$PY -I $RE/tools/fdathdr.py $FW $RE/6700v20-BODYDATA.DAT $RE/work6700/fdat_hdr512_plain.bin
#    → model/version/fs/firmware offsets, header CRC, tail=0x110 MATCH
#    all three bodies side by side: work6700/fdathdr.txt
```

Output files (`work6700/`):

| File | Content |
|---|---|
| `fwtool.log` | fwtool unpack attempt (No decrypter found) |
| `scan/` | a6700 container/statistics outputs |
| `scan_6000ref/`, `scan_6500ref/` | same measurements, a6000/a6500 reference |
| `fdathdr.txt` | header comparison for the three bodies |
| `fdat_hdr512_plain.bin` | the opened 512-byte header layer (contains no firmware) |
| `unpack/` | empty fwtool output directory |

---

## 6. Next steps (optional)

1. If an a6700 is at hand: read-only USB enumeration in each USB mode → a PID ↔ mode table (filling in section 2.1).
2. Check the Camera Remote SDK supported-models list and API scope against the a6700; if it fits, a separate "a6700 = host-side control" track (**separate from** the single-APK project).
3. When a new a6700 firmware (v2.01+) comes out, run `fdathdr.py` + `datscan.py` and compare: header model/version, updater fs size, trailer layout. If the header stays the same and only the body changes, the format is stable.
4. If public research on CXD90057 firmware structure emerges (e.g. documented formats only), cross-check it against this document. Do not accept claims without verification.
