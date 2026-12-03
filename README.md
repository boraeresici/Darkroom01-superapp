# Darkroom Super App

> [!CAUTION]
> **Not safe to use yet.** Development of the current feature set is complete and the project is now at the
> **camera-testing stage**: no feature has been verified on a real a6000 or a6500. The app may freeze or reboot the
> camera, change its settings, or fail to save frames. **Do not use it** for a shoot that matters, with a card holding
> data you cannot lose, or on your only camera. If you want to try it, use an empty or backed-up card, keep a spare
> battery ready, and start with the diagnostics dump (*Device info → Save diagnostics dump*). Use at your own risk.

**One APK for the Sony a6000 and a6500**: film-style colour recipes, Holy Grail time-lapse, focus stacking, bracketing,
bulb timer, an astro helper, clean HDMI and a HUD. It runs on PlayMemories Camera Apps / OpenMemories and brings
together what the camera's own menus lack or do only halfway.

> **Status:** 0.3.0 in development (branch `dev/0.3`). The code and its JVM tests are done; **nothing has run on a
> camera yet.** Everything marked ⚠ is waiting for verification on the body.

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
horizontally on its 16:9 LCD. The in-app UI is in Turkish.</sub>

## Menu flow

```mermaid
flowchart LR
    L["Live view<br/>grid · frame · histogram"] -- MENU --> M["Main menu<br/>Darkroom — Modes"]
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

## Features

### Colour

**Recipe**: builds the camera's JPEG look from its own picture settings, written in one `setParameters` call.
- Creative Style, contrast, saturation and sharpness.
- White balance with colour temperature and the A-B / G-M shift.
- Picture Effect with its sub-settings (toy camera tone, soft focus level, partial colour, and so on).
- DRO with level, and exposure compensation.
- 6-channel colour depth (R, G, B, C, M, Y).
- ISO AUTO minimum shutter speed.
- Only the values the body reports are offered: every option comes from its `*-values` / min-max lists.

**Profiles**: an unlimited number of saved recipes.
- Load, update (overwrite with the current settings) and delete.
- Starter recipes derived from film tones: soft negative, cool chrome, warm portrait, hard mono, two instant-film
  looks, warm Polaroid, faded cool, portrait film, night mono, and a reset to Standard.

**LUT analysis (laptop only):** `app/tools/lut_fit.py` turns a `.cube` / HaldCLUT film LUT into recipe settings. It
also lists what the camera cannot reproduce, such as split toning or lifted blacks. LUT files never go into the
repo or the APK.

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
- **False colour** exposure map: purple/blue shadows, green middle grey, pink skin tones, yellow/red highlights
  close to clipping.
- Frames come from the camera's preview sequence (JPEG, about 4 per second) and are analysed on a background
  thread.
- The aids pause while the menu is open, during sequences and while the shutter button is pressed, so the
  camera never shoots with the preview sequence running.

**HUD**
- Rule-of-thirds grid and aspect frames (2.39:1, 16:9, 4:5, 1:1).
- Live luminance histogram.
- Level line on the a6500 (green within ±1°).
- **Red night UI** for astro work. It changes only the app's overlay, not the live view.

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

⚠ = the logic is tested; the body's behaviour still has to be confirmed on the camera. A gimbal (e.g. Zhiyun
Weebill 3S) works through the camera's own interface; how it behaves while the app is open will be checked on the body.

## Versions

| | |
|---|---|
| Darkroom Super App | **0.3.0** in development; latest release 0.2.0 (`VERSION`). History: [CHANGELOG.md](CHANGELOG.md) |
| Package | `pmca.superapp` (unchanged, so updates install over earlier versions) |
| a6000 | firmware 3.21, Android 2.3.7 / API 10, install with `pmca-console install` |
| a6500 | firmware 1.06, Android 4.1.2 / API 16, install with `pmca-console updatershell` |
| APK | minSdk 10, targetSdk 10, v1 signature only, ~100 KiB |
| Build tools | OpenJDK 17, Android build-tools 36.1.0, platform android-36 (used only for `api-versions.xml` / `android.jar`) |

## Quick start

```sh
cd app
./build.sh test      # JVM tests + build + checks → build/superapp.apk and build/superapp-<version>.apk
```

- **Sony API files:** the build needs the Sony API stub jar and the `ScalarCompat` sources. These come from firmware
  analysis and are kept out of the repo.
- **Signing key:** `app/keys/superapp.keystore` is generated on the first build and is not committed. Back it up: an
  update signed with a different key will not install over an existing one.
- **More detail:** testing on a laptop (FakeBackend + keyboard), installing on the camera and the list of items to
  verify on the body are in [app/README.md](app/README.md) (Turkish).

## Repository layout

```
app/          the app: src/, test/, tools/ (apicheck, verify, lut_fit, mkscreens), licenses/, build.sh
docs/img/     README sample screens (SVG, generated by app/tools/mkscreens.py)
```

## License and credits

- The code is this project's own. Parts taken from MIT-licensed projects (OM-Kamera, pmca-timelapse, OpenMemories
  and others) are credited in [app/NOTICE.md](app/NOTICE.md), with their license texts in `app/licenses/`. No
  GPL-licensed code is used.
- Other apps named "Darkroom" exist (for example an iOS photo editor). This open-source camera tool has no relation
  to them.
