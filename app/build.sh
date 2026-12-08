#!/usr/bin/env bash
# Super App build: javac -> d8 --min-api 10 -> aapt -> zipalign -> apksigner (v1 only).
# Pipeline from 00_on_kontrol.md §6. No Gradle.
#
#   ./build.sh            build + checks  -> build/superapp.apk and build/darkroom01-<version>.apk
#   ./build.sh test       also run the JVM unit tests first
#   ./build.sh dist       tests + build, then copy the APK to ../dist/ with its SHA-256 (the test build in the repo)
#
# Environment overrides: ANDROID_SDK, JDK_BIN, BUILD_TOOLS, PLATFORM, KEYSTORE, KS_PASS, SONY_SDK.
#
# Sony SDK stub jar (compileOnly, from firmware analysis; not in the repo), first found of:
#   $SONY_SDK, the path in app/local.sdk (one line, gitignored), ../rea-datas/sdk.
set -euo pipefail

APP="$(cd "$(dirname "$0")" && pwd)"
SONY="$(cd "$APP/.." && pwd)"
ANDROID_SDK="${ANDROID_SDK:-$HOME/Library/Android/sdk}"
JDK_BIN="${JDK_BIN:-/opt/homebrew/opt/openjdk@17/bin}"
BUILD_TOOLS="${BUILD_TOOLS:-$ANDROID_SDK/build-tools/36.1.0}"
PLATFORM="${PLATFORM:-$ANDROID_SDK/platforms/android-36}"
ANDROID_JAR="$PLATFORM/android.jar"
if [[ -z "${SONY_SDK:-}" && -f "$APP/local.sdk" ]]; then SONY_SDK="$(head -n1 "$APP/local.sdk")"; fi
SONY_SDK="${SONY_SDK:-$SONY/rea-datas/sdk}"
STUB="$SONY_SDK/scalar-common-stub.jar"
OUT="$APP/build"
KEYSTORE="${KEYSTORE:-$APP/keys/superapp.keystore}"
KS_PASS="${KS_PASS:-superapp}"
APK="$OUT/superapp.apk"

for f in "$ANDROID_JAR" "$STUB" "$BUILD_TOOLS/d8" "$BUILD_TOOLS/aapt" "$JDK_BIN/javac"; do
  [[ -e "$f" ]] || { echo "missing: $f (Sony stub jar: set SONY_SDK or app/local.sdk)" >&2; exit 1; }
done
export PATH="$JDK_BIN:$PATH"

if [[ "${1:-}" == "test" || "${1:-}" == "dist" ]]; then "$APP/test/run.sh"; fi

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex"

echo "== javac"
find "$APP/src" -name '*.java' > "$OUT/sources.txt"
# java.* comes from android.jar (bootclasspath), Sony classes from the stub (compile only, not packaged).
javac -source 8 -target 8 -encoding UTF-8 -Xlint:-options -nowarn \
  -bootclasspath "$ANDROID_JAR" -cp "$STUB" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "== apicheck (minSdk 10 against api-versions.xml)"
python3 -I "$APP/tools/apicheck.py" "$OUT/classes" "$PLATFORM/data/api-versions.xml" "$JDK_BIN/javap" 10

echo "== d8 --min-api 10"
"$BUILD_TOOLS/d8" --release --min-api 10 --lib "$ANDROID_JAR" --classpath "$STUB" \
  --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

# Version: ../VERSION is the single source; the manifest must match it.
VERSION="$(tr -d ' \n' < "$APP/../VERSION")"
if ! grep -q "android:versionName=\"$VERSION\"" "$APP/AndroidManifest.xml"; then
  echo "VERSION ($VERSION) and AndroidManifest versionName differ" >&2; exit 1
fi
echo "== aapt (v$VERSION)"
"$BUILD_TOOLS/aapt" package -f -M "$APP/AndroidManifest.xml" -S "$APP/res" -I "$ANDROID_JAR" \
  -F "$OUT/unsigned.apk"
(cd "$OUT/dex" && "$BUILD_TOOLS/aapt" add "$OUT/unsigned.apk" classes.dex >/dev/null)

echo "== zipalign"
"$BUILD_TOOLS/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [[ ! -f "$KEYSTORE" ]]; then
  echo "== creating self-signed key $KEYSTORE (PMCA does not check the chain)"
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -alias superapp -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=pmca superapp" >/dev/null
fi

echo "== apksigner (v1 only)"
"$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --ks-key-alias superapp \
  --v1-signing-enabled true --v2-signing-enabled false --v3-signing-enabled false --v4-signing-enabled false \
  --min-sdk-version 10 --out "$APK" "$OUT/aligned.apk"

echo "== verify"
"$APP/tools/verify.sh" "$APK"
# File name of the shipped APK: the app's slug (the label on the camera is "Darkroom[01]").
APK_NAME="darkroom01-$VERSION.apk"
cp "$APK" "$OUT/$APK_NAME"
echo "versioned copy: build/$APK_NAME"

if [[ "${1:-}" == "dist" ]]; then
  DIST="$APP/../dist"
  mkdir -p "$DIST"
  rm -f "$DIST"/darkroom-*.apk "$DIST"/Darkroom-Superapp-*.apk "$DIST"/darkroom01-*.apk
  NAME="$APK_NAME"
  cp "$APK" "$DIST/$NAME"
  (cd "$DIST" && shasum -a 256 "$NAME" > SHA256SUMS)
  echo "dist: dist/$NAME"
  cat "$DIST/SHA256SUMS"
fi
