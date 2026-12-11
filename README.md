# Darkroom[01] SuperApp

*Pronounced "Darkroom zero-one". On the camera the app is called **Darkroom[01]**; "SuperApp" tells it apart from
its companion, **Darkroom[01] Remote** (in development). Slug / CLI name: `darkroom01`, package `pmca.superapp`.*

> [!CAUTION]
> **Not safe to use yet.** Development of the current feature set is complete and the project is now at the
> **camera-testing stage**: no feature has been verified on a real a6000 or a6500. The app may freeze or reboot the
> camera, change its settings, or fail to save frames. **Do not use it** for a shoot that matters, with a card holding
> data you cannot lose, or on your only camera. If you want to try it, use an empty or backed-up card, keep a spare
> battery ready, and start with the diagnostics dump (*Device info → Save diagnostics dump*). Use at your own risk:
> no warranty and no liability, see the [disclaimer](#disclaimer).
>
> What has been confirmed on a camera so far is tracked in the **[camera test status](#camera-test-status)** table:
> treat every feature without a ✅ there as unproven.

**One APK for the Sony a6000 and a6500**: film-style colour recipes, Holy Grail time-lapse, focus stacking, bracketing,
bulb timer, an astro helper, clean HDMI and a HUD. It runs on PlayMemories Camera Apps / OpenMemories and brings
together what the camera's own menus lack or do only halfway.

> **Status:** 0.5.3 test build ([`dist/darkroom01-0.5.3.apk`](dist/)). The code and its JVM tests are done; **nothing
> has run on a camera yet.** Everything marked ⚠ is waiting for verification on the body.

<table>
<tr>
<td><img src="docs/img/live.svg" width="320" alt="Live view and HUD"></td>
<td><img src="docs/img/menu.svg" width="320" alt="Main menu"></td>
<td><img src="docs/img/interval.svg" width="320" alt="Interval and Holy Grail"></td>
</tr>
<tr>
<td align="center">Live view + HUD</td>
<td align="center">Main menu (MENU)</td>
<td align="center">Interval + Holy Grail</td>
</tr>
<tr>
<td><img src="docs/img/running.svg" width="320" alt="Sequence running"></td>
<td><img src="docs/img/astro.svg" width="320" alt="Astro, red night UI"></td>
<td><img src="docs/img/rawguard.svg" width="320" alt="a6000 RAW-only prompt"></td>
</tr>
<tr>
<td align="center">Sequence running</td>
<td align="center">Astro (red night UI)</td>
<td align="center">a6000 RAW-only prompt</td>
</tr>
</table>

<sub>The sample screens are not device captures. They are drawn with the `MenuView` / `HudView` measurements for the
640×480 frame buffer (`app/tools/mkscreens.py`), and the values are examples. The camera shows that buffer stretched
horizontally on its 16:9 LCD. The screens show the Turkish UI; English is the default (see Language below).</sub>

## Compatibility

The app needs **PlayMemories Camera Apps**, the Android-based app platform inside the camera. Every a6xxx has a
BIONZ X processor, so the processor is not what decides it: the app platform is. Sony dropped it from the newer bodies.

| Body | Status |
|---|---|
| **a6000**, **a6500** | Target bodies. Built and tested against their firmware (a6000 3.21, a6500 1.06) |
| a6300, a5100, a5000 | Have the app platform, so the APK may install, but **never tried**: no support |
| a7 / a7 II families, NEX-5R/5T/6, RX100 III–V, RX10 II–III, RX1R II, HX/WX compacts | Same: app platform present, **never tried** |
| a6100, a6400, a6600, a6700 | **Cannot run it**: no PlayMemories Camera Apps |

The same list is in the app under *About*.

Trying another body? **[docs/BODIES.md](docs/BODIES.md)** has the full body list (sensor width, other apps
reported, install route), a per-body test checklist, the install route check, what the menus hide on which body,
and the plan for the small fixes other bodies need.

## Menu flow

```mermaid
flowchart LR
    L["Live view<br/>grid · frame · histogram"] -- MENU --> M["Main menu<br/>Darkroom[01] — Modes"]
    M -- "MENU (at root)" --> L
    M --> R["Recipe (colour)"]
    M --> P["Profiles"]
    M --> I["Interval / time-lapse"]
    M --> F["Focus stack"]
    M --> B["Exposure bracket"]
    M --> U["Bulb timer"]
    M --> A["Astro"]
    M --> H["Clean HDMI"]
    M --> D["Display (HUD) · Device info"]
    M --> X["Exit<br/>settings restored"]
    R -- "Save as profile" --> P
    A -- "Send to Bulb" --> U
    A -- "Send to Interval" --> I
    I -- Start --> G{"a6000 +<br/>RAW only?"}
    F -- Start --> G
    B -- Start --> G
    U -- Start --> G
    G -- no --> S["Sequence running<br/>12 / 300"]
    G -- "yes: ask" --> Q["Switch to RAW+JPEG / start anyway / cancel"]
    Q --> S
    S -- "MENU / ● : stop" --> M
```

**Keys:** ▲▼ select · ◀▶ (or the control wheel / top dial) change · ● confirm · MENU back. In live view C1 toggles the
grid, C2 cycles the frame (none → 2.39 → 16:9 → 4:5 → 1:1) and DISP hides the HUD. The shutter button stays with the
camera even while the menu is open.

## How it fits together

```mermaid
flowchart LR
    subgraph CAM["Camera (a6000 / a6500)"]
        APP["Darkroom[01] SuperApp<br/>recipes · sequences · rolls · develop"]
        API["Remote API ⚠<br/>port 8080, 0.7"]
        APP --- API
    end
    CARD[("Memory card<br/>DCIM/ · DARKROOM/")]
    SPECS["docs/specs<br/>file + API specs, test fixtures"]
    APP -- "writes pictures, ROLLS.CSV,<br/>FRAMES.CSV, profiles" --> CARD
    CARD -- "card reader" --> PY["darkroom_contact.py<br/>contact sheets"]
    CARD -- "card import" --> REM["Darkroom[01] Remote<br/>desktop"]
    API -. "Wi-Fi, paired" .-> REM
    SPECS -. "tested against" .-> APP
    SPECS -. "tested against" .-> REM
```

The two apps share specs, not code. The camera app never needs the Remote: everything it records is plain files on
the card. ⚠ The API is written and tested on a laptop (`app/test/sim.sh`), not yet served on the camera.

## Features

### Colour

**Recipe**: builds the camera's JPEG look from its own picture settings.
- Written in two steps: first the style keys (Creative Style, Picture Effect, Pro Color), then everything else, so a
  style change cannot reset the fine settings that follow it. The camera is then read back, and any value it did
  not take is reported on screen.
- Creative Style, contrast, saturation and sharpness.
- White balance with colour temperature and the A-B / G-M shift. ⚠ The firmware has two key sets for the shift; which
  one matches the camera's own WB menu is still open, so the recipe page lets you pick one (stored) for comparing
  on the body.
- **Colour matrix** ⚠: the camera's hardware 3×3 RGB mix (`rgb-matrix`, 1024 = 1.0), applied inside the camera at no
  cost per frame. Presets (warm, cool, muted, rich, teal & orange) or edit the nine cells; a hint shows when a row
  no longer keeps grey neutral.
- **Advanced (hardware)** ⚠: sharpness gain, lens-correction levels and, on the a6500, Pro Color, when the body
  reports them.
- Picture Effect with its sub-settings (toy camera tone, soft focus level, partial colour, and so on).
- DRO with level, and exposure compensation.
- 6-channel colour depth (R, G, B, C, M, Y).
- ISO AUTO minimum shutter speed, set by hand or **following the zoom**: 1 / (1.5 × focal length), shifted by up to
  two stops either way (rule from OM-Kamera). Updated whenever the lens reports a new focal length.
- Only the values the body reports are offered: every option comes from its `*-values` / min-max lists.

**Profiles**: an unlimited number of saved recipes.
- Load, update (overwrite with the current settings) and delete.
- Starter recipes derived from film tones: soft negative, cool chrome, warm portrait, hard mono, two instant-film
  looks, warm Polaroid, faded cool, portrait film, night mono, and a reset to Standard.
- **Settings packs:** the recipe plus EV, ISO, drive mode, focus mode and long-exposure NR, saved under a name and
  loaded back in one step. Only the settings that differ are written; the picture quality is never part of a pack.

**LUT analysis (laptop only):** `app/tools/lut_fit.py` turns a `.cube` / HaldCLUT film LUT into recipe settings. It
also lists what the camera cannot reproduce, such as split toning or lifted blacks, and gives a second version that
uses the hardware colour matrix instead of the colour sliders. LUT files never go into the repo or the APK.

**Film rolls (groundwork, 0.5.0):** the core of a coming roll mode is in and tested, without screens yet: a film shelf
(negative, slide, B&W, instant, your own, recently used first) with box ISO and suggested length for each profile, roll
counting for 12 / 24 / 36 frames or unlimited, push / pull, a roll file that survives a pulled battery, a per-roll log
(`DARKROOM/ROLLS.CSV`), JPEG / RAW pairing from the card index and quality warnings (RAW only means no film look).
On a laptop, `app/tools/darkroom_contact.py` turns that log and the DCIM folder into one folder per roll with a
contact sheet; the originals are never changed. The shelf, roll screens and meter needle come after the camera tests.
The card files are documented in [docs/specs](docs/specs/README.md) so other programs can read them too, with a
small test card that the Java code, `darkroom_contact.py` and the companion app are all tested against.

**Develop and remote access (groundwork, 0.5.2–0.5.3):** the core of two 0.7 features is in and tested, with no screens and
no network yet:
- **Develop:** a film `.cube` LUT (at a chosen strength) and seeded grain applied to a finished JPEG, written as a
  copy (`_D`); the original is never changed. The LUTs are your own files in `DARKROOM/LUTS/` on the card. The pixel
  rules are in [docs/specs/develop.md](docs/specs/develop.md), so Darkroom[01] Remote develops a picture exactly
  like the camera does.
- **Remote API:** a small HTTP API on the camera (status, settings, shutter, profiles, rolls, pictures), paired with
  a 6-digit code shown on the screen. It can only change the same settings a settings pack holds, and never formats
  the card. Spec: [docs/specs/remote-api.md](docs/specs/remote-api.md). Until it runs on the camera, `app/test/sim.sh`
  serves it on a laptop with a pretend camera.

### Sequences

**Interval / time-lapse**
- Software timer on absolute time: each frame is scheduled from the start time, so the timing does not drift.
- Unlimited frame count, a start delay, or a **start at a clock time** (hh:mm, next day if it has passed). The time
  comes from the camera's own clock, because the system clock on these bodies counts from boot.
- On the a6500, it can also use the body's **built-in interval** mode.
- **Long-exposure NR guard:** with NR on, every exposure of 1 s or longer is followed by a dark frame of the same
  length. The app either turns NR off for the run (and back on afterwards) or raises the interval so frames are
  not skipped.
- **Shot log:** `DARKROOM/LOG.CSV` on the card (pmca-timelapse format, so its desktop tools read it). Written
  only between frames, opening and closing the file each time.

**Holy Grail** (inside Interval) ⚠: follows a sunset or sunrise from the camera's meter.
- The screen stays on while it runs, even with screen dimming chosen: the live meter may stop when the display is
  off.
- Changes exposure by at most 1/3 EV per frame.
- When it gets darker, it lengthens the shutter first (up to half the interval), then raises ISO up to a set
  maximum. When it gets brighter, it does the reverse.
- The decision logic and its tests come from pmca-timelapse (MIT).

**Focus stack** (a6500 only): moves focus step by step and takes a frame at each step.
- Step size, direction (near → far or far → near) and frame count; can switch to MF at the start.
- Stops at the end of the lens.
- Disabled on the a6000, because `shiftFocusPosition` freezes that body.

**Exposure bracket**
- 3–9 frames, using exposure compensation (P/A/S) or shutter speed (M/S).
- Choice of step size; the frame order is shown before starting. Returns to the starting exposure afterwards.

**Bulb timer** ⚠: timed exposures in BULB, with a repeat count and an interval between exposures.

**Screen dimming:** during long sequences the LCD / viewfinder turns off after 5 s.
- A key press wakes it for 5 s and shows the battery level, without stopping the sequence.
- The screen is turned back on even if the app crashes.

### Helpers

**Astro**
- Maximum shutter speed by the 500 rule and the NPF rule.
- Focal length and aperture come from the lens, or are entered manually. Pixel pitch comes from the sensor
  resolution.
- **Focus to infinity** (a6500).
- Sends the result to Bulb or Interval in one step.

**Clean HDMI** ⚠: a UI-free picture for a webcam setup or an external recorder.
- Either nothing is drawn on any screen, or the overlay is turned off on HDMI only, leaving the LCD usable.
- Can start automatically when the cable is plugged in.

**Live exposure and focus aids** ⚠: computed in software from the live view.
- **Zebra** stripes above 70–100 % brightness.
- **Focus peaking** in three sensitivities and four colours, for manual focus.
- **Colour map**, one of two:
  - **False colour**: purple/blue shadows, green middle grey, pink skin tones, yellow/red highlights close to
    clipping.
  - **EL Zone**: one colour per stop from 18 % grey (−6 to +3), red where it clips. A JPEG frame holds only about
    2.5 stops above grey, so the scale ends there.
- Frames come from the camera's preview sequence (JPEG, about 4 per second) and are analysed on a background
  thread.
- The aids pause while the menu is open, during sequences and while the shutter button is pressed, so the
  camera never shoots with the preview sequence running.

**HUD**
- Rule-of-thirds grid, or your own grid from `DARKROOM/GRID.TXT` on the card (vertical and horizontal lines,
  free lines and circles, as fractions of the frame), and aspect frames (2.39:1, 16:9, 4:5, 1:1).
- Live luminance histogram.
- Level line on the a6500 (green within ±1°).
- **Status icons** (top right, our own simple vector shapes): bulb timer (elapsed / set time while an
  exposure is held), MF, card (remaining shots, write mark, no card / full), battery. Hidden while the value is
  unknown; urgent states blink in red. ⚠ The remaining shots are an estimate from the free space and the
  quality, and how the body reports the card is still to check. ⚠ AF searching / locked / failed and the heat
  warning are drawn but have no source yet (they need camera API calls not used so far), so they stay hidden.
- **Red night UI** for astro work. It changes only the app's overlay, not the live view.

### Language

- **English** (default) or **Turkish**, chosen at the top of *Display (HUD) → Language*. The menu restarts from
  the top in the new language; the choice is kept.
- Menus, hints and messages are translated. Logs, the CSV shot log and the diagnostics dump stay in English.
- ⚠ Whether the camera's font shows the Turkish letters ş, ğ and ı is not confirmed yet. English uses plain
  letters only, which is one reason it is the default.

### Safety and diagnostics

- **Settings are always restored:**
  - Every setting the app writes goes back to its earlier value on exit. Settings you change yourself on the camera
    are left alone. You can choose to keep the new settings instead.
  - After a crash or a pulled battery, the backup is restored at the next launch.
- **a6000 guards:**
  - Focus moves are blocked, because they freeze that body.
  - Before any sequence with RAW-only quality, the app asks: switch to RAW+JPEG (restored on exit), start anyway, or
    cancel.
- **No firmware writes:** calls such as `ScalarProperties.set*`, `resetAll`, `requestPowerOff` or formatting do not
  exist in the code.
- **About:** version, supported and unsupported bodies, the not-yet-tested warning and credits.
- **Device info:** body capabilities, key codes, unrecognised keys (for mapping a gimbal or remote), focus-drive
  parameters, quality setting, lens values and all camera parameters.
- **Diagnostics dump:** writes `DARKROOM/CAPS-<MODEL>.TXT` to the card.
  - It holds the app's view of the body, then a read-only probe of the Sony API (getters, parameters, classes,
    methods, constants).
  - Each call's name is written before the call, so if the camera hangs, the last line shows which call did it.

### Body support

| Feature | a6000 | a6500 |
|---|:-:|:-:|
| Recipe, Profiles, HUD, screen dimming | ✅ | ✅ |
| Interval (software) | ✅ | ✅ |
| Interval (built-in) | — | ✅ |
| Holy Grail | ✅ ⚠ | ✅ ⚠ |
| Focus stack | ❌ (freezes the body) | ✅ |
| Exposure bracket | ✅ | ✅ |
| Bulb timer | ✅ ⚠ | ✅ ⚠ |
| Astro | ✅ (no focus to infinity) | ✅ |
| Clean HDMI | ✅ ⚠ | ✅ ⚠ |
| Level line | — | ✅ |
| Zebra / focus peaking / false colour | ✅ ⚠ | ⚠ (unknown) |
| Colour matrix, sharpness gain, lens correction | ✅ ⚠ | ✅ ⚠ |
| Pro Color | — | ✅ ⚠ |

⚠ = the logic is tested; the body's behaviour still has to be confirmed on the camera. A gimbal (e.g. Zhiyun
Weebill 3S) works through the camera's own interface; how it behaves while the app is open will be checked on the body.

