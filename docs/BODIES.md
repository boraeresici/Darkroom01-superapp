# Body checklist

Darkroom Super App is built for the **a6000** and **a6500** ([README → Compatibility](../README.md#compatibility)).
The same APK should install on every other body that has PlayMemories Camera Apps, because the code does not branch on
the model name: Sony classes are found at run time, key codes are read by name, a6500-only calls go through reflection
(`ScalarCompat`), and each menu offers only what the body reports (`Caps`). Every body below except the two targets is
**untested**. This file is the checklist for trying one, and the plan for the small fixes other bodies need.

Contents: [1. Bodies](#1-bodies) · [2. Per-body checklist](#2-per-body-checklist) ·
[3. Install route check](#3-install-route-check) · [4. What hides on which body](#4-what-hides-on-which-body) ·
[5. Small-fix plan](#5-small-fix-plan)

## 1. Bodies

⬜ not tried · ✅ works · ⚠ works with problems · ❌ fails · ❔ no report

- **API:** Android API level, from the diagnostics dump (`CAPS-<MODEL>.TXT`). Only the two targets are known: a6000
  API 10 (Android 2.3.7), a6500 API 16 (Android 4.1.2). Do not guess the others; the dump settles it, and
  `BodyQuirks.isGen1` treats every API-10 body like the a6000.
- **Source of truth:** `app/src/pmca/superapp/core/BodyList.java` (name, model, sensor, status). The *About* page and
  the dump read it, and `CoreTests.testBodyList` fails unless the table below has exactly its models with the same
  sensor widths. Add a body there first, then here. The README table is still edited by hand.
- **Sensor:** nominal width in mm, from `BodyList` through `SensorTable` (used for the NPF rule). The a5000 is the
  Sony spec 23.2 mm; the other APS-C bodies are listed as 23.5 and may differ by about 0.1 mm, which does not matter
  for NPF.
- **Firmware seen:** the firmware another PMCA app was built against on that body, from Recipe Lab's
  `src/com/voxivoid/recipelab/IspBodies.java` (local clone in `refs/`, upstream
  [recipe-lab-sony-pmca](https://github.com/voxivoid/recipe-lab-sony-pmca)); blank = not in that file.
- **Other apps:** whether owners report third-party PMCA apps running on it, from the
  [Recipe Lab compatibility table](https://github.com/voxivoid/recipe-lab-sony-pmca#compatibility). It shows that
  the body takes sideloaded apps, not that Darkroom works there.

| Body | Model name | Sensor | API | Firmware seen | Other apps | Install route | Darkroom |
|---|---|---|---|---|---|---|---|
| **a6000** | ILCE-6000 | 23.5 APS-C | 10 | 3.21 | ✅ | USB install | ⬜ target |
| **a6500** | ILCE-6500 | 23.5 APS-C | 16 | 1.06 | ✅ | updater shell ⚠ untried | ⬜ target |
| a6300 | ILCE-6300 | 23.5 APS-C | ? | 2.01 | ✅ | ⬜ | ⬜ |
| a5100 | ILCE-5100 | 23.5 APS-C | ? | 3.10 | ✅ (no Fn) | ⬜ | ⬜ |
| a5000 | ILCE-5000 | 23.2 APS-C | ? | 1.10 | ✅ (no Fn; one freeze) | ⬜ | ⬜ |
| NEX-6 | NEX-6 | 23.5 APS-C | ? | | ✅ | ⬜ | ⬜ |
| NEX-5R | NEX-5R | 23.5 APS-C | ? | | ✅ (black screen on newer app builds) | ⬜ | ⬜ |
| NEX-5T | NEX-5T | 23.5 APS-C | ? | | ✅ | ⬜ | ⬜ |
| a7 | ILCE-7 | 35.8 FF | ? | 3.20 | ✅ | ⬜ | ⬜ |
| a7R | ILCE-7R | 35.9 FF | ? | 3.20 | ✅ | ⬜ | ⬜ |
| a7S | ILCE-7S | 35.6 FF | ? | 3.20 | ✅ | ⬜ | ⬜ |
| a7 II | ILCE-7M2 | 35.8 FF | ? | 4.01 | ✅ | ⬜ | ⬜ |
| a7R II | ILCE-7RM2 | 35.9 FF | ? | 4.01 | ✅ | ⬜ | ⬜ |
| a7S II | ILCE-7SM2 | 35.6 FF | ? | 3.01 | ✅ (IBIS issue with manual lens) | ⬜ | ⬜ |
| RX1R II | DSC-RX1RM2 | 35.9 FF | ? | | ✅ | ⬜ | ⬜ |
| RX100 III | DSC-RX100M3 | 13.2 1" | ? | 2.00 | ✅ | ⬜ | ⬜ |
| RX100 IV | DSC-RX100M4 | 13.2 1" | ? | 2.00 | ✅ (zoom rocker inactive in apps) | ⬜ | ⬜ |
| RX100 V | DSC-RX100M5 | 13.2 1" | ? | 2.00 | ✅ | ⬜ | ⬜ |
| RX10 II | DSC-RX10M2 | 13.2 1" | ? | | ❔ | ⬜ | ⬜ |
| RX10 III | DSC-RX10M3 | 13.2 1" | ? | | ✅ | ⬜ | ⬜ |
| HX60 / HX60V | DSC-HX60(V) | 6.17 1/2.3" | ? | 2.10 | ✅ (zoom and flash unusable in apps) | ⬜ | ⬜ |
| HX80 | DSC-HX80 | 6.17 1/2.3" | ? | | not listed | ⬜ | ⬜ |
| HX90 / HX90V | DSC-HX90(V) | 6.17 1/2.3" | ? | | ✅ | ⬜ | ⬜ |
| HX400 / HX400V | DSC-HX400(V) | 6.17 1/2.3" | ? | | ❔ (no control wheel) | ⬜ | ⬜ |
| WX500 | DSC-WX500 | 6.17 1/2.3" | ? | | ✅ | ⬜ | ⬜ |

**Outside the table.** A-mount: ILCA-68 and ILCA-99M2 are unknown; ILCA-77M2 was refused by the installer
(Recipe Lab #114). QX lens cameras have no screen or wheel to drive the app. **No PMCA at all:** a6100, a6400, a6600,
a6700, ZV-E10, a7 III and later, a7C, a9, a1, RX100 VA/VI/VII, RX10 IV, ZV-1, and every body from 2017 on.

## 2. Per-body checklist

Copy this block into an issue or into the body's row notes. Use an empty or backed-up card and a spare battery
(see the warning at the top of the [README](../README.md)). Results for the features go into the
[camera test status](../README.md#camera-test-status) table, with a column for the body.

```
Body: ____________  Model name (dump): ____________  Firmware (MENU → Setup → Version): ______

Install
[ ] Install route used (section 3): USB install / updater shell / adb
[ ] App appears under MENU → Application and opens
[ ] Exit returns to the camera cleanly (no freeze, no battery pull)

Diagnostics (run first; everything below is in the dump's "== Porting" section)
[ ] Device info → Save diagnostics dump → DARKROOM/CAPS-<MODEL>.TXT copied off the card
[ ] Second dump with the eye at the finder ("display: active=FINDER" means the body has one)
[ ] API level from the dump: ____   (10 = treated like the a6000: focus moves blocked, RAW-only prompt)
[ ] Model name in the dump matches the table (SensorTable needs the exact string)
[ ] Device info → Sensor width shows the table value, not "unknown body: APS-C"
[ ] Key constants ("key ISV_… absent" lines): which ScalarInput names this firmware defines
[ ] Physical keys: press C1, C2, C3, Fn, DISP, ISO, wheel, dial; note which do something and which land in
    "unknown keys". A constant can exist on a body that has no such button, so both lists are needed (F2)
[ ] About → This body shows the body (not "not in list"); live-view toast lists only keys the body has
[ ] Screen dimming turns the finder off and back on (finder bodies)
[ ] LCD shape ("screen:" line): are the HUD frames (2.39, 16:9, 4:5, 1:1) and the histogram in place, or squeezed?
[ ] "param" lines: is there a BULB value or bulb key? (for fix F5)

Settings safety
[ ] Settings restored on exit
[ ] Settings restored after pulling the battery mid-sequence (next launch)

Features (mark ➖ for what the menu hides, see section 4)
[ ] Recipe: a profile reaches the JPEG; refused values listed
[ ] Interval (software), shot log LOG.CSV
[ ] Interval (built-in), if offered
[ ] Holy Grail
[ ] Exposure bracket
[ ] Bulb timer, if the body has BULB
[ ] Focus stack / focus to infinity, if offered
[ ] Astro: NPF result uses this sensor (compare with a hand calculation)
[ ] Clean HDMI
[ ] HUD: grid, frames, histogram; level line if offered
[ ] Zebra / peaking / false colour: are live frames delivered?
```

A body moves from ⬜ to ✅ in section 1 once install, the dump, settings restore and the recipe pass.

## 3. Install route check

Run these in order and stop at the first that works. Record the route in section 1.

1. **Does the body take apps?** `MENU → Application` must exist. If it does not, stop: nothing can be installed.
2. **Note the firmware** (`MENU → Setup → Version`). Routes depend on it, and other projects' notes refer to it.
3. **USB install** (the a6000 route):
   `pmca-console install -f dist/<apk>` or *pmca-gui → Install app from file*
   ([Sony-PMCA-RE](https://github.com/ma1co/Sony-PMCA-RE)). If it is refused, keep the exact error text for the notes.
4. **Updater shell** (the a6500 route, ⚠ not tried yet; details in `prd/00_on_kontrol.md` §4):
   `pmca-console updatershell` boots the updater partition and leaves the main firmware alone. In the shell run
   `info` and `backup` first, then either `install` the APK or `tweak` → *Enable USB app installer* (one reversible
   byte) and repeat step 3.
5. **Development loop** once one install worked: OpenMemories-Tweak can start ADB over Wi-Fi, after which
   `adb install -r` replaces the app without the USB installer (pmca-timelapse uses this).

Known pitfalls from other PMCA projects:

- On Windows, the installer fails with `UnicodeDecodeError … getfqdn` when the computer's name has non-English
  letters (ş, ğ, ı …). Rename the computer to plain letters and digits, restart, and install again (Recipe Lab #103).
- `Communication error 100: Error completed` from the plain install has been fixed by going through the updater
  shell (pmca-livestream README).
- An update must be signed with the same key as the installed version (`app/keys/`), or it will not install over it.

## 4. What hides on which body

The app hides what a body does not report, so a hidden item on a new body is expected, not a bug. The gates come from
the code; which body hits which gate is a prediction until the dump confirms it.

| Feature | Gate in code | Hidden or changed on |
|---|---|---|
| Focus stack | `Caps.focusShift` = body reports focus shift **and** `BodyQuirks.focusShiftAllowed` | every API-10 body (a6000 rule: `shiftFocusPosition` froze it); bodies that do not report focus shift |
| Focus to infinity (Astro) | same as focus stack | same |
| Built-in interval | `Caps.builtinInterval` (`ScalarCompat`, a6500 call) | bodies without `setIntervalRecMode`; the software interval stays |
| Level line | `DisplayControl` roll listener (a6500 call) | bodies without `setOrientationRollListener` |
| Pro Color | `pro-color-mode-values` (a6500 call) | everything without that key |
| RAW-only prompt | `BodyQuirks.rawOnlyRisk`: API 10 and quality RAW | shown only on API-10 bodies; never on compacts without RAW (HX, WX) |
| Bulb timer | `Caps.bulb`: `ui.bulb.supported`, assumed **true** when the property is missing | ⚠ may be offered on bodies with no BULB (HX, WX): see fix F5 |
| Silent shutter | `Caps.silentShutter` | bodies without an electronic shutter |
| ISO AUTO min. shutter | `Caps.autoShutterLowLimit` | bodies that do not report it |
| Colour matrix, sharpness gain, lens correction | each its own `isSupported…` / key | per body; lens correction is meaningless on fixed-lens bodies and may be absent |
| Recipe fields | `*-values` / min–max lists (`Recipes.sanitize`) | compacts offer fewer Creative Styles and Picture Effects; missing rows simply do not appear |
| Zebra, peaking, false colour | live JPEG frames from `startPreviewSequence` | unknown beyond the a6000; the status shows on the info page |
| Screen dimming | `switchDisplayOutputTo(NONE)` | works without a finder too, but the restore path to `FINDER` is only exercised on finder bodies |
| C1 / C2 / DISP shortcuts | key codes read by name; `KeyMap.has` | bodies without these buttons (a5000, a5100: no Fn, per Recipe Lab; compacts: fewer keys). The same settings stay in *Display (HUD)*. Labels and the live-view toast drop a key name when its ScalarInput **constant** is missing; ⚠ whether keyless bodies lack the constant is unknown until a dump (F2) |

Body notes from other apps that will show up here too: zoom and flash cannot be used while an app is open on the
HX60 (Recipe Lab #42); the zoom rocker does not zoom inside apps on the RX100 IV, only the lens ring does (#123); the
HX400 has no control wheel of the kind the menus are driven with; on the a7S II the stabiliser misbehaved with a
manual lens while an app was open (#48).

## 5. Small-fix plan

In order of value per effort. Each fix keeps the a6000 and a6500 behaviour unchanged and adds a JVM test where the
logic is pure Java.

| # | Fix | Files | Test | Status |
|---|---|---|---|---|
| F1 | **Sensor width by model.** `core/SensorTable`, `Caps.sensorWidthMm`, used by the NPF pixel pitch; shown under *Device info → Sensor width*. Unknown bodies fall back to APS-C | `core/SensorTable.java`, `camera/Caps.java`, `camera/SonyBackend.java`, `modes/Modes.java` | `CoreTests.testSensorTable` | ✅ done |
| F0 | **Dump what porting needs.** New "== Porting" section in `CAPS-<MODEL>.TXT`: the body as `BodyList` sees it, sensor width and pitch, screen metrics and HUD size, active display (finder test: dump with the eye at the finder), the live-view hint, every probed ScalarInput key with its code or `absent`, and the parameters about BULB, exposure / scene mode, shutter speeds, finder and storage format | `SuperActivity.java`, `ui/KeyMap.java`, `core/CapsFormat.java` | `CapsFormatTest.paramsMatching…`, `CoreTests.testKeyMapFollowsBody` (key table) | ✅ done |
| F2 | **Key hints follow the body.** `KeyMap.has` / `withKey` / `liveHint`: "Grid (C1)" becomes "Grid" and the live-view toast drops C1 / C2 / DISP when the ScalarInput constant is missing. ⚠ If dumps show keyless bodies still define the constants, a per-body key set goes into `BodyList` | `ui/KeyMap.java`, `ui/Strings.java`, `modes/Modes.java`, `SuperActivity.java` | `CoreTests.testKeyMapFollowsBody` (full and reduced constant sets; the reduced set is an assumption) | ✅ code done, ⚠ body behaviour unverified |
| F3 | **One body list.** `core/BodyList` holds name, model, sensor and status; `SensorTable`, *About* (This body, Made for, Untested page, Cannot run) and the dump read it; the test checks that the table in this file has exactly its models and sensor widths | `core/BodyList.java`, `core/SensorTable.java`, `modes/Modes.java`, `test/run.sh` | `CoreTests.testBodyList` | ✅ done |
| F3b | **Info pages scroll.** `Menu.Page.browseAll`: on About, Device info and the untested-bodies page the cursor also stops on info rows, so rows below the screen (for example *Sensor width*, the 26 untested bodies) can be reached. Other pages unchanged | `ui/Menu.java`, `modes/Modes.java` | `CoreTests.testMenuBrowseAllScrollsInfoPages` | ✅ done |
| F4 | **HUD aspect.** The 640×480 buffer is stretched to a 16:9 LCD on the targets; take the stretch from the display size so frames stay true on other LCD shapes | `ui/HudView.java` | pure helper for the stretch factor | after F0 data |
| F5 | **Bulb only where it exists.** When `ui.bulb.supported` is missing, offer Bulb only if the shutter or exposure-mode list contains BULB, instead of assuming true | `camera/SonyBackend.java`, `camera/Caps.java` | `ModeTests`: Bulb page hidden for a caps set without BULB | after F0 data |
| F6 | **Finder-less dimming.** When the body has no finder, restore the screen to `PANEL` only | `platform/SonyDisplay.java` | `FakeDisplay` without finder in `ModeTests` | after F0 data |
| F7 | **API-10 gates per body.** Keep the a6000 rule for all API-10 bodies; lift `focusShiftAllowed` for a body only after its checklist shows focus moves do not freeze it | `core/BodyQuirks.java` | `CoreTests.testBodyQuirks` row per lifted body | when reports arrive |
| F8 | **Document body limits.** Add the zoom, flash and wheel notes from section 4 to the in-app hints for the affected bodies | `modes/*.java` | none | when reports arrive |

Order of work: F1, F0, F2 and F3 are done. Next are F4–F6, once the first dump from another body is in, then F7 and
F8 as bodies are tried. The README table still has to be edited by hand when a status changes.
