#!/bin/sh
# Host wrapper: rea_ghidra.sh <tag> <lib>...   (runs Ghidra headless inside the REA container)
exec docker exec -e GHIDRA_MAXMEM=4G -e JAVA_HOME=/opt/java -e HOME=/tmp/rhome \
  -e XDG_CONFIG_HOME=/tmp/rhome/.config -e XDG_CACHE_HOME=/tmp/rhome/.cache \
  -e JAVA_TOOL_OPTIONS=-Duser.home=/tmp/rhome \
  rea sh /work/sony-ilce/tools/ghidra/run_headless.sh "$@"
