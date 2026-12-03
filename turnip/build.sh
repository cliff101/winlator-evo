#!/bin/bash
# Builds turnip-<version>.tzst for app/src/main/assets/graphics_driver. Usage: turnip/build.sh [app package name]
set -e

MESA_REPO=https://github.com/cliff101/mesa.git
MESA_COMMIT=d0a16f5e29e417a1c36278827a9df4866f8c4ce4
VERSION=27.0.0
PACKAGE=${1:-com.winlator}
DEPS="gcc-aarch64-linux-gnu g++-aarch64-linux-gnu pkg-config python3-venv ninja-build bison flex glslang-tools zstd git
libdrm-dev:arm64 zlib1g-dev:arm64 libexpat1-dev:arm64 libzstd-dev:arm64 libx11-dev:arm64 libx11-xcb-dev:arm64
libxext-dev:arm64 libxrandr-dev:arm64 libxshmfence-dev:arm64 libxcb1-dev:arm64 libxcb-dri3-dev:arm64
libxcb-present-dev:arm64 libxcb-randr0-dev:arm64 libxcb-shm0-dev:arm64 libxcb-sync-dev:arm64 libxcb-xfixes0-dev:arm64"

HERE=$(cd "$(dirname "$0")" && pwd)
WORK=${WORK:-$HERE/build}
LIBDIR=/usr/lib/aarch64-linux-gnu
if ! command -v aarch64-linux-gnu-gcc >/dev/null || [ ! -e "$LIBDIR/libxcb-xfixes.so.0" ]; then
    echo "Needs a Debian/Ubuntu host with arm64 multiarch and: $DEPS"
    exit 1
fi
mkdir -p "$WORK"

if [ ! -x "$WORK/py/bin/meson" ]; then
    python3 -m venv "$WORK/py"
    "$WORK/py/bin/pip" install -q meson mako pyyaml packaging ply
fi
export PATH="$WORK/py/bin:$PATH"

if [ ! -d "$WORK/mesa/.git" ]; then
    git init -q "$WORK/mesa"
    git -C "$WORK/mesa" remote add origin "$MESA_REPO"
fi
git -C "$WORK/mesa" fetch -q --depth 1 origin "$MESA_COMMIT"
git -C "$WORK/mesa" checkout -q FETCH_HEAD

cd "$WORK/mesa"
if [ ! -d build ]; then
    meson setup build --cross-file "$HERE/aarch64.cross" \
        -Dbuildtype=release -Dstrip=true -Dcpp_rtti=false \
        -Dprefix=/data/data/com.winlator/files/rootfs/usr \
        -Dplatforms=x11 -Dgallium-drivers= -Dvulkan-drivers=freedreno -Dfreedreno-kmds=kgsl,msm \
        -Dopengl=false -Dgbm=disabled -Degl=disabled -Dglx=disabled \
        -Dllvm=disabled -Dxmlconfig=disabled -Dlibunwind=disabled -Dvalgrind=disabled \
        -Dbuild-tests=false
fi
ninja -C build src/freedreno/vulkan/libvulkan_freedreno.so src/freedreno/vulkan/freedreno_icd.aarch64.json

STAGE="$WORK/stage-$PACKAGE"
rm -rf "$STAGE"
mkdir -p "$STAGE/usr/lib" "$STAGE/usr/share/vulkan/icd.d" "$STAGE/usr/share/licenses/mesa" \
         "$STAGE/usr/share/licenses/libxcb-xfixes0" "$STAGE/usr/share/licenses/libxshmfence1"
cp build/src/freedreno/vulkan/libvulkan_freedreno.so "$STAGE/usr/lib/"
cp -L "$LIBDIR/libxcb-xfixes.so.0" "$LIBDIR/libxshmfence.so.1" "$STAGE/usr/lib/"
chmod 644 "$STAGE"/usr/lib/*
cp docs/license.rst "$STAGE/usr/share/licenses/mesa/"
cp -r licenses "$STAGE/usr/share/licenses/mesa/"
cp /usr/share/doc/libxcb-xfixes0/copyright "$STAGE/usr/share/licenses/libxcb-xfixes0/"
cp /usr/share/doc/libxshmfence1/copyright "$STAGE/usr/share/licenses/libxshmfence1/"

API=$(grep -o '"api_version": "[^"]*"' build/src/freedreno/vulkan/freedreno_icd.aarch64.json | cut -d'"' -f4)
[ -n "$API" ]
cat > "$STAGE/usr/share/vulkan/icd.d/freedreno_icd.aarch64.json" <<EOF
{
    "ICD": {
        "api_version": "$API",
        "library_arch": "64",
        "library_path": "/data/data/$PACKAGE/files/rootfs/lib/libvulkan_freedreno.so"
    },
    "file_format_version": "1.0.1"
}
EOF

OUT="$WORK/$PACKAGE/turnip-$VERSION.tzst"
mkdir -p "$(dirname "$OUT")"
(cd "$STAGE" && tar --owner=0 --group=0 --sort=name --mtime=@0 --zstd -cf "$OUT" ./usr)
echo "$OUT"
