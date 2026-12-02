# Sony ILCE-6000 v3.21 vs ILCE-6500 v1.06 — Firmware Teardown

Date: 2026-12-02 · Inputs: `Update_ILCE6000V321.dmg`, `Update_ILCE6500V106.dmg` · Working tree: `work/` (extracted, untrusted) · Scripts: `tools/`

---

## 1. Findings summary

| Item | ILCE-6000 v3.21 | ILCE-6500 v1.06 |
|---|---|---|
| DMG contents | `UpdateSettingTool.app` (kext install script) + `Resources/FirmwareUpdater.app` | same layout, updater named `SystemSoftwareUpdater.app` |
| Firmware blob | `FirmwareData_ILCE6000V321.dat` 212,988,056 B · sha256 `29aef21a…892f` | `FirmwareData_ILCE6500V106.dat` 284,442,792 B · sha256 `f86e052d…1902` |
| Container magic | `\x89UFU\r\n\x1a\n` + `DATV/PROV/UDID` chunks → FDAT | same |
| Crypto (fwtool) | **CXD90014** (BIONZ X), decrypted without error | **CXD90014**, decrypted without error |
| FDAT model / version | `0x41030035` / 3.21 | `0x61030035` / 1.06 |
| Android | **2.3.7 / API 10** (GWK74, build 2019-01-24) | **4.1.2 / API 16** (build "S", 2019-02-15) ⚠ the brief said "2.3.7", which is wrong for the a6500 |
| `Build.MODEL` | `ScalarA` | `ScalarA` → **cannot tell the two bodies apart** |
| ABI | armeabi-v7a, ARMv7-A, Thumb-2, VFPv3 + NEON | same |
| Dalvik | odex everywhere (`dey\n` header, `.jar` files are 313 B stubs) | same |
| Prelink | core Android libs are prelinked (`PRE ` trailer, e.g. libandroid_runtime @0x20C00000) | not prelinked (JB) |
| Extra build.prop | — | `service.adb.root=1`, `sys.usb.config=adb` (the `adbd` binary is missing from `/system/bin`, so this setting has no effect on its own) |

### Critical observations
1. **Same platform, different OS.** Both bodies are CXD90014/"diadem". The Linux partition layout is the same, but the Android layer jumped from GB to JB. The Scalar SDK on the a6500 is a near-**superset** of the a6000's: +2815 / −36 public API lines. **Correction (deodex pass):** the 36 "a6000-only" lines are almost all *renumbered* constants rather than removed ones (25 constants, mostly `Caution` IDs, e.g. `CAUTION_ID_XAVC_ERR_MS` 3406→3394). See `sdk/divergent_constants.txt`.
2. **`com.sony.scalar.camera.*` does not exist.** The camera API lives in `com.sony.scalar.hardware.CameraEx` (+`CameraSequence`, `DSP`, `DeviceBuffer`). `com.sony.scalar.media.*` on the a6000 contains only `MediaRecorder` and `AudioManager`. On the a6500 it adds `AudioRecord`, `AudioTrack`, `MediaPlayer` and `HighlightMovieMaker`.
3. **Hidden key-code break:** `ScalarInput.ISV_KEY_ISO` is **603** on the a6000 and **681** on the a6500. On the a6500, 603 means `ISV_KEY_FOCUS_HOLD`. Constants are inlined at compile time, so an APK built against the a6000 stub misreads the key on the a6500 (see §4).
4. **JNI uses `RegisterNatives`.** Apart from 4 small libraries there are no `Java_*` exports. Native function addresses have to be recovered from the `JNINativeMethod` tables. This is automated in `tools/jnimap.py`, and the results are in `work/native/jni_*.tsv`.
5. `libscalaramarket-jni.so` exports `ScalarADownloader_getDigestUserName/Password/CICKey`. These are PlayMemories store credentials. They were not extracted and are not covered by this analysis.

### Partition map (partinf.conf / mount.conf)

