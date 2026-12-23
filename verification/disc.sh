#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
root=$PWD
probe="$root/../SpaceIsoProbe"
j=$(/usr/libexec/java_home -v 21)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$work"
mkdir -p out build/disc/BDMV/STREAM
clip=build/disc/BDMV/STREAM/00002.m2ts
ffmpeg -v error -f lavfi -i testsrc2=size=640x360:rate=24 -f lavfi -i sine=frequency=330 -t 5.8 -c:v libx264 -g 24 -c:a ac3 -muxdelay 0 -muxpreload 0 -mpegts_m2ts_mode 1 -f mpegts "$clip"
python3 - "$probe/tests/disc.py" <<'PY'
from pathlib import Path
import sys
src=Path(sys.argv[1]).read_text().split('# A virtual hole')[0]
src=src.replace('6000000,0,0','6000000,((root/"STREAM"/"00002.m2ts").stat().st_size//192 if n==2 else 0),0')
src=src.replace('playlist(2,7200)','playlist(2,6)').replace('playlist(1,60)','playlist(1,1)')
exec(src)
PY
if [ -n "${FIXTURE_DIR:-}" ]; then mkdir -p "$FIXTURE_DIR"; cp out/test.iso "$FIXTURE_DIR/disc.iso"; fi
clang -dynamiclib -framework CoreFoundation -framework DiskArbitration -I"$j/include" -I"$j/include/darwin" -I"$probe/build/host/include" "$root/app/src/main/cpp/titles.c" "$probe/build/host/lib/libbluray.a" "$probe/build/host/lib/libudfread.a" -o pure.dylib
"$j/bin/javac" -d . "$root/verification/Disc.java"
"$j/bin/java" -cp . dev.njzy.purevideo.player.Disc "$PWD/pure.dylib" out/test.iso "$clip"
