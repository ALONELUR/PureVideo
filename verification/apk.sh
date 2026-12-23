#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
apk=${1:-app/build/outputs/apk/release/app-release.apk}
sdk=${ANDROID_HOME:-$HOME/Library/Android/sdk}
bt=$sdk/build-tools/36.0.0
readelf=$sdk/ndk/28.2.13676358/toolchains/llvm/prebuilt/darwin-x86_64/bin/llvm-readelf

"$bt/apksigner" verify --verbose "$apk"
"$bt/zipalign" -c -P 16 4 "$apk"
echo "ZIP 16 KiB OK"
"$bt/aapt" dump badging "$apk" | grep -E '^(package:|application-label:|native-code:|targetSdkVersion:|sdkVersion:)' | head -6

python3 - "$apk" "$readelf" <<'PY'
import zipfile, sys, struct, hashlib, pathlib, subprocess, tempfile, os

file = pathlib.Path(sys.argv[1])
readelf = sys.argv[2]
apk = zipfile.ZipFile(file)
puremvc = zipfile.ZipFile("app/libs/PureMvc.aar")
probe = zipfile.ZipFile("app/libs/SpaceIsoProbe.aar")

libs = sorted(n for n in apk.namelist() if n.endswith(".so"))
assert len(libs) == len(set(libs)), f"Duplicate .so found: {libs}"
assert all(n.split('/')[1] == 'arm64-v8a' for n in libs), f"Non-arm64 lib: {libs}"

# Authoritative PureMvc.aar libs must match byte-for-byte
for n in puremvc.namelist():
    if n.endswith('.so'):
        apk_path = "lib/" + n[4:]
        assert apk.read(apk_path) == puremvc.read(n), f"Mismatch with PureMvc.aar: {n}"
        print("PureMvc exact:", n.split('/')[-1])

# SpaceIsoProbe.aar libs (libffmpegJNI.so, libdiscprobe.so) must match byte-for-byte
for n in probe.namelist():
    if n.endswith('.so') and not n.endswith('libedge264mvc.so'):
        apk_path = "lib/" + n[4:]
        assert apk.read(apk_path) == probe.read(n), f"Mismatch with SpaceIsoProbe.aar: {n}"
        print("Probe exact:", n.split('/')[-1])

with tempfile.TemporaryDirectory() as td:
    for n in libs:
        x = apk.read(n)
        assert x[:5] == b'\x7fELF\x02' and struct.unpack_from('<H', x, 18)[0] == 183
        o = struct.unpack_from('<Q', x, 32)[0]
        l, count = struct.unpack_from('<HH', x, 54)
        align = [
            struct.unpack_from('<Q', x, i + 48)[0]
            for i in range(o, o + l * count, l)
            if struct.unpack_from('<I', x, i)[0] == 1
        ]
        assert min(align) >= 16384, f"ELF LOAD align < 16 KiB for {n}: {align}"
        so_file = os.path.join(td, os.path.basename(n))
        with open(so_file, "wb") as f:
            f.write(x)
        if os.path.exists(readelf):
            out = subprocess.check_output([readelf, "-l", so_file], text=True)
            loads = [ln.strip() for ln in out.splitlines() if ln.strip().startswith("LOAD")]
            assert loads and all("0x4000" in ln for ln in loads), f"readelf LOAD check failed for {n}: {loads}"
        print(f"{os.path.basename(n)} ({len(x)} B) ELF LOAD={align} readelf=0x4000 OK")

assert not any(
    "disc.iso" in n or "test_3d_" in n or n.endswith(".packets")
    for n in apk.namelist()
), "Test fixtures leaked into main APK!"

print("APK_SIZE", file.stat().st_size)
print("APK_SHA256", hashlib.sha256(file.read_bytes()).hexdigest())
PY