| nflasha | a6000 | a6500 | Mount | Type | In update? / Content |
|---|---|---|---|---|---|
| 1 | 6 MB | 6 MB | – | vfat | Updater |
| 2 | 13 MB | 13 MB | /setting | vfat | settings (`0800_appli/setting`) |
| 3 | 30 MB | **20 MB** | /system | raw→FAT12 | ✔ RTOS/Linux "Main": kernel + `initrd.img` |
| 4 | 10 MB | 10 MB | – | raw | MPR flash backup |
| 5 | 60 MB | 60 MB | /wbi | wbi | ✔ Warm Boot Image (snapshot, `data`, opaque) |
| 6 | 5 MB | 5 MB | – | vfat | "Jiritsu" |
| 7 | 4 MB | 4 MB | /rootfs | raw→ext2 | ✔ Linux rootfs |
| 10 | 5 MB | **10 MB** | /tmp | vfat | Work |
| 11 | 6 MB | 6 MB | /log | vfat | Log |
| 15 | 100 MB | **110 MB** | /usr | raw→ext2 (fwtool calls it "cramfs", but it is actually ext2) | ✔ Diadem user space (`bin/ramdisk.img`, `udtrbody.bin`) |
| 16 | 82.75 MB | 82.75 MB | /android/system | raw→ext2 | ✔ **Android /system** |
| 17 | 99.75 MB | 99.75 MB | /android/data | vfat | data (PMCA apps are installed here) |
| 18 | 20 MB | 20 MB | /lens | vfat | lens correction (`VX*_lensfile.bin`, 18 vs 57 files) |
| 23 | 1 MB | **2 MB** | /PMBP | prfile | Customer |

Extra on the a6500: `1030_genlock` (a genlock firmware module, `ud_genlock_firmup.elf`).

---

## 2. Commands and tools (reproducible)

```sh
# 0) Read-only mount + copy the blob
hdiutil attach -readonly -nobrowse -mountpoint <mnt> Update_ILCE6xxxVnnn.dmg
cp <mnt>/Resources/*Updater.app/Contents/Resources/FirmwareData_*.dat work/dat/

# 1) fwtool (tools/fwtool.py, commit cdba742; venv: tools/.venv-sony with pycryptodomex, pyyaml)
tools/.venv-sony/bin/python -W ignore tools/fwtool.py/fwtool.py unpack -f work/dat/FirmwareData_ILCE6000V321.dat -o work/unpack_6000V321
#   Check: config.yaml shows crypterName CXD90014; nflasha16_unpacked → "ext2 filesystem"; build.prop is readable

# 2) odex → dex (deodex substitute: pulls the embedded dex out of the 0x28 offset)
python3 -I tools/odex2dex.py <nflasha16_unpacked_unpacked>/framework work/dex_6000V321/framework
#   Check: every output starts with "dex\n035"; 6000: 36+17, 6500: 46+16 files

# 3) API surface (diffable: C/F/M lines, static final values included)
python3 -I tools/dexapi.py --prefix com/sony/scalar work/api/fw_6000V321.txt work/dex_6000V321/framework/*.dex
diff work/api/fw_6000V321.norm work/api/fw_6500V106.norm > work/api/fw_diff.txt

# 4) JNI tables (with prelink fix)
python3 -I tools/jnimap.py work/native/jni_6500V106.tsv <lib>/*_jni.so
#   Check: 6500 libcameraex_jni = 217 methods, 6000 = 117; libandroid_runtime 1931/1992 (sanity check)

# 5) Java decompile
jadx --show-bad-code -d work/jadx_6500V106/cameraex work/dex_6500V106/framework/sony.cameraex.dex
#   Note: method bodies with quick opcodes (iget-quick, invoke-virtual-quick) are broken (~17/29 and 22/34 files).
#   Signatures and constants are correct. For clean bodies use real deodex: baksmali 2.5.2 `x -d framework/`
#   → done in §6 (tools/deodex.sh). The Sony odex version field is "100"; it is patched to "036"

# 6) ELF
objdump -p lib.so | grep NEEDED ; objdump -T lib.so ; objdump -s -j .ARM.attributes lib.so
```

