#!/bin/bash
# Rebuilds app/src/main/assets/graphics_driver/gladio-1.1.tzst from the Gladio fork. Usage: gladio/build.sh
set -e

GLADIO_REPO=https://github.com/cliff101/gladio.git
GLADIO_COMMIT=fc27a532df55e0f76372094938b426b573ae37e5
ROOTFS=/data/data/com.winlator/files/rootfs
DEPS="gcc-aarch64-linux-gnu cmake make git zstd"

HERE=$(cd "$(dirname "$0")" && pwd)
ASSET=$HERE/../app/src/main/assets/graphics_driver/gladio-1.1.tzst
WORK=${WORK:-$HERE/build}
if ! command -v aarch64-linux-gnu-gcc >/dev/null || ! command -v cmake >/dev/null || ! command -v zstd >/dev/null; then
    echo "Needs a Debian/Ubuntu host with: $DEPS"
    exit 1
fi
mkdir -p "$WORK"

if [ ! -d "$WORK/gladio/.git" ]; then
    git init -q "$WORK/gladio"
    git -C "$WORK/gladio" remote add origin "$GLADIO_REPO"
fi
git -C "$WORK/gladio" fetch -q --depth 1 origin "$GLADIO_COMMIT"
git -C "$WORK/gladio" checkout -q FETCH_HEAD

cmake -S "$WORK/gladio" -B "$WORK/build" -DCMAKE_BUILD_TYPE=Release -DCMAKE_SYSTEM_NAME=Linux \
    -DCMAKE_SYSTEM_PROCESSOR=aarch64 -DCMAKE_C_COMPILER=aarch64-linux-gnu-gcc \
    -DCMAKE_C_FLAGS_RELEASE="-O2 -Wl,-rpath=$ROOTFS/lib"
cmake --build "$WORK/build" -j"$(nproc)"

STAGE="$WORK/stage"
rm -rf "$STAGE"
mkdir -p "$STAGE/usr/lib"
cp "$WORK/build/libGL.so" "$STAGE/usr/lib/libGL.so.1.7.0"
chmod 755 "$STAGE/usr/lib/libGL.so.1.7.0"
(cd "$STAGE" && tar --owner=0 --group=0 --sort=name --mtime=@0 --zstd -cf "$ASSET" .)
echo "$ASSET"
