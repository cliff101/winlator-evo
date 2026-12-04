#!/bin/bash
# Rebuilds the Wine files of app/src/main/assets/rootfs_patches.tzst from the Wine fork. Usage: wine/build.sh
set -e

WINE_REPO=https://github.com/cliff101/wine-10.10-custom.git
WINE_COMMIT=346d116dd1c489e9c567bfbdc4d9f15cd275b4eb
# same install prefix as the Wine in rootfs.tzst, its paths are compiled into wineserver
PREFIX=/root/wine-build/wine-install-wow64
PE_DLLS="winegstreamer qasf ntdll kernelbase user32 wtsapi32"
PE_PROGRAMS="explorer"
FILES="bin/wineserver lib/wine/x86_64-unix/ntdll.so"
for m in $PE_DLLS; do FILES="$FILES lib/wine/i386-windows/$m.dll lib/wine/x86_64-windows/$m.dll"; done
for m in $PE_PROGRAMS; do FILES="$FILES lib/wine/i386-windows/$m.exe lib/wine/x86_64-windows/$m.exe"; done
DEPS="gcc make flex bison pkg-config python3 git zstd libgstreamer1.0-dev libgstreamer-plugins-base1.0-dev"

HERE=$(cd "$(dirname "$0")" && pwd)
PATCHES=$HERE/../app/src/main/assets/rootfs_patches.tzst
WORK=${WORK:-$HERE/build}
if ! command -v i686-w64-mingw32-clang >/dev/null || ! command -v x86_64-w64-mingw32-clang >/dev/null || \
   ! pkg-config --exists gstreamer-video-1.0 gstreamer-audio-1.0; then
    echo "Needs an x86_64 Debian/Ubuntu host with llvm-mingw in PATH and: $DEPS"
    exit 1
fi
mkdir -p "$WORK"

if [ ! -d "$WORK/wine/.git" ]; then
    git init -q "$WORK/wine"
    git -C "$WORK/wine" remote add origin "$WINE_REPO"
fi
git -C "$WORK/wine" fetch -q --depth 1 origin "$WINE_COMMIT"
git -C "$WORK/wine" checkout -q FETCH_HEAD

mkdir -p "$WORK/build"
cd "$WORK/build"
if [ ! -f Makefile ]; then
    ../wine/configure --prefix=$PREFIX --enable-archs=i386,x86_64 --with-mingw=clang CFLAGS="-O2 -DNDEBUG" \
        --without-x --without-freetype --without-vulkan --without-wayland --without-alsa --without-pulse \
        --without-dbus --without-gnutls --without-cups --without-sane --without-usb --without-v4l2 \
        --without-gphoto --without-krb5 --without-netapi --without-opencl --without-pcap --without-pcsclite \
        --without-sdl --without-udev --without-unwind --without-capi --without-oss --without-ffmpeg \
        --without-fontconfig --without-osmesa --without-xcomposite --without-xcursor --without-xfixes \
        --without-xinerama --without-xinput --without-xinput2 --without-xrandr --without-xrender --without-xshape \
        --without-xshm --without-xxf86vm --without-coreaudio --without-gssapi
fi
make -j"$(nproc)" __tooldeps__
make -j"$(nproc)" server/wineserver dlls/ntdll/ntdll.so \
    $(for m in $PE_DLLS; do echo dlls/$m/i386-windows/$m.dll dlls/$m/x86_64-windows/$m.dll; done) \
    $(for m in $PE_PROGRAMS; do echo programs/$m/i386-windows/$m.exe programs/$m/x86_64-windows/$m.exe; done)

STAGE="$WORK/stage"
rm -rf "$STAGE"
mkdir -p "$STAGE/opt/wine/bin" "$STAGE/opt/wine/lib/wine/i386-windows" "$STAGE/opt/wine/lib/wine/x86_64-windows" \
    "$STAGE/opt/wine/lib/wine/x86_64-unix"
strip -o "$STAGE/opt/wine/bin/wineserver" server/wineserver
strip -o "$STAGE/opt/wine/lib/wine/x86_64-unix/ntdll.so" dlls/ntdll/ntdll.so
for m in $PE_DLLS; do
    i686-w64-mingw32-strip -o "$STAGE/opt/wine/lib/wine/i386-windows/$m.dll" dlls/$m/i386-windows/$m.dll
    x86_64-w64-mingw32-strip -o "$STAGE/opt/wine/lib/wine/x86_64-windows/$m.dll" dlls/$m/x86_64-windows/$m.dll
done
for m in $PE_PROGRAMS; do
    i686-w64-mingw32-strip -o "$STAGE/opt/wine/lib/wine/i386-windows/$m.exe" programs/$m/i386-windows/$m.exe
    x86_64-w64-mingw32-strip -o "$STAGE/opt/wine/lib/wine/x86_64-windows/$m.exe" programs/$m/x86_64-windows/$m.exe
done

TAR="$WORK/rootfs_patches.tar"
zstd -dcq "$PATCHES" > "$TAR"
for f in $FILES; do
    tar --delete -f "$TAR" "./opt/wine/$f" 2>/dev/null || true
done
ENTRIES=""
for d in bin lib/wine/x86_64-unix; do
    tar -tf "$TAR" | grep -qx "./opt/wine/$d/" || ENTRIES="$ENTRIES ./opt/wine/$d/"
done
for f in $FILES; do ENTRIES="$ENTRIES ./opt/wine/$f"; done
(cd "$STAGE" && tar --owner=0 --group=0 --mtime=@0 --no-recursion -rf "$TAR" $ENTRIES)
zstd -19 -qf "$TAR" -o "$PATCHES"
echo "$PATCHES"