Outputs:
- `work/api/fw_{6000V321,6500V106}.norm`: full public Scalar API
- `work/api/fw_diff.txt`: the difference
- `work/api/sony_all_*.txt`: includes private members, apps and SmartRemote
- `work/native/jni_*.tsv`: lib / fn_vaddr / thumb / name / signature, ready for Ghidra labels
- `work/native/jnisig_*.txt`: JNI signature diff

---

## 3. API and difference table

### 3a. Library (framework jar) level

| Component | a6000 | a6500 | RE note |
|---|---|---|---|
| `sony.cameraex` (CameraEx, CameraSequence, DSP, DeviceBuffer/Memory, MediaRecorder, AudioManager, ImageFilter) | ✔ 182 KB odex | ✔ 302 KB | +YUVPlaneExtractor, AudioRecord/Track, MediaPlayer, HighlightMovieMaker |
| `sysutil.Property` (ScalarProperties) | ✔ get* only, 47 PROP keys | ✔ **+setInt/setByteArray/setTimeTag**, 78 keys | the a6500 can write properties, see the risk table |
| `sysutil.ScalarInput` | ✔ 112 ISV_KEY | ✔ 141 ISV_KEY | **ISO 603→681**, LANC/VGRIP/IR keys added |
| `sysutil.didep.Settings` | ✔ 18 methods | ✔ 23 | +`setAutoPowerOffTime` |
| `sysutil.didep.ScalarSystemManager` | ✔ | ✔ **+resetAll, requestPowerOff, resetSettingValue** | can make permanent changes |
| `sysutil.didep.Status / Temperature / Caution` | ✔ | ✔ +InhFactorListener, CountDownInfo (heat countdown) | Caution: 25 constants have **different values** on the two bodies, so read them at runtime |
| `sysutil.didep.Bluetooth / Gps / Nfc / Power / Media` | ✗ | ✔ | Media = **format/recovery** |
| `hardware.indicator.SubLCD/Parameter` | ✗ | ✔ | the a6500 has no SubLCD. Generic platform code, so check the `device.sublcd.type` property |
| `hardware.avio.DisplayManager` | ✔ 22 | ✔ 31 | +OrientationRollListener |
| `provider.AvindexStore` | ✔ (+`getAvailableSize`, `ACTION_AVINDEX_LOAD_*`) | ✔ +Files/Video tables, **getAvailableSize removed** | calling it on the a6500 → `NoSuchMethodError` |
| `scalar.lib.ssdpdevice` (services) | ✗ | ✔ | SSDP / remote discovery |

### 3b. Shooting / color / hardware parameters (`CameraEx$ParametersModifier`: 281 → 348 methods)

| Area | Common (works on both) | a6500 only | RE note |
|---|---|---|---|
| Exposure / ISO | Aperture, ShutterSpeed, ISOSensitivity(+Expanded, MultiShootNR), MeteringMode, AEL, DRO/HDR, ExposureBracket, LongExposureNR, AutoShutterSpeedLowLimit, DirectShutter | ISOAutoMin/Max, IsoAutoMinShutterSpeed*, MeteringModePoint/SpotSize, ApertureStf*, NDFilter, SilentShutterMode, SlowShutterLiveviewMode | get the value set from `getSupported*()` at runtime |
| WB (A-B / G-M) | WhiteBalanceShiftLB (A-B) / ShiftCC (G-M) + Min/Max, ColorTemperature, CustomWhiteBalance, AWB lock | `isCustomWhiteBalanceInRange`, `captureCustomWhiteBalance(cb, boolean)` overload | the old overload still exists, so it is safe |
| Creative Style | `setColorMode` (CS is controlled through "ColorMode"), Contrast/Saturation/Sharpness(+Gain) Min/Max, ColorDepth, ColorSpace, ExtendedGamma | `ProColorMode` | there is no class called CreativeStyle. The value strings come from `getSupportedColorModes()` |
| Picture Effect | `setPictureEffect` + HDRArt/Illust/RoughMono/SoftFocus/WaterColor levels, Miniature area | — | same on both |
| Focus | AutoFocusMode, FocusAreaMode, FlexibleSpot, FocusPoint, FaceDetection, MF magnification (+time), FocusShift / FocusDrive | TrackingFocus (+start/stopTrackingFocus), FocusHold, AutoFocusStartTriggers | **No peaking API.** There is only the `ISV_KEY_PEAKING` key and Caution IDs. Peaking cannot be controlled from an app |
| Drive / interval | DriveMode, Burst*, Bracket*, SelfTimer, RemoteControlMode | `IntervalRecTime` + `CameraEx.start/stopIntervalRec`, SilentShutter | on the a6000 the interval has to be driven by a software timer |
| Stabilization | AntiHandBlurMode, MovieAntiHandBlurMode | FocalLength / Info (for manual lenses), Angle, Flip | |
| Video | `media.MediaRecorder`: setCamera/start/stop, Parameters: VideoSize / FrameRate / BitRate / OutputFormat | Parameters 16→38: TimeCode/UserBit, LoopRec, StreamBuffer, RawRecMode | the a6000 only has the basic recorder |

