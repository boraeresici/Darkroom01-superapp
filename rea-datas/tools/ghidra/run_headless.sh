#!/bin/sh
# Run inside the REA container: run_headless.sh <tag> <lib>...
TAG=$1; shift
L=/work/sony-ilce/work/unpack_$TAG/firmware.tar_unpacked/0700_part_image/dev/nflasha16_unpacked_unpacked/lib
IMPORTS=""; for f in "$@"; do IMPORTS="$IMPORTS $L/$f"; done
mkdir -p /tmp/rhome /tmp/gproj /tmp/gout/$TAG
/opt/rea-tools/ghidra-12.1.4/support/analyzeHeadless /tmp/gproj p$TAG-$$ -import $IMPORTS \
  -scriptPath /work/sony-ilce/tools/ghidra -postScript ScalarExport.java \
  /work/sony-ilce/work/native/jni_$TAG.tsv /tmp/gout/$TAG -max-cpu 4 -deleteProject 2>&1
