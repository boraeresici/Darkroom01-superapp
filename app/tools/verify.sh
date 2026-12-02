#!/usr/bin/env bash
# Checks a built APK: size, minSdk/targetSdk, v1-only signature, no Sony classes packaged.
set -euo pipefail
APK="${1:?usage: verify.sh <apk>}"
ANDROID_SDK="${ANDROID_SDK:-$HOME/Library/Android/sdk}"
BUILD_TOOLS="${BUILD_TOOLS:-$ANDROID_SDK/build-tools/36.1.0}"
export PATH="${JDK_BIN:-/opt/homebrew/opt/openjdk@17/bin}:$PATH"

size=$(stat -f%z "$APK" 2>/dev/null || stat -c%s "$APK")
echo "size:      $size bytes ($(( (size + 1023) / 1024 )) KiB)"

badging=$("$BUILD_TOOLS/aapt" dump badging "$APK")
min=$(echo "$badging" | sed -n "s/^sdkVersion:'\(.*\)'/\1/p")
tgt=$(echo "$badging" | sed -n "s/^targetSdkVersion:'\(.*\)'/\1/p")
echo "package:   $(echo "$badging" | sed -n "s/^package: name='\([^']*\)'.*versionName='\([^']*\)'.*/\1 \2/p")"
echo "minSdk:    $min   targetSdk: $tgt"
[[ "$min" == "10" ]] || { echo "FAIL: minSdk is $min, expected 10" >&2; exit 1; }

sig=$("$BUILD_TOOLS/apksigner" verify -v --min-sdk-version 10 "$APK")
echo "$sig" | grep -E "^Verifies|v1 scheme|v2 scheme|v3 scheme|v4 scheme|Number of signers" | sed 's/^/signature: /'
echo "$sig" | grep -q "Verified using v1 scheme (JAR signing): true" || { echo "FAIL: not v1 signed" >&2; exit 1; }
echo "$sig" | grep -q "Verified using v2 scheme (APK Signature Scheme v2): false" || { echo "FAIL: v2 present" >&2; exit 1; }

if unzip -l "$APK" | grep -q "com/sony/scalar"; then echo "FAIL: stub classes packaged" >&2; exit 1; fi
dexsize=$(unzip -l "$APK" classes.dex | awk '/classes.dex/{print $1}')
echo "dex:       $dexsize bytes, no com.sony.* inside"
echo "OK"