### 3c. Native (libcameraex_jni.so, RegisterNatives)

| JNI | a6000 | a6500 | Note |
|---|---|---|---|
| `nativeReadBuffer` | `(ByteBuffer,II)I` | `(ByteBuffer,III)I` | new overload in Java (`DeviceBuffer.read(BB,int,int,int)`) |
| `native_captureCustomWhiteBalance` | `()V` | `(Z)V` | |
| AudioRecord / AudioTrack / MediaPlayer / Interval / TrackingFocus / Exif / ZoomNR natives | ✗ | ✔ (~100 entries) | `work/native/jnisig_*` |
| `register_com_sony_scalar_*` exports | ✔ | ✔ (+YUVPlaneExtractor, AudioRecord/Track, HighlightMovieMaker) | the a6500 export name has a typo: `register_..._CaemraEx`. Search for this exact string in Ghidra |

Native call chain (from the NEEDED list): `libcameraex_jni.so → libcameraex_client.so (Binder) → libcameraexservice.so (in mediaserver) → libcameraseq.so / libcamera.so → Diadem (Linux side, /usr)`. The real camera control runs in a separate Linux/RTOS process, and Android talks to it over IPC. Most error codes therefore come back from the service through the Binder reply.

---

## 4. Compatibility matrix and risks

### Model detection (do not use `Build.MODEL`)
```java
String model = ScalarProperties.getString(ScalarProperties.PROP_MODEL_NAME);   // "ILCE-6000" / "ILCE-6500" (expected; verify at runtime)
String plat  = ScalarProperties.getString(ScalarProperties.PROP_VERSION_PLATFORM);
int api      = android.os.Build.VERSION.SDK_INT;   // 10 vs 16: the most reliable split
```
- To decide whether a feature exists, use **feature detection** rather than the model name: `getSupportedXxx() != null && !isEmpty()`, `isSupportedXxx()`, plus catching `NoSuchMethodError` / `NoClassDefFoundError`. The a6500 PROP keys (`ui.intervalrec.supported` and similar) do **not** exist on the a6000, so read them with the `getInt(key, default)` overload.
- **Key codes:** do not use `ISV_KEY_ISO` as a compile-time constant. On the a6500 the value 603 means FOCUS_HOLD. Read it through reflection at runtime (`ScalarInput.class.getField("ISV_KEY_ISO").getInt(null)`) or branch on `SDK_INT`. The same applies to all 30 or so key constants that are new on the a6500.
- **Build target:** compile with `minSdkVersion 10` against the a6000 API (the common subset). Call a6500-only APIs only through reflection or behind a guard class. Do not use JB APIs such as `View.setLayerType` unguarded.
- The a6500's API 16 enforces stricter `NetworkOnMainThread`, `StrictMode` and permission checks. Code that works on GB can crash on JB.
- `AvindexStore.getAvailableSize(String)` is only on the a6000. Use `StatFs` instead.

### Security and stability notes

