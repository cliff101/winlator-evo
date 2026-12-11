#!/bin/bash
# Rebuilds wfm.exe in app/src/main/assets/rootfs_patches.tzst from the wfm fork. Usage: wfm/build.sh
set -e

WFM_REPO=https://github.com/cliff101/wfm.git
WFM_COMMIT=8a5fd4350b09648fccd69cb1586e33d1aa783bfa
DEPS="gcc-mingw-w64-x86-64 binutils-mingw-w64-x86-64 make git zstd"

HERE=$(cd "$(dirname "$0")" && pwd)
PATCHES=$HERE/../app/src/main/assets/rootfs_patches.tzst
WORK=${WORK:-$HERE/build}
if ! command -v x86_64-w64-mingw32-gcc >/dev/null || ! command -v x86_64-w64-mingw32-windres >/dev/null || \
   ! command -v zstd >/dev/null; then
    echo "Needs a Debian/Ubuntu host with: $DEPS"
    exit 1
fi
mkdir -p "$WORK"

if [ ! -d "$WORK/wfm/.git" ]; then
    git init -q "$WORK/wfm"
    git -C "$WORK/wfm" remote add origin "$WFM_REPO"
fi
git -C "$WORK/wfm" fetch -q --depth 1 origin "$WFM_COMMIT"
git -C "$WORK/wfm" checkout -q -f FETCH_HEAD
git -C "$WORK/wfm" clean -qfdx

# the Makefile is written for Windows paths
make -C "$WORK/wfm" -j"$(nproc)" CC=x86_64-w64-mingw32-gcc RC=x86_64-w64-mingw32-windres \
    "INCLUDE_DIR=-I./include -I./include/libcdio" \
    "LDFLAGS=-s -lcomctl32 -lgdi32 -lole32 -luuid ./libcdio.dll -Wl,--subsystem,windows"

STAGE="$WORK/stage"
FILE=home/xuser/.wine/drive_c/windows/wfm.exe
rm -rf "$STAGE"
mkdir -p "$STAGE/${FILE%/*}"
install -m 644 "$WORK/wfm/wfm.exe" "$STAGE/$FILE"

TAR="$WORK/rootfs_patches.tar"
zstd -dcq "$PATCHES" > "$TAR"
tar --delete -f "$TAR" "./$FILE"
(cd "$STAGE" && tar --owner=0 --group=0 --mtime=@0 --no-recursion -rf "$TAR" "./$FILE")
zstd -19 -qf "$TAR" -o "$PATCHES"
echo "$PATCHES"
