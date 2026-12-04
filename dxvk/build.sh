#!/bin/bash
# Rebuilds app/src/main/assets/dxwrapper/dxvk-2.4.1.tzst from the DXVK fork. Usage: dxvk/build.sh
set -e

DXVK_REPO=https://github.com/cliff101/dxvk.git
DXVK_COMMIT=9142e56d83daeb8dfc95f6f97bd531a75c20f1f8
VERSION=2.4.1
DLLS="d3d8/d3d8 d3d9/d3d9 d3d10/d3d10core d3d11/d3d11 dxgi/dxgi"
DEPS="git meson ninja-build glslang-tools zstd and mingw-w64 set to the posix thread model"

HERE=$(cd "$(dirname "$0")" && pwd)
ASSET=$HERE/../app/src/main/assets/dxwrapper/dxvk-$VERSION.tzst
WORK=${WORK:-$HERE/build}
if ! command -v meson >/dev/null || ! command -v glslangValidator >/dev/null || \
   ! command -v x86_64-w64-mingw32-g++ >/dev/null || ! command -v i686-w64-mingw32-g++ >/dev/null; then
    echo "Needs a Debian/Ubuntu host with: $DEPS"
    exit 1
fi
mkdir -p "$WORK"

if [ ! -d "$WORK/dxvk/.git" ]; then
    git init -q "$WORK/dxvk"
    git -C "$WORK/dxvk" remote add origin "$DXVK_REPO"
fi
git -C "$WORK/dxvk" fetch -q --depth 1 origin "$DXVK_COMMIT"
git -C "$WORK/dxvk" checkout -q FETCH_HEAD
git -C "$WORK/dxvk" submodule update -q --init --recursive --depth 1

STAGE="$WORK/stage"
rm -rf "$STAGE"
mkdir -p "$STAGE/system32" "$STAGE/syswow64"
for arch in 64 32; do
    if [ ! -f "$WORK/build.$arch/build.ninja" ]; then
        meson setup --cross-file "$WORK/dxvk/build-win$arch.txt" --buildtype release -Dbuild_id=false \
            "$WORK/build.$arch" "$WORK/dxvk"
    fi
    ninja -C "$WORK/build.$arch"
    [ $arch = 64 ] && dir=system32 strip=x86_64-w64-mingw32-strip || dir=syswow64 strip=i686-w64-mingw32-strip
    for m in $DLLS; do $strip -o "$STAGE/$dir/${m#*/}.dll" "$WORK/build.$arch/src/$m.dll"; done
done

(cd "$STAGE" && tar --sort=name --owner=0 --group=0 --mtime=@0 -cf - . | zstd -19 -qf -o "$ASSET")
echo "$ASSET"