| Call | Body | Risk |
|---|---|---|
| `ScalarProperties.setInt/setByteArray` | a6500 | can write persistent device properties. A wrong key can change boot or UI behavior. **Never call it.** |
| `ScalarSystemManager.resetAll / resetSettingValue / keepSettingValue / revertSettingValue` | resetAll is a6500-only | factory reset, all settings lost |
| `ScalarSystemManager.requestPowerOff`, `changeSignalFrequency` | a6500 / both | NTSC↔PAL switch reboots the camera and deletes media compatibility settings |
| `didep.Media.prepareFormat/executeFormat/execRecovery` | a6500 | **formats the memory card** |
| `Settings.setKeyLock / setTouchPanelEnabled / setAutoPowerOffTime` | both / a6500 | persistent. If the app crashes, the camera can stay locked. Restore in `onPause` and `finally` |
| `CameraEx.open` without `release()` | both | the camera service stays held. The usual result is a "Camera error, turn off/on" lockup. Release it in `onPause` |
| `DeviceBuffer`/`DeviceMemory` DMA (`nativeWriteBufferDMA`, `MemoryMapConfig`) | a6500 + | a wrong size or offset can crash `mediaserver` → reboot |
| Heat (Temperature / CountDownInfo) | a6500 4K | listen to the temperature callbacks during long video / interval sessions |

---

## 5. Next steps (status 2026-12-02)
1. ✅ **Clean deodex.** See §6.
2. ✅ **SDK stub + compat.** See §6: `sdk/scalar-common-stub.jar`, `sdk/compat/src/pmca/compat/ScalarCompat.java`.
3. ⏳ **Validate on the device.** `sdk/pmca-info.apk` is ready (read-only). Waiting for the cameras to be connected over USB.
4. ✅ **Ghidra (inside REA).** See §7.
6. Next deep dive (optional): `libcamera.so` / `CameraExParameters` → the Diadem IPC (`libcameraseq`, `CAMERASEQ_EVENT_*`). This is where the wire keys are turned into Diadem commands.
5. Leave `nflasha5` (WBI), `nflasha3` (kernel/initrd) and the Diadem `/usr` binaries for a later phase.

---

## 6. Deodex, wire keys, stub and compat (pass 2)

### 6a. Deodex
- Sony odex header: `dey\n100\0` (standard is `036`). baksmali 2.5.2 rejects it with "Odex version 100 is not supported". Bytes 4..7 are patched to `036\0` in copies (`work/odex036_*`). The structure is otherwise identical to standard odex.
- BOOTCLASSPATH comes from the real init.rc (`nflasha15/.../ramdisk.img/init.rc`): 24 entries on the a6000, 31 on the a6500. Files: `work/bcp_*.txt`. The Sony jars are on BOOTCLASSPATH, so **apps do not need `<uses-library>`**.
- `tools/deodex.sh <tag> <api>` runs baksmali x, then smali a. Result: a6000 53/53 and a6500 62/62 succeeded, 0 odex opcodes left, 0 baksmali warnings. The API surface matches the pre-deodex dump line for line.
- jadx (`work/java_*/scalar_sdk`): 218 / 231 Java files, **1 hard error** each (`OptimizedImageView`). Before deodex, about 60% of the files were broken.

### 6b. Camera.Parameters wire keys (`work/api/pkeys_*.tsv`)
`ParametersModifier` is a thin wrapper that writes text keys into `android.hardware.Camera.Parameters`, e.g. `setColorMode` → `"color-mode"`, `setWhiteBalanceShiftLB` → `"white-balance-shift-lb"`, `setIntervalRecTime` → `"interval-rec-time"`.
- a6000: 255 keys, a6500: 291. **No renames and no removals.** The a6500 adds 36 keys (`interval-rec-time`, `iso-auto-min/max`, `silent-shutter-mode`, `tracking-focus`, `raw-rec-mode`, `pro-color-mode`, `still-view-angle`, …).
- Sony typos are part of the protocol and must be used exactly: `nd-fileter`, `nd_fileter-supported`, `mulit-shoot-nr-iso`, `focus-area-type` (for FocusAreaMode).
- Applying parameters works the same on both bodies: `p = cam.createEmptyParameters(); pm = cam.createParametersModifier(p); …; cam.getNormalCamera().setParameters(p)`.
- **Risk:** `CameraEx.OpenOptions` defaults to `inherit_setting = 1`. The app inherits the camera's main settings, and what it changes can carry back into the camera after the app exits. Check this on the device, or set inherit off with `setInheritSetting`.