## Install the test build

The ready-made APK of the current version is in [`dist/`](dist/):

| File | |
|---|---|
| `dist/darkroom01-0.5.3.apk` | Darkroom[01] 0.5.3, package `pmca.superapp`, v1-signed |
| `dist/SHA256SUMS` | Checksum: `shasum -a 256 -c SHA256SUMS` inside `dist/` |

Before installing, read the warning at the top. Use a card with nothing you need on it, and keep a spare battery.

- **a6000** (firmware 3.21): `pmca-console install -f dist/darkroom01-0.5.3.apk` over USB
  ([Sony-PMCA-RE](https://github.com/ma1co/Sony-PMCA-RE)).
- **a6500** (firmware 1.06): the plain USB installer is closed on this firmware. The path read from the
  Sony-PMCA-RE source, **not tried yet**:
  1. `pmca-console updatershell` starts a shell from the updater partition; the main firmware is not changed.
  2. In that shell, back up first (`info`, `backup`).
  3. Then either `install` the APK, or use `tweak` → *Enable USB app installer* (one reversible byte) and install as
     on the a6000.
- **First run:** open *Device info → Save diagnostics dump* before anything else. If the camera hangs, the last line
  of `DARKROOM/CAPS-<MODEL>.TXT` names the call that did it.
- **Updates:** a newer APK signed with the same key installs over this one, and profiles are kept. Uninstall with
  the camera's own *Application Management* menu.

## Camera test status

Filled in as features are tried on a real body. Until a row has ✅ for your body, treat it as unproven (see the
warning at the top).

⬜ not tried yet · ✅ works · ❌ fails (see notes) · ➖ not on this body

| Feature | a6000 | a6500 | Notes |
|---|:-:|:-:|---|
| Install and launch | ⬜ | ⬜ | |
| Diagnostics dump | ⬜ | ⬜ | Run first |
| Turkish letters on screen (ş ğ ı) | ⬜ | ⬜ | Only matters for the Turkish UI |
| Settings restored on exit / after a crash | ⬜ | ⬜ | |
| Recipe (all fields reach the JPEG) | ⬜ | ⬜ | |
| Two-step recipe write, refused-value notice | ⬜ | ⬜ | Does a style change reset contrast etc.? |
| WB shift: which key set matches the WB menu | ⬜ | ⬜ | Compare both settings on a grey card |
| Colour matrix (JPEG and live view) | ⬜ | ⬜ | Value range, order against Creative Style |
| Sharpness gain, lens correction, Pro Color | ⬜ | ⬜ | Pro Color: a6500 only |
| ISO AUTO min. shutter following the zoom | ⬜ | ⬜ | Focal length unit |
| Profiles and starter recipes | ⬜ | ⬜ | |
| Interval, software timer | ⬜ | ⬜ | |
| Interval, built-in | ➖ | ⬜ | |
| Start at a clock time | ⬜ | ⬜ | Camera clock read |
| Long-exposure NR guard | ⬜ | ⬜ | |
| Shot log `LOG.CSV` (no lost frames) | ⬜ | ⬜ | |
| Holy Grail | ⬜ | ⬜ | Meter sign and rate |
| Focus stack | ➖ | ⬜ | Blocked on the a6000 |
| Exposure bracket | ⬜ | ⬜ | |
| Bulb timer | ⬜ | ⬜ | Hold / release |
| Astro: 500 / NPF, send to Bulb / Interval | ⬜ | ⬜ | Focal length unit |
| Astro: focus to infinity | ➖ | ⬜ | |
| a6000 RAW-only prompt | ⬜ | ➖ | |
| Clean HDMI | ⬜ | ⬜ | |
| Screen dimming | ⬜ | ⬜ | |
| HUD: grid, frames, histogram | ⬜ | ⬜ | |
| HUD status icons (bulb timer, MF, card, battery) | ⬜ | ⬜ | Remaining-shot estimate against the body's count |
| Level line | ➖ | ⬜ | Roll unit and sign |
| Zebra / focus peaking / false colour / EL Zone | ⬜ | ⬜ | a6500 may give no frames |
| Settings packs (save, load) | ⬜ | ⬜ | |
| Card grid (GRID.TXT) | ⬜ | ⬜ | |
| Own shutter while zebra is on | ⬜ | ⬜ | |

## Versions

| | |
|---|---|
| Darkroom[01] | **0.5.3** test build, not camera-tested (`VERSION`). History: [CHANGELOG.md](CHANGELOG.md) |
| Package | `pmca.superapp` (unchanged, so updates install over earlier versions) |
| a6000 | firmware 3.21, Android 2.3.7 / API 10, install with `pmca-console install` |
| a6500 | firmware 1.06, Android 4.1.2 / API 16, install through `pmca-console updatershell` |
| APK | minSdk 10, targetSdk 10, v1 signature only, ~128 KiB |
| Build tools | OpenJDK 17, Android build-tools 36.1.0, platform android-36 (used only for `api-versions.xml` / `android.jar`) |

## Quick start

```sh
cd app
./build.sh test      # JVM tests + build + checks → build/superapp.apk and build/darkroom01-<version>.apk
./build.sh dist      # the same, then copies the APK to dist/darkroom01-<version>.apk with its SHA-256
./test/sim.sh 8080   # the remote API on this laptop with a pretend camera (curl http://127.0.0.1:8080/api/system)
```

- **Sony API stub:** the build compiles against `scalar-common-stub.jar`, taken from firmware analysis and kept out
  of the repo. Point the build at its folder with `SONY_SDK=/path/to/sdk`, or put that path on one line in
  `app/local.sdk` (gitignored).
- **Signing key:** `app/keys/superapp.keystore` is generated on the first build and is not committed. Back it up: an
  update signed with a different key will not install over an existing one.
- **More detail:** testing on a laptop (FakeBackend + keyboard), installing on the camera and the list of items to
  verify on the body are in [app/README.md](app/README.md) (Turkish).

## Repository layout

```
app/          the app: src/, test/ (JVM tests, API simulator), tools/ (apicheck, verify, lut_fit, darkroom_contact, mkcard, mkscreens, mkmocks), licenses/, build.sh
dist/         the test build of the current version (APK + SHA256SUMS)
docs/BODIES.md  body checklist: other PMCA bodies, install routes, hidden features, fix plan
docs/specs/   card file specs (rolls, frame marks, film info, content item, develop, remote API) + shared test fixtures
docs/img/     README sample screens (SVG, generated by app/tools/mkscreens.py)
```

## Development status

The project is under active development. Features, menus and behaviour may change from one build to the next, and the
test builds in `dist/` are not stable releases. Camera test results are added to the
[camera test status](#camera-test-status) table as they come in; changes are listed in [CHANGELOG.md](CHANGELOG.md).

## Disclaimer

- **No warranty, no liability.** The software is provided "as is", without warranty of any kind (see
  [LICENSE](LICENSE)). The authors are not liable for any damage to a camera, lens, memory card or data, for lost or
  failed shots, or for any other loss that comes from installing or using it. You use it entirely at your own risk.
- **Not yet tested by its authors.** At this stage the app has not been tried on the authors' own cameras either.
  Nothing has been confirmed until the [camera test status](#camera-test-status) table shows ✅ for it.
- **Installing changes your camera.** Installing apps through Sony-PMCA-RE, and the a6500 updater-shell route in
  particular, is outside what Sony supports and may affect your warranty.
- **Not affiliated with Sony.** Sony, Alpha, BIONZ X and PlayMemories Camera Apps are trademarks of Sony Group
  Corporation. This project is not made, endorsed or supported by Sony.

## License and credits

- **Application code:** [GNU General Public License v3.0](LICENSE) (`GPL-3.0`). Free to use, study, modify and share;
  any distributed derivative must remain open-source under GPL-3.0.
- **File and API specs (`docs/specs/`):** [MIT License](docs/specs/LICENSE), kept separate from the camera app so
  companion apps (such as Darkroom[01] Remote) and third-party scripts can implement and test against the specs and
  fixtures without GPL copyleft obligations.
- **Third-party code:** parts taken from MIT-licensed projects (OM-Kamera, pmca-timelapse, OpenMemories and others) keep
  their own copyright notices and MIT license texts in [app/NOTICE.md](app/NOTICE.md) and `app/licenses/` (MIT is
  compatible with GPL-3.0).
- **Name and branding:** the "Darkroom[01]" name and branding are reserved by the author; forks or redistributions
  should use a different name. Other products with "Darkroom" in their name exist (for example an iOS photo editor, and
  HNGSeries' "Darkrooms" film-simulation app). Darkroom[01] SuperApp has no relation to them. Film and brand names used
  to describe a look belong to their owners; no affiliation is implied.
