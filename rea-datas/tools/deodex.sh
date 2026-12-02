#!/bin/bash
# Deodex a Sony PMCA (Scalar) /system: patch odex version "100" -> "036", baksmali x, smali a -> classes.dex
# Usage: deodex.sh <tag: 6000V321|6500V106> <api: 10|16>
set -u
TAG=$1; API=$2
W=/Users/borae/Projects/rea-works/targets/sony-ilce/work
J=/opt/homebrew/opt/openjdk@17/bin/java
BS=/Users/borae/Projects/rea-works/tools/smali/baksmali-2.5.2.jar
SM=/Users/borae/Projects/rea-works/tools/smali/smali-2.5.2.jar
SYS=$W/unpack_$TAG/firmware.tar_unpacked/0700_part_image/dev/nflasha16_unpacked_unpacked
P=$W/odex036_$TAG          # patched copies (framework + app in one dir)
OUT=$W/deodex_$TAG
mkdir -p "$P" "$OUT/smali" "$OUT/dex" "$OUT/log"

# 1) patched copies: bytes 4..7 "100\0" -> "036\0"
for f in "$SYS"/framework/*.odex "$SYS"/app/*.odex; do
  python3 -I -c 'import sys;b=bytearray(open(sys.argv[1],"rb").read());assert b[:4]==b"dey\n",sys.argv[1];b[4:8]=b"036\0";open(sys.argv[2],"wb").write(b)' "$f" "$P/$(basename "$f")"
done
BCP=$(paste -sd: "$W/bcp_$TAG.txt")

# 2) baksmali x (deodex) + smali a, per file
ok=0; fail=0
for f in "$P"/*.odex; do
  n=$(basename "$f" .odex)
  if $J -Xmx3g -jar "$BS" x -a "$API" -d "$P" -b "$BCP" -o "$OUT/smali/$n" "$f" >"$OUT/log/$n.baksmali.log" 2>&1 \
     && $J -Xmx3g -jar "$SM" a -a "$API" -o "$OUT/dex/$n.dex" "$OUT/smali/$n" >"$OUT/log/$n.smali.log" 2>&1; then
    ok=$((ok+1))
  else
    fail=$((fail+1)); echo "FAIL $n"
  fi
done
echo "$TAG ok=$ok fail=$fail"