### 6c. SDK stub and compat
- `tools/gen_stubs.py` takes the **intersection** of the two `.norm` files (identical signatures and constant values). It drops constants whose values diverge (25, listed in `sdk/divergent_constants.txt`) and nested types that are package-private on the a6000 (e.g. `OptimizedImageView.RedrawMode`). Output: `sdk/stub-src` → `sdk/scalar-common-stub.jar` (216 classes, compiles cleanly against android.jar). `ISV_KEY_ISO` is deliberately not in the stub.
- `sdk/compat/src/pmca/compat/ScalarCompat.java` compiles against the stub. It provides model/platform detection, runtime reads of divergent constants (`keyIso()`, `key(name)`), and reflection guards for a6500-only features (`setIntervalRecTime/startIntervalRec`, `setIsoAutoRange`, `setSilentShutter`). The common edit pattern is `edit(cam, pm -> …)`. A "never call" list is in the comments.

### 6d. Device validation APK (step 3)
- `sdk/pmca-info.apk` (pmca.info, minSdk 10, v1-signed with the debug key, 11 KB). Source: `sdk/infoapp/`.
- **Read-only:** dumps all `ScalarProperties.PROP_*`, all `ISV_KEY_*`, every `getSupported*/isSupported*/getMax*/getMin*` on ParametersModifier (via reflection, so a6500-only getters are included), and `Camera.Parameters.flatten()`. It never calls a setter and releases the camera in `finally`.
- Output appears on screen, in `PMCAINFO.TXT` at the root of the memory card, and in logcat under `PMCAINFO`.

---

## 7. Ghidra analysis in the REA container (pass 3)

### 7a. Setup
- Image: `psyb0t/reverse-engineer-anything` running Ghidra 12.1.4 headless, Java 21, linux/amd64 (emulated).
- Libraries for both bodies: `libcameraex_jni`, `libcameraex_client`, `libcameraexservice`, `libcameraseq`, `libcamera`. Everything decompiled with 0 failures: a6000 328+123+77+129+234 functions, a6500 464+108+83+141+235.
- Scripts:
  - `tools/ghidra/ScalarExport.java`: places JNI labels (117 on a6000 / 217 on a6500), decompiles every function, exports strings and externals.
  - `tools/ghidra/rea_ghidra.sh` runs on the host, `run_headless.sh` inside the container.
- Output: `work/ghidra_out/<tag>/*.c|*.meta.txt`.
- **REA container quirks (fixed):**
  - `/home/rea` is a root-owned tmpfs, so the `rea` user cannot write to it. Ghidra's config/cache are moved to `/tmp/rhome` with `-e HOME=… XDG_CONFIG_HOME=… JAVA_TOOL_OPTIONS=-Duser.home=…`.
  - Without `JAVA_HOME=/opt/java`, Ghidra tries to prompt for the JDK through a TTY and stops.
  - `docker cp` cannot read tmpfs, so output is pulled with `docker exec … tar cf - | tar xf -`.
  - Permanent fix: in `docker-compose.yml`, change the `/home/rea` tmpfs to `uid=10001,gid=10001`.
  - Setting `TMode` (Thumb) on an address that already holds code raises a ContextChangeException, so the script only sets it at addresses with no code yet.

### 7b. Binder interface `ICameraEx` (`work/binder_*_ICameraEx.tsv`)
Mapping: `BnCameraEx::onTransact` (client lib) gives code → vtable slot, and the `CameraExService::Client` vtable relocations (service lib) give slot → method (`tools/binder_map.py`, vtable skip = 3 words because of the virtual base). Every row was checked against the arguments it reads from the Parcel.

