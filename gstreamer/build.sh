#!/bin/bash
# Builds the GStreamer MediaCodec plugin into app/src/main/assets/rootfs_patches.tzst. Usage: gstreamer/build.sh
set -e

PLUGIN=usr/lib/gstreamer-1.0/libgstmediacodec.so
# the host's GStreamer and GLib headers also fit the aarch64 rootfs (both LP64); the libraries come from rootfs.tzst
DEPS="gcc-aarch64-linux-gnu binutils-aarch64-linux-gnu pkg-config zstd libgstreamer-plugins-base1.0-dev"

HERE=$(cd "$(dirname "$0")" && pwd)
ASSETS=$HERE/../app/src/main/assets
WORK=${WORK:-$HERE/build}
if ! command -v aarch64-linux-gnu-gcc >/dev/null || ! pkg-config --exists gstreamer-video-1.0; then
    echo "Needs a Debian/Ubuntu host with: $DEPS"
    exit 1
fi
rm -rf "$WORK"
mkdir -p "$WORK/sysroot" "$WORK/stage/usr/lib/gstreamer-1.0"

zstd -dcq "$ASSETS/rootfs.tzst" | tar -x -C "$WORK/sysroot" --wildcards './usr/lib/libgstvideo-1.0.so*' \
    './usr/lib/libgstreamer-1.0.so*' './usr/lib/libgobject-2.0.so*' './usr/lib/libglib-2.0.so*'
# without the host's multiarch include directory, which holds its own C library headers
CFLAGS=$(pkg-config --cflags gstreamer-video-1.0 | sed 's|-I/usr/include/[a-z0-9_]*-linux-gnu\b||')
aarch64-linux-gnu-gcc -O2 -fPIC -shared -Wall -Wno-unused-parameter -ffile-prefix-map="$HERE/"= -o "$WORK/stage/$PLUGIN" "$HERE/gstmediacodec.c" \
    $CFLAGS -L"$WORK/sysroot/usr/lib" -l:libgstvideo-1.0.so.0 \
    -l:libgstreamer-1.0.so.0 -l:libgobject-2.0.so.0 -l:libglib-2.0.so.0 -Wl,--as-needed -Wl,--allow-shlib-undefined
aarch64-linux-gnu-strip "$WORK/stage/$PLUGIN"

TAR="$WORK/rootfs_patches.tar"
zstd -dcq "$ASSETS/rootfs_patches.tzst" > "$TAR"
tar --delete -f "$TAR" "./$PLUGIN" 2>/dev/null || true
ENTRIES=""
for d in usr usr/lib usr/lib/gstreamer-1.0; do
    tar -tf "$TAR" | grep -qx "./$d/" || ENTRIES="$ENTRIES ./$d/"
done
(cd "$WORK/stage" && tar --owner=0 --group=0 --mtime=@0 --no-recursion -rf "$TAR" $ENTRIES "./$PLUGIN")
zstd -19 -qf "$TAR" -o "$ASSETS/rootfs_patches.tzst"
echo "$ASSETS/rootfs_patches.tzst"
