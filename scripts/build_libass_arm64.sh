#!/usr/bin/env bash
set -euo pipefail

# Clean-room arm64-v8a static cross-build of official upstream freetype + fribidi + harfbuzz + libass
# for PureVideo (Android API 35, NDK 28.2.13676358, 16 KiB page-safe static archives).

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="$ROOT/app/src/main/cpp/ass_prebuilt"
WORK="/tmp/pv_libass_build"
PREFIX="$WORK/prefix"
NDK="${ANDROID_NDK_HOME:-$HOME/Library/Android/sdk/ndk/28.2.13676358}"
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/darwin-x86_64"
[ -d "$TOOLCHAIN" ] || TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/darwin-arm64"
API=35

mkdir -p "$WORK/src" "$PREFIX" "$OUT_DIR/lib" "$OUT_DIR/include/ass"

CROSS="$WORK/android-arm64.ini"
cat > "$CROSS" <<EOF
[binaries]
c = '$TOOLCHAIN/bin/aarch64-linux-android${API}-clang'
cpp = '$TOOLCHAIN/bin/aarch64-linux-android${API}-clang++'
ar = '$TOOLCHAIN/bin/llvm-ar'
strip = '$TOOLCHAIN/bin/llvm-strip'
pkg-config = '/opt/homebrew/bin/pkg-config'

[built-in options]
c_args = ['-O2', '-fPIC', '-I$PREFIX/include']
cpp_args = ['-O2', '-fPIC', '-fno-exceptions', '-fno-rtti', '-I$PREFIX/include']
c_link_args = ['-L$PREFIX/lib', '-Wl,-z,max-page-size=16384']
cpp_link_args = ['-L$PREFIX/lib', '-Wl,-z,max-page-size=16384']

[properties]
pkg_config_libdir = '$PREFIX/lib/pkgconfig'

[host_machine]
system = 'android'
cpu_family = 'aarch64'
cpu = 'aarch64'
endian = 'little'
EOF

export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig"
export PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig"

fetch() {
  local name="$1" url="$2" file="$3"
  if [ ! -f "$WORK/src/$file" ]; then
    echo "=== Fetching $name ==="
    curl -fL --retry 3 -o "$WORK/src/$file" "$url"
  fi
}

fetch "freetype" "https://download.savannah.gnu.org/releases/freetype/freetype-2.13.3.tar.xz" "freetype-2.13.3.tar.xz"
fetch "fribidi"  "https://github.com/fribidi/fribidi/releases/download/v1.0.16/fribidi-1.0.16.tar.xz" "fribidi-1.0.16.tar.xz"
fetch "harfbuzz" "https://github.com/harfbuzz/harfbuzz/releases/download/10.1.0/harfbuzz-10.1.0.tar.xz" "harfbuzz-10.1.0.tar.xz"
fetch "libass"   "https://github.com/libass/libass/releases/download/0.17.3/libass-0.17.3.tar.xz" "libass-0.17.3.tar.xz"

build_meson() {
  local dir="$1" tarball="$2"
  shift 2
  rm -rf "$WORK/$dir" "$WORK/build_$dir"
  tar -xf "$WORK/src/$tarball" -C "$WORK"
  echo "=== Building $dir ==="
  meson setup "$WORK/build_$dir" "$WORK/$dir" \
    --cross-file "$CROSS" \
    --prefix "$PREFIX" \
    --libdir lib \
    --buildtype release \
    --default-library static \
    "$@"
  ninja -C "$WORK/build_$dir" -j"$(sysctl -n hw.ncpu)" install
}

# 1. FreeType (uses Android NDK built-in zlib; disable external png/brotli/bzip2/harfbuzz cycle)
if [ ! -f "$PREFIX/lib/libfreetype.a" ]; then
  build_meson "freetype-2.13.3" "freetype-2.13.3.tar.xz" \
    -Dbzip2=disabled -Dpng=disabled -Dbrotli=disabled -Dharfbuzz=disabled -Dzlib=system -Dtests=disabled
fi

# 2. FriBidi
if [ ! -f "$PREFIX/lib/libfribidi.a" ]; then
  build_meson "fribidi-1.0.16" "fribidi-1.0.16.tar.xz" \
    -Ddocs=false -Dbin=false -Dtests=false
fi

# 3. HarfBuzz (with FreeType, no glib/icu/cairo/graphite)
if [ ! -f "$PREFIX/lib/libharfbuzz.a" ]; then
  build_meson "harfbuzz-10.1.0" "harfbuzz-10.1.0.tar.xz" \
    -Dfreetype=enabled -Dglib=disabled -Dgobject=disabled -Dcairo=disabled \
    -Dicu=disabled -Dgraphite2=disabled -Dtests=disabled -Ddocs=disabled -Dutilities=disabled
fi

# 4. libass (Android: explicit font loading via ass_add_font + /system/fonts, no fontconfig)
build_meson "libass-0.17.3" "libass-0.17.3.tar.xz" \
  -Dfontconfig=disabled -Ddirectwrite=disabled -Dcoretext=disabled \
  -Dlibunibreak=disabled -Dasm=disabled -Dtest=false -Dprofile=false \
  -Drequire-system-font-provider=false

cp "$PREFIX/lib/libass.a" "$OUT_DIR/lib/"
cp "$PREFIX/lib/libharfbuzz.a" "$OUT_DIR/lib/"
cp "$PREFIX/lib/libfribidi.a" "$OUT_DIR/lib/"
cp "$PREFIX/lib/libfreetype.a" "$OUT_DIR/lib/"
cp "$PREFIX/include/ass/"*.h "$OUT_DIR/include/ass/"

ls -lh "$OUT_DIR/lib/"
echo "LIBASS_ARM64_BUILD_PASS"
