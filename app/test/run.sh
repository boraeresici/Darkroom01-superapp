#!/usr/bin/env bash
# JVM unit tests.
#  - CoreTests: core/, camera/Caps, camera/CameraMath, ui/Menu (no android.* at all).
#  - ModeTests: real menu pages + Navigator + sequence programs, against an in-memory camera and a
#    virtual clock. android.jar is on the classpath only so interface signatures resolve.
set -euo pipefail
APP="$(cd "$(dirname "$0")/.." && pwd)"
ANDROID_SDK="${ANDROID_SDK:-$HOME/Library/Android/sdk}"
JDK_BIN="${JDK_BIN:-/opt/homebrew/opt/openjdk@17/bin}"
ANDROID_JAR="${ANDROID_JAR:-$ANDROID_SDK/platforms/android-36/android.jar}"
OUT="$APP/build/test-classes"
rm -rf "$OUT"; mkdir -p "$OUT"
S="$APP/src/pmca/superapp"
"$JDK_BIN/javac" -encoding UTF-8 -nowarn -cp "$ANDROID_JAR" -d "$OUT" \
  "$S"/core/*.java "$S/camera/Caps.java" "$S/camera/CameraMath.java" "$S/camera/CameraBackend.java" \
  "$S/ui/Menu.java" "$S/ui/Navigator.java" "$S/ui/CleanHdmi.java" "$S/ui/ScreenSaver.java" "$S/platform/DisplayControl.java" "$S/ui/KeyMap.java" "$S/ui/Strings.java" \
  "$S/modes/Host.java" "$S/modes/RecipeMode.java" "$S/modes/ProfilesMode.java" \
  "$S/modes/SequenceModes.java" "$S/modes/Steps.java" "$S/modes/AstroMode.java" "$S/modes/ShotGuard.java" "$S/modes/HolyGrail.java" "$S/modes/IntervalLog.java" \
  $(find "$APP/test/src" -name '*.java')
echo "== CoreTests"
"$JDK_BIN/java" -Dbodies.md="$APP/../docs/BODIES.md" -Dspecs.dir="$APP/../docs/specs" -cp "$OUT:$ANDROID_JAR" pmca.superapp.test.CoreTests
echo "== ModeTests"
"$JDK_BIN/java" -cp "$OUT:$ANDROID_JAR" pmca.superapp.modes.ModeTests
echo "== Ported reference tests (pmca-timelapse, org.junit shim)"
"$JDK_BIN/java" -cp "$OUT:$ANDROID_JAR" pmca.superapp.test.JUnitRunner \
  pmca.superapp.core.ExposureRampTest pmca.superapp.core.RampControllerTest \
  pmca.superapp.core.LenrGuardTest pmca.superapp.core.StartTimeTest pmca.superapp.core.WallClockTest pmca.superapp.core.ShotLogCsvTest pmca.superapp.core.CapsFormatTest pmca.superapp.core.LiveAnalysisTest
echo "== lut_fit selftest"
python3 -I "$APP/tools/lut_fit.py" --selftest
echo "== darkroom_contact selftest"
python3 -I "$APP/tools/darkroom_contact.py" --selftest
echo "== mkcard check (docs/specs/fixtures)"
python3 -I "$APP/tools/mkcard.py" --check "$APP/../docs/specs/fixtures"
echo "== remote API fixtures (docs/specs/fixtures/api)"
"$JDK_BIN/java" -Dspecs.dir="$APP/../docs/specs" -cp "$OUT:$ANDROID_JAR" pmca.superapp.test.ApiFixtures --check "$APP/../docs/specs/fixtures/api"
