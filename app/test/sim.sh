#!/bin/sh
# The camera's remote API on this laptop (docs/specs/remote-api.md), for Darkroom[01] Remote work without a camera.
#
#   app/test/sim.sh [port]       serve RemoteApi over FakeBackend on 127.0.0.1 (default 8080)
#   app/test/sim.sh --fixtures   rewrite docs/specs/fixtures/api/*.json (golden answers)
#
# Compiles through test/run.sh's class output (run it once first, or this script does).
set -eu
APP="$(cd "$(dirname "$0")/.." && pwd)"
ANDROID_SDK="${ANDROID_SDK:-$HOME/Library/Android/sdk}"
JDK_BIN="${JDK_BIN:-/opt/homebrew/opt/openjdk@17/bin}"
ANDROID_JAR="${ANDROID_JAR:-$ANDROID_SDK/platforms/android-36/android.jar}"
OUT="$APP/build/test-classes"
[ -f "$OUT/pmca/superapp/test/ApiSimulator.class" ] || "$APP/test/run.sh" >/dev/null
if [ "${1:-}" = "--fixtures" ]; then
  exec "$JDK_BIN/java" -Dspecs.dir="$APP/../docs/specs" -cp "$OUT:$ANDROID_JAR" pmca.superapp.test.ApiFixtures "$APP/../docs/specs/fixtures/api"
fi
exec "$JDK_BIN/java" -Dspecs.dir="$APP/../docs/specs" -cp "$OUT:$ANDROID_JAR" pmca.superapp.test.ApiSimulator "${1:-8080}"