| code | method | a6000 | a6500 |
|---|---|---|---|
| 1 | disconnect() | ✔ | ✔ |
| 2 | **sendCommand(int cmd, int a1, int a2)** | ✔ | ✔ |
| 3 | connect(sp<ICameraExClient>) | ✔ | ✔ |
| 4 | getPictureReviewSupportedTimes | ✔ | ✔ |
| 5 | **sendCommandR(int cmd, int a1, int a2, int* out)** | ✔ | ✔ |
| 6–8 | getPreviewDisplayColor / setColorSelectedToChannel / getChannelColorSelect | ✔ | ✔ |
| 9 | getLensInfo (5×String8 + Int64) | ✔ | ✔ |
| 10 | settingChangeTypesControl (setting-change **notification subscription**; it does not write settings) | ✔ | ✔ |
| 11 | getFocusAreaInfos | ✔ | ✔ |
| 12 | getInitialParameters | ✔ | ✔ |
| 13 | reopen(int, OpenOptions*) (the 6 OpenOptions fields, including inherit_setting) | ✔ | ✔ |
| 14 | getSupportedParameters | ✔ | ✔ |
| 15 | setAdditionalDataSize | ✗ | ✔ |
| 16 | setExifInfo | ✗ | ✔ |

**Architecture:** there are only 16 transactions. Actions (shutter, zoom, AF, WB capture, interval…) go through the `sendCommand(R)` command channel. Settings (wire keys, §6b) go through the standard `ICamera::setParameters` text path. Connecting (code 2 on `ICameraExService`) is checked with `checkCallingPermission` when the caller is not the same process.

### 7c. sendCommand command IDs (`work/cmd_*.tsv`, `tools/cmd_map.py`)
A sequential enum starting at `0x10000001`. a6000: 44 IDs reached from JNI, a6500: 51.

| ID | JNI method | Note |
|---|---|---|
| 0x10000001/02 | start/stopDirectShutter | |
| 0x10000003 | burstableTakePicture | |
| 0x10000004/05 | setCallback/unsetCallback | only reached from JNI on the a6000 |
| 0x10000009/0a | moveAperture / moveShutterSpeed | relative steps |
| 0x1000000b | shiftFocusPosition (R) | MF drive |
| 0x1000000c–0f | custom WB capture start/stop/capture/save | `capture` takes `()` on the a6000 and `(Z)` on the a6500 |
| 0x10000011/12 | self-timer start/cancel | |
| 0x10000021–29 | zoom / digital zoom / preview magnification / auto zoom | |
| 0x1000002b | setForceExposureLevel | |
| 0x1000002c | setExtendedGammaTable | |
| 0x1000002d | startOneShotFocusDrive | |
| 0x1000002f/30 | start/stopTrackingFocus | a6500 |
| 0x10000031 | setFocusHoldMode | a6500 |
| 0x10000032/33/35 | start/stopIntervalRec, setIntervalRecMode | a6500 |
| 0x10000036 | enable/disableIrisRing | a6500 (same ID, the argument picks enable or disable) |
| 0x10000037 | executeAutoFocusStartTrigger | a6500 |
| **cancelExposure** | **0x1000002e on the a6000 → 0x10000034 on the a6500** | the command ID was **renumbered** |

**Compatibility:** the IDs moving between firmware versions does not affect normal apps, because the JNI and the service come from the same firmware. It **does** break any app or tool that bypasses the Java API and sends raw `sendCommand` IDs over Binder. Do not use raw IDs; always go through `CameraEx`.

### 7d. Error model
- When the service returns a non-zero `status_t`, the JNI layer throws `RuntimeException("<method>() failed")`, `IllegalStateException` or `IllegalArgumentException`. **The numeric error code does not reach Java.** Apps only see the exception type and message, so error handling has to be done per call site with try/catch.
- `getInhibitionInfo()` (0x1000001e, R) gives the inhibition reason before an action. Use it as a pre-check where possible.
- Log strings for diagnosis: `libcameraseq.so.meta.txt` holds `CAMERASEQ_EVENT_*_ERROR (result=%d, errorCode=%d)`. These codes only show up in logcat / the Diadem log.
